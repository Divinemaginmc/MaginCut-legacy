-- Absolution owner monitoring (applied to project ykutypzblaanhvxzrmar on 2026-11-29 as
-- migrations `absolution_monitoring` + `absolution_monitoring_no_raise`). Kept here for reference.
--
-- Security model: all four tables have RLS and NO read policies (except live announcements), so the
-- publishable key can only write through validated SECURITY DEFINER RPCs. Every admin_* RPC checks
-- the owner passphrase (bcrypt in admin_private.config; 10 wrong tries -> 15 min lockout).
-- The real passphrase is NOT stored in this file; set it with:
--   update admin_private.config set v = extensions.crypt('<passphrase>', extensions.gen_salt('bf', 10)) where k = 'admin_key';

create extension if not exists pgcrypto with schema extensions;
create schema if not exists admin_private;
revoke all on schema admin_private from public, anon, authenticated;
create table if not exists admin_private.config (k text primary key, v text not null);
insert into admin_private.config(k, v) values ('fails', '0'), ('fail_at', '0') on conflict (k) do nothing;

create table if not exists public.app_users (
  uid text primary key, display_name text, email text, avatar_url text, device text, android text,
  app_version text, locale text, guest boolean not null default false,
  first_seen timestamptz not null default now(), last_seen timestamptz not null default now(),
  sessions integer not null default 0, last_screen text,
  nvidia_today integer not null default 0, ultra_today integer not null default 0
);
create index if not exists app_users_last_seen on public.app_users(last_seen desc);

create table if not exists public.app_events (
  id bigserial primary key, uid text, event text not null,
  props jsonb not null default '{}'::jsonb, at timestamptz not null default now()
);
create index if not exists app_events_at on public.app_events(at desc);
create index if not exists app_events_event_at on public.app_events(event, at desc);

create table if not exists public.app_crashes (
  id bigserial primary key, uid text, app_version text, device text, android text, thread text,
  message text, stack text, fatal boolean not null default true, at timestamptz not null default now()
);
create index if not exists app_crashes_at on public.app_crashes(at desc);

create table if not exists public.app_announcements (
  id bigserial primary key, title text not null, body text not null, active boolean not null default true,
  created_at timestamptz not null default now(), expires_at timestamptz
);

alter table public.app_users enable row level security;
alter table public.app_events enable row level security;
alter table public.app_crashes enable row level security;
alter table public.app_announcements enable row level security;
create policy "announcements readable when live" on public.app_announcements for select to anon, authenticated
  using (active and (expires_at is null or expires_at > now()));

-- ------------------------------------------------------------------ client writes
create or replace function public.track_heartbeat(
  p_uid text, p_name text, p_email text, p_avatar text, p_device text, p_android text,
  p_version text, p_locale text, p_screen text, p_nvidia integer, p_ultra integer,
  p_guest boolean, p_new_session boolean
) returns void language plpgsql security definer set search_path = public as $$
begin
  if p_uid is null or length(p_uid) < 6 or length(p_uid) > 128 then return; end if;
  insert into app_users(uid, display_name, email, avatar_url, device, android, app_version, locale, guest, last_screen, nvidia_today, ultra_today, sessions)
  values (p_uid, left(p_name, 80), left(p_email, 120), left(p_avatar, 400), left(p_device, 80), left(p_android, 20), left(p_version, 30), left(p_locale, 20),
          coalesce(p_guest, false), left(p_screen, 40), greatest(coalesce(p_nvidia, 0), 0), greatest(coalesce(p_ultra, 0), 0), 1)
  on conflict (uid) do update set
    display_name = coalesce(nullif(left(excluded.display_name, 80), ''), app_users.display_name),
    email = coalesce(nullif(excluded.email, ''), app_users.email),
    avatar_url = coalesce(nullif(excluded.avatar_url, ''), app_users.avatar_url),
    device = excluded.device, android = excluded.android, app_version = excluded.app_version, locale = excluded.locale,
    guest = excluded.guest, last_screen = coalesce(excluded.last_screen, app_users.last_screen),
    nvidia_today = excluded.nvidia_today, ultra_today = excluded.ultra_today,
    last_seen = now(),
    sessions = app_users.sessions + case when p_new_session then 1 else 0 end;
