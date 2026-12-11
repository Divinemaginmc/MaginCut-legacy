-- MAGIN X cloud: Google accounts + chat sync, install telemetry, announcements, reports, owner console.
--
-- Security model (same as Absolution's monitoring):
--   * every table has RLS ON and NO policies, and anon/authenticated have no table grants,
--     so nothing is readable or writable directly through PostgREST;
--   * the app only calls validated SECURITY DEFINER RPCs below;
--   * a chat-sync session (mxs_ token) is issued ONLY by the maginx-auth edge function after it has
--     verified the Google ID token with Google; the edge function proves itself with a shared secret
--     whose SHA-256 is stored in admin_private.config (k = 'mx_fn_secret');
--   * the owner console reuses admin_private.check_key (owner passphrase / ost_ session, bcrypt + lockout);
--   * the owner can see accounts and counts, never the content of anybody's chats.

create table if not exists public.mx_accounts (
  sub text primary key,
  email text,
  name text,
  picture text,
  created_at timestamptz not null default now(),
  last_seen timestamptz not null default now(),
  hd_day date,
  hd_count int not null default 0
);

create table if not exists public.mx_sessions (
  token_hash text primary key,
  sub text not null references public.mx_accounts(sub) on delete cascade,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null
);
create index if not exists mx_sessions_sub on public.mx_sessions(sub);

create table if not exists public.mx_chats (
  sub text not null references public.mx_accounts(sub) on delete cascade,
  id text not null,
  updated bigint not null,
  deleted boolean not null default false,
  blob text,
  size int not null default 0,
  primary key (sub, id)
);
create index if not exists mx_chats_sub_updated on public.mx_chats(sub, updated);

create table if not exists public.mx_installs (
  install text primary key,
  sub text,
  version text,
  device text,
  android text,
  locale text,
  first_seen timestamptz not null default now(),
  last_seen timestamptz not null default now(),
  sessions int not null default 0,
  msgs_total int not null default 0,
  persona text
);

create table if not exists public.mx_daily (
  day date not null,
  install text not null,
  msgs int not null default 0,
  primary key (day, install)
);

create table if not exists public.mx_announcements (
  id bigserial primary key,
  title text not null,
  body text not null,
  active boolean not null default true,
  created_at timestamptz not null default now(),
  expires_at timestamptz
);

create table if not exists public.mx_reports (
  id bigserial primary key,
  install text,
  sub text,
  kind text not null,
  body text not null,
  version text,
  at timestamptz not null default now(),
  done boolean not null default false
);

alter table public.mx_accounts enable row level security;
alter table public.mx_sessions enable row level security;
alter table public.mx_chats enable row level security;
alter table public.mx_installs enable row level security;
alter table public.mx_daily enable row level security;
alter table public.mx_announcements enable row level security;
alter table public.mx_reports enable row level security;
revoke all on public.mx_accounts, public.mx_sessions, public.mx_chats, public.mx_installs,
  public.mx_daily, public.mx_announcements, public.mx_reports from anon, authenticated;

-- ------------------------------------------------------------------ helpers (not callable by clients)

create or replace function admin_private.mx_sub(p_tok text) returns text
language plpgsql security definer set search_path = public, extensions as $$
declare s text;
begin
  if p_tok is null or p_tok not like 'mxs\_%' then return null; end if;
  select sub into s from public.mx_sessions
   where token_hash = encode(extensions.digest(p_tok, 'sha256'), 'hex') and expires_at > now();
  if s is not null then update public.mx_accounts set last_seen = now() where sub = s; end if;
  return s;
end $$;
revoke all on function admin_private.mx_sub(text) from public, anon, authenticated;

-- ------------------------------------------------------------------ sign-in (edge function only)

create or replace function public.mx_session_issue(p_secret text, p_sub text, p_email text, p_name text, p_picture text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare h text; tok text;
begin
  select v into h from admin_private.config where k = 'mx_fn_secret';
  if h is null or p_secret is null or encode(extensions.digest(p_secret, 'sha256'), 'hex') <> h then
    perform pg_sleep(0.5);
    return jsonb_build_object('ok', false, 'error', 'forbidden');
  end if;
  if p_sub is null or p_sub !~ '^[0-9]{5,40}$' then
    return jsonb_build_object('ok', false, 'error', 'bad account');
  end if;
  insert into public.mx_accounts as a (sub, email, name, picture)
  values (p_sub, left(p_email, 200), left(p_name, 120), left(p_picture, 500))
  on conflict (sub) do update set email = excluded.email, name = excluded.name, picture = excluded.picture, last_seen = now();
  delete from public.mx_sessions where expires_at < now();
  tok := 'mxs_' || encode(extensions.gen_random_bytes(32), 'hex');
  insert into public.mx_sessions (token_hash, sub, expires_at)
  values (encode(extensions.digest(tok, 'sha256'), 'hex'), p_sub, now() + interval '180 days');
  return jsonb_build_object('ok', true, 'token', tok, 'sub', p_sub, 'email', p_email, 'name', p_name, 'picture', p_picture);
end $$;

-- HD image quota (edge function only): 25 per account per day.
create or replace function public.mx_hd_take(p_secret text, p_tok text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare h text; s text; n int;
begin
  select v into h from admin_private.config where k = 'mx_fn_secret';
  if h is null or p_secret is null or encode(extensions.digest(p_secret, 'sha256'), 'hex') <> h then
    return jsonb_build_object('ok', false, 'error', 'forbidden');
  end if;
  s := admin_private.mx_sub(p_tok);
  if s is null then return jsonb_build_object('ok', false, 'error', 'Sign in with Google to use HD images.'); end if;
  update public.mx_accounts
     set hd_count = case when hd_day = current_date then hd_count + 1 else 1 end, hd_day = current_date
   where sub = s returning hd_count into n;
  if n > 25 then
    return jsonb_build_object('ok', false, 'error', 'Daily HD limit reached (25). Normal images still work.');
  end if;
  return jsonb_build_object('ok', true, 'left', 25 - n);
end $$;

-- ------------------------------------------------------------------ account + chat sync (app, with mxs_ token)

create or replace function public.mx_me(p_tok text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok); r jsonb;
begin
  if s is null then return jsonb_build_object('ok', false, 'error', 'signed_out'); end if;
  select jsonb_build_object('ok', true, 'sub', a.sub, 'email', a.email, 'name', a.name, 'picture', a.picture,
         'chats', (select count(*) from public.mx_chats c where c.sub = a.sub and not c.deleted))
    into r from public.mx_accounts a where a.sub = s;
  return r;
end $$;

create or replace function public.mx_logout(p_tok text) returns jsonb
language sql security definer set search_path = public, extensions as $$
  delete from public.mx_sessions where token_hash = encode(extensions.digest(p_tok, 'sha256'), 'hex');
  select jsonb_build_object('ok', true);
$$;

create or replace function public.mx_chats_pull(p_tok text, p_since bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok); r jsonb;
begin
  if s is null then return jsonb_build_object('ok', false, 'error', 'signed_out'); end if;
  select coalesce(jsonb_agg(jsonb_build_object('id', id, 'updated', updated, 'deleted', deleted, 'blob', blob) order by updated), '[]'::jsonb)
    into r
    from (select id, updated, deleted, blob from public.mx_chats
           where sub = s and updated > coalesce(p_since, 0) order by updated limit 150) x;
  return jsonb_build_object('ok', true, 'chats', r);
end $$;

create or replace function public.mx_chat_put(p_tok text, p_id text, p_updated bigint, p_blob text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok); cur bigint; n int;
begin
  if s is null then return jsonb_build_object('ok', false, 'error', 'signed_out'); end if;
  if p_id is null or p_id !~ '^[A-Za-z0-9_-]{1,64}$' then return jsonb_build_object('ok', false, 'error', 'bad id'); end if;
  if p_blob is null or length(p_blob) > 2000000 then return jsonb_build_object('ok', false, 'error', 'too big'); end if;
  select updated into cur from public.mx_chats where sub = s and id = p_id;
  if cur is not null and cur > p_updated then return jsonb_build_object('ok', true, 'stale', true); end if;
  if cur is null then
    select count(*) into n from public.mx_chats where sub = s;
    if n >= 3000 then return jsonb_build_object('ok', false, 'error', 'chat limit'); end if;
  end if;
  insert into public.mx_chats (sub, id, updated, deleted, blob, size)
  values (s, p_id, p_updated, false, p_blob, length(p_blob))
  on conflict (sub, id) do update set updated = excluded.updated, deleted = false, blob = excluded.blob, size = excluded.size;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.mx_chat_delete(p_tok text, p_id text, p_at bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok);
begin
  if s is null then return jsonb_build_object('ok', false, 'error', 'signed_out'); end if;
  insert into public.mx_chats (sub, id, updated, deleted, blob, size)
  values (s, left(p_id, 64), p_at, true, null, 0)
  on conflict (sub, id) do update set updated = greatest(public.mx_chats.updated, excluded.updated), deleted = true, blob = null, size = 0;
  return jsonb_build_object('ok', true);
end $$;

-- Deletes the account, every synced chat and every session (Play "delete account" requirement).
create or replace function public.mx_delete_account(p_tok text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok);
begin
  if s is null then return jsonb_build_object('ok', false, 'error', 'signed_out'); end if;
  update public.mx_installs set sub = null where sub = s;
  delete from public.mx_accounts where sub = s;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ telemetry, announcements, reports (anon)

create or replace function public.mx_heartbeat(p_install text, p_tok text, p_version text, p_device text, p_android text,
  p_locale text, p_new_session boolean, p_msgs int, p_persona text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok); m int := least(greatest(coalesce(p_msgs, 0), 0), 500); ann jsonb;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' then return jsonb_build_object('ok', false); end if;
  insert into public.mx_installs as i (install, sub, version, device, android, locale, sessions, msgs_total, persona)
  values (p_install, s, left(p_version, 40), left(p_device, 80), left(p_android, 20), left(p_locale, 20), 1, m, left(p_persona, 30))
  on conflict (install) do update set
    sub = coalesce(excluded.sub, i.sub), version = excluded.version, device = excluded.device, android = excluded.android,
    locale = excluded.locale, last_seen = now(), persona = coalesce(excluded.persona, i.persona),
    sessions = i.sessions + case when p_new_session then 1 else 0 end, msgs_total = i.msgs_total + m;
  insert into public.mx_daily as d (day, install, msgs) values (current_date, p_install, m)
  on conflict (day, install) do update set msgs = d.msgs + excluded.msgs;
  select jsonb_build_object('id', id, 'title', title, 'body', body) into ann
    from public.mx_announcements where active and (expires_at is null or expires_at > now())
   order by created_at desc limit 1;
  return jsonb_build_object('ok', true, 'announcement', ann);
end $$;

create or replace function public.mx_report(p_install text, p_tok text, p_kind text, p_body text, p_version text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare n int;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' or coalesce(length(p_body), 0) < 2 then
    return jsonb_build_object('ok', false);
  end if;
  select count(*) into n from public.mx_reports where install = p_install and at > now() - interval '1 hour';
  if n >= 20 then return jsonb_build_object('ok', false, 'error', 'Too many reports, try later.'); end if;
  insert into public.mx_reports (install, sub, kind, body, version)
  values (p_install, admin_private.mx_sub(p_tok), left(coalesce(p_kind, 'reply'), 30), left(p_body, 6000), left(p_version, 40));
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ owner console (owner passphrase / ost_ session)

create or replace function public.admin_mx_overview(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare v_out jsonb; err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  delete from public.mx_daily where day < current_date - 90;
  select jsonb_build_object(
    'generated_at', now(),
    'installs', (select count(*) from mx_installs),
    'accounts', (select count(*) from mx_accounts),
    'online_now', (select count(*) from mx_installs where last_seen > now() - interval '3 minutes'),
    'active_today', (select count(*) from mx_daily where day = current_date),
    'new_today', (select count(*) from mx_installs where first_seen > date_trunc('day', now())),
    'msgs_today', (select coalesce(sum(msgs), 0) from mx_daily where day = current_date),
    'msgs_total', (select coalesce(sum(msgs_total), 0) from mx_installs),
    'synced_chats', (select count(*) from mx_chats where not deleted),
    'synced_mb', (select round(coalesce(sum(size), 0) / 1048576.0, 2) from mx_chats),
    'open_reports', (select count(*) from mx_reports where not done),
    'daily', (select coalesce(jsonb_agg(d order by d->>'day'), '[]'::jsonb) from (
        select jsonb_build_object('day', to_char(g.day, 'YYYY-MM-DD'),
          'active', (select count(*) from mx_daily x where x.day = g.day::date),
          'msgs', (select coalesce(sum(msgs), 0) from mx_daily x where x.day = g.day::date)) d
        from generate_series((current_date - 13)::timestamp, current_date::timestamp, interval '1 day') as g(day)) y),
    'personas', (select coalesce(jsonb_agg(p), '[]'::jsonb) from (
        select persona, count(*) as n from mx_installs where persona is not null and last_seen > now() - interval '30 days'
        group by persona order by n desc limit 10) p),
    'accounts_list', (select coalesce(jsonb_agg(a), '[]'::jsonb) from (
        select a.email, a.name, a.picture, a.created_at, a.last_seen,
               (select count(*) from mx_chats c where c.sub = a.sub and not c.deleted) as chats
        from mx_accounts a order by a.last_seen desc limit 200) a),
    'installs_list', (select coalesce(jsonb_agg(i), '[]'::jsonb) from (
        select i.install, i.version, i.device, i.android, i.locale, i.first_seen, i.last_seen, i.sessions, i.msgs_total, i.persona,
               a.email, (i.last_seen > now() - interval '3 minutes') as online
        from mx_installs i left join mx_accounts a on a.sub = i.sub order by i.last_seen desc limit 200) i),
    'reports', (select coalesce(jsonb_agg(r), '[]'::jsonb) from (
        select r.id, r.kind, r.body, r.version, r.at, r.done, a.email
        from mx_reports r left join mx_accounts a on a.sub = r.sub order by r.done, r.at desc limit 60) r),
    'announcements', (select coalesce(jsonb_agg(n), '[]'::jsonb) from (
        select id, title, body, active, created_at, expires_at from mx_announcements order by created_at desc limit 20) n)
  ) into v_out;
  return v_out;
end $$;

create or replace function public.admin_mx_announce(p_key text, p_title text, p_body text, p_hours int) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); nid bigint;
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if coalesce(length(trim(p_title)), 0) = 0 or coalesce(length(trim(p_body)), 0) = 0 then
    return jsonb_build_object('ok', false, 'error', 'Title and message are required.');
  end if;
  update mx_announcements set active = false where active;
  insert into mx_announcements (title, body, expires_at)
  values (left(p_title, 120), left(p_body, 2000), case when coalesce(p_hours, 0) > 0 then now() + make_interval(hours => p_hours) end)
  returning id into nid;
  return jsonb_build_object('ok', true, 'id', nid);
end $$;

create or replace function public.admin_mx_end_announcement(p_key text, p_id bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  update mx_announcements set active = false where id = p_id or p_id is null;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_mx_report_done(p_key text, p_id bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  update mx_reports set done = true where id = p_id;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ grants

revoke all on function public.mx_session_issue(text, text, text, text, text) from public;
revoke all on function public.mx_hd_take(text, text) from public;
revoke all on function public.mx_me(text) from public;
revoke all on function public.mx_logout(text) from public;
revoke all on function public.mx_chats_pull(text, bigint) from public;
revoke all on function public.mx_chat_put(text, text, bigint, text) from public;
revoke all on function public.mx_chat_delete(text, text, bigint) from public;
revoke all on function public.mx_delete_account(text) from public;
revoke all on function public.mx_heartbeat(text, text, text, text, text, text, boolean, int, text) from public;
revoke all on function public.mx_report(text, text, text, text, text) from public;
revoke all on function public.admin_mx_overview(text) from public;
revoke all on function public.admin_mx_announce(text, text, text, int) from public;
revoke all on function public.admin_mx_end_announcement(text, bigint) from public;
revoke all on function public.admin_mx_report_done(text, bigint) from public;

grant execute on function public.mx_session_issue(text, text, text, text, text) to anon, authenticated;
grant execute on function public.mx_hd_take(text, text) to anon, authenticated;
grant execute on function public.mx_me(text) to anon, authenticated;
grant execute on function public.mx_logout(text) to anon, authenticated;
grant execute on function public.mx_chats_pull(text, bigint) to anon, authenticated;
grant execute on function public.mx_chat_put(text, text, bigint, text) to anon, authenticated;
grant execute on function public.mx_chat_delete(text, text, bigint) to anon, authenticated;
grant execute on function public.mx_delete_account(text) to anon, authenticated;
grant execute on function public.mx_heartbeat(text, text, text, text, text, text, boolean, int, text) to anon, authenticated;
grant execute on function public.mx_report(text, text, text, text, text) to anon, authenticated;
grant execute on function public.admin_mx_overview(text) to anon, authenticated;
grant execute on function public.admin_mx_announce(text, text, text, int) to anon, authenticated;
grant execute on function public.admin_mx_end_announcement(text, bigint) to anon, authenticated;
grant execute on function public.admin_mx_report_done(text, bigint) to anon, authenticated;

-- The edge-function secret hash is inserted separately (never committed):
--   insert into admin_private.config (k, v) values ('mx_fn_secret', '<sha256 hex>') on conflict (k) do update set v = excluded.v;