end $$;

create or replace function public.track_events(p_uid text, p_events jsonb) returns void
language plpgsql security definer set search_path = public as $$
begin
  if p_uid is null or length(p_uid) > 128 or jsonb_typeof(p_events) <> 'array' then return; end if;
  insert into app_events(uid, event, props, at)
  select p_uid, left(e->>'e', 60), coalesce(e->'p', '{}'::jsonb),
         least(now(), coalesce(to_timestamp((e->>'t')::double precision / 1000), now()))
  from (select value as e from jsonb_array_elements(p_events) limit 60) s
  where coalesce(e->>'e', '') <> '' and length(coalesce((e->'p')::text, '')) < 2000;
end $$;

create or replace function public.report_crash(p_uid text, p_version text, p_device text, p_android text, p_thread text, p_message text, p_stack text, p_fatal boolean, p_at bigint)
returns void language plpgsql security definer set search_path = public as $$
begin
  insert into app_crashes(uid, app_version, device, android, thread, message, stack, fatal, at)
  values (left(p_uid, 128), left(p_version, 30), left(p_device, 80), left(p_android, 20), left(p_thread, 80), left(p_message, 600), left(p_stack, 12000), coalesce(p_fatal, true),
          least(now(), coalesce(to_timestamp(p_at / 1000.0), now())));
end $$;

-- ------------------------------------------------------------------ owner gate
create or replace function admin_private.check_key(p_key text) returns text
language plpgsql security definer set search_path = admin_private, extensions as $$
declare h text; f int; fa bigint; nowms bigint := (extract(epoch from now()) * 1000)::bigint;
begin
  select v into h from config where k = 'admin_key';
  select v::int into f from config where k = 'fails';
  select v::bigint into fa from config where k = 'fail_at';
  if f >= 10 and nowms - fa < 15 * 60 * 1000 then
    return 'Locked: too many wrong passphrases. Try again in 15 minutes.';
  end if;
  if p_key is not null and h is not null and extensions.crypt(p_key, h) = h then
    update config set v = '0' where k = 'fails';
    return null;
  end if;
  update config set v = case when nowms - fa > 15 * 60 * 1000 then '1' else (f + 1)::text end where k = 'fails';
  update config set v = nowms::text where k = 'fail_at';
  perform pg_sleep(0.6);
  return 'Wrong passphrase.';
end $$;
revoke all on function admin_private.check_key(text) from public, anon, authenticated;

create or replace function public.admin_login(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  return jsonb_build_object('ok', err is null, 'error', err);
end $$;

create or replace function public.admin_overview(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare r jsonb; err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  delete from app_events where at < now() - interval '60 days';
  select jsonb_build_object(
    'generated_at', now(),
    'total_users', (select count(*) from app_users),
    'signed_in_users', (select count(*) from app_users where not guest),
    'online_now', (select count(*) from app_users where last_seen > now() - interval '2 minutes'),
    'active_today', (select count(*) from app_users where last_seen > date_trunc('day', now())),
    'new_today', (select count(*) from app_users where first_seen > date_trunc('day', now())),
    'crashes_24h', (select count(*) from app_crashes where at > now() - interval '24 hours'),
    'nvidia_today', (select coalesce(sum(nvidia_today), 0) from app_users where last_seen > date_trunc('day', now())),
    'ultra_today', (select coalesce(sum(ultra_today), 0) from app_users where last_seen > date_trunc('day', now())),
    'daily', (select coalesce(jsonb_agg(d order by d->>'day'), '[]'::jsonb) from (
        select jsonb_build_object('day', to_char(g.day, 'YYYY-MM-DD'),
          'active', (select count(distinct uid) from app_events e where e.at >= g.day and e.at < g.day + interval '1 day'),
          'new', (select count(*) from app_users u where u.first_seen >= g.day and u.first_seen < g.day + interval '1 day')) d
        from generate_series(date_trunc('day', now()) - interval '13 days', date_trunc('day', now()), interval '1 day') as g(day)) x),
    'top_events', (select coalesce(jsonb_agg(t), '[]'::jsonb) from (
        select event, count(*) as n from app_events where at > now() - interval '7 days' group by event order by n desc limit 15) t),
    'users', (select coalesce(jsonb_agg(u), '[]'::jsonb) from (
        select uid, display_name, email, avatar_url, device, android, app_version, guest, first_seen, last_seen, sessions, last_screen,
               nvidia_today, ultra_today, (last_seen > now() - interval '2 minutes') as online
        from app_users order by last_seen desc limit 300) u),
    'crashes', (select coalesce(jsonb_agg(c), '[]'::jsonb) from (
        select c.id, c.uid, u.display_name, c.app_version, c.device, c.android, c.thread, c.message, left(c.stack, 4000) as stack, c.fatal, c.at
        from app_crashes c left join app_users u on u.uid = c.uid order by c.at desc limit 60) c),
    'announcements', (select coalesce(jsonb_agg(a), '[]'::jsonb) from (
        select id, title, body, active, created_at, expires_at from app_announcements order by created_at desc limit 20) a)
  ) into r;
  return r;
end $$;

create or replace function public.admin_user_events(p_key text, p_uid text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object('events', (select coalesce(jsonb_agg(e), '[]'::jsonb) from (
    select event, props, at from app_events where uid = p_uid order by at desc limit 100) e));
end $$;

create or replace function public.admin_announce(p_key text, p_title text, p_body text, p_hours integer) returns jsonb
language plpgsql security definer set search_path = public as $$
declare new_id bigint; err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  if coalesce(trim(p_title), '') = '' or coalesce(trim(p_body), '') = '' then return jsonb_build_object('error', 'Title and message are required.'); end if;
  update app_announcements set active = false where active;
  insert into app_announcements(title, body, expires_at)
  values (left(p_title, 80), left(p_body, 600), case when coalesce(p_hours, 0) > 0 then now() + make_interval(hours => p_hours) else null end)
  returning id into new_id;
  return jsonb_build_object('ok', true, 'id', new_id);
end $$;

create or replace function public.admin_end_announcement(p_key text, p_id bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  update app_announcements set active = false where id = p_id;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_change_key(p_key text, p_new text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  if length(coalesce(p_new, '')) < 12 then return jsonb_build_object('error', 'New passphrase must be at least 12 characters.'); end if;
  update admin_private.config set v = extensions.crypt(p_new, extensions.gen_salt('bf', 10)) where k = 'admin_key';
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_clear_crashes(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  delete from app_crashes;
  return jsonb_build_object('ok', true);
end $$;

-- Grants: only the RPCs are callable by clients.
revoke all on function public.track_heartbeat(text,text,text,text,text,text,text,text,text,integer,integer,boolean,boolean) from public;
revoke all on function public.track_events(text,jsonb) from public;
revoke all on function public.report_crash(text,text,text,text,text,text,text,boolean,bigint) from public;
revoke all on function public.admin_login(text) from public;
revoke all on function public.admin_overview(text) from public;
revoke all on function public.admin_user_events(text,text) from public;
revoke all on function public.admin_announce(text,text,text,integer) from public;
revoke all on function public.admin_end_announcement(text,bigint) from public;
revoke all on function public.admin_change_key(text,text) from public;
revoke all on function public.admin_clear_crashes(text) from public;
grant execute on function public.track_heartbeat(text,text,text,text,text,text,text,text,text,integer,integer,boolean,boolean) to anon, authenticated;
grant execute on function public.track_events(text,jsonb) to anon, authenticated;
grant execute on function public.report_crash(text,text,text,text,text,text,text,boolean,bigint) to anon, authenticated;
grant execute on function public.admin_login(text) to anon, authenticated;
grant execute on function public.admin_overview(text) to anon, authenticated;
grant execute on function public.admin_user_events(text,text) to anon, authenticated;
grant execute on function public.admin_announce(text,text,text,integer) to anon, authenticated;
grant execute on function public.admin_end_announcement(text,bigint) to anon, authenticated;
grant execute on function public.admin_change_key(text,text) to anon, authenticated;
grant execute on function public.admin_clear_crashes(text) to anon, authenticated;
