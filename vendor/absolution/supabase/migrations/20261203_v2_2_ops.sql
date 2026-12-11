-- Absolution v-2:2 · Ops / Identity / Social / Cinema backend.
--  1. Owner session tokens: admin_login returns a 12 h token (stored hashed); the phone never keeps the
--     passphrase. check_key accepts the passphrase OR a live token, so every admin_* RPC works with both.
--  2. app_config: remote switches / values read by every phone (public read, owner write + history).
--  3. app_reports: "Report a problem" (Settings → Help) and Lounge reports → Owner Console inbox.
--  4. delete_my_data: account deletion removes the user's server rows.
--  5. absolution-media bucket: public film parts (film is no longer inside the APK).

create extension if not exists pgcrypto with schema extensions;

-- ------------------------------------------------------------------ 1. owner session tokens
create table if not exists admin_private.sessions (
  token_hash text primary key,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  device     text
);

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
  if p_key like 'ost\_%' then
    delete from sessions where expires_at < now();
    if exists (select 1 from sessions where token_hash = encode(extensions.digest(p_key, 'sha256'), 'hex') and expires_at > now()) then
      return null;
    end if;
    return 'Wrong passphrase: owner session expired. Unlock again.';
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

-- Login with the passphrase → short-lived token (only the token is kept on the phone).
create or replace function public.admin_login(p_key text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare err text; tok text;
begin
  if p_key like 'ost\_%' then
    return jsonb_build_object('ok', false, 'error', 'Enter the owner passphrase.');
  end if;
  err := admin_private.check_key(p_key);
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  tok := 'ost_' || encode(extensions.gen_random_bytes(32), 'hex');
  insert into admin_private.sessions (token_hash, expires_at)
  values (encode(extensions.digest(tok, 'sha256'), 'hex'), now() + interval '12 hours');
  return jsonb_build_object('ok', true, 'error', null, 'token', tok, 'expires_in', 43200);
end $$;

-- "Lock console" revokes the token on the server.
create or replace function public.admin_logout(p_key text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
begin
  delete from admin_private.sessions where token_hash = encode(extensions.digest(coalesce(p_key, ''), 'sha256'), 'hex');
  return jsonb_build_object('ok', true);
end $$;

-- End every owner session (all devices).
create or replace function public.admin_logout_all(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  delete from admin_private.sessions;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ 2. remote switches
create table if not exists public.app_config (
  k          text primary key check (k ~ '^[a-z0-9_.]{1,64}$'),
  v          jsonb not null,
  updated_at timestamptz not null default now()
);
alter table public.app_config enable row level security;
drop policy if exists app_config_read on public.app_config;
create policy app_config_read on public.app_config for select to anon, authenticated using (true);

create table if not exists admin_private.config_history (
  id bigserial primary key, k text not null, old_v jsonb, new_v jsonb, at timestamptz not null default now()
);

create or replace function public.app_config_get() returns jsonb
language sql security definer set search_path = public stable as $$
  select coalesce(jsonb_object_agg(k, v), '{}'::jsonb) from public.app_config;
$$;

-- p_v = null removes the switch (the app falls back to its built-in default).
create or replace function public.admin_config_set(p_key text, p_k text, p_v jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); old jsonb;
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  if p_k is null or p_k !~ '^[a-z0-9_.]{1,64}$' then return jsonb_build_object('error', 'Bad switch name.'); end if;
  select v into old from public.app_config where k = p_k;
  if p_v is null then
    delete from public.app_config where k = p_k;
  else
    insert into public.app_config (k, v, updated_at) values (p_k, p_v, now())
    on conflict (k) do update set v = excluded.v, updated_at = now();
  end if;
  insert into admin_private.config_history (k, old_v, new_v) values (p_k, old, p_v);
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_config_history(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object('items', coalesce((select jsonb_agg(jsonb_build_object('k', k, 'old', old_v, 'new', new_v, 'at', at) order by id desc)
    from (select * from admin_private.config_history order by id desc limit 50) h), '[]'::jsonb));
end $$;

-- ------------------------------------------------------------------ 3. reports inbox
create table if not exists public.app_reports (
  id         bigserial primary key,
  kind       text not null check (kind in ('problem', 'lounge', 'chat', 'profile')),
  uid        text,
  target     text,
  body       text,
  version    text,
  device     text,
  status     text not null default 'open' check (status in ('open', 'done')),
  created_at timestamptz not null default now()
);
alter table public.app_reports enable row level security; -- no policies: write via RPC, read via admin RPC

create or replace function public.report_submit(p_kind text, p_uid text, p_target text, p_body text, p_version text, p_device text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare recent int;
begin
  if p_kind not in ('problem', 'lounge', 'chat', 'profile') then return jsonb_build_object('ok', false, 'error', 'bad kind'); end if;
  select count(*) into recent from public.app_reports where uid = p_uid and created_at > now() - interval '1 hour';
  if recent >= 20 then return jsonb_build_object('ok', false, 'error', 'Too many reports. Try again later.'); end if;
  insert into public.app_reports (kind, uid, target, body, version, device)
  values (p_kind, left(p_uid, 128), left(p_target, 256), left(p_body, 4000), left(p_version, 64), left(p_device, 128));
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_reports(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object('items', coalesce((select jsonb_agg(to_jsonb(r) order by r.id desc)
    from (select * from public.app_reports order by (status = 'open') desc, id desc limit 100) r), '[]'::jsonb));
end $$;

create or replace function public.admin_report_done(p_key text, p_id bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  update public.app_reports set status = 'done' where id = p_id;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ 4. account deletion
create or replace function public.delete_my_data(p_uid text, p_slot text) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if coalesce(length(p_uid), 0) < 6 then return jsonb_build_object('ok', false, 'error', 'bad uid'); end if;
  delete from public.app_events where uid = p_uid;
  delete from public.app_users where uid = p_uid;
  delete from public.app_progress where uid = p_uid;
  if p_slot ~ '^[0-9a-f]{64}$' then delete from public.magin_memory_vault where slot = p_slot; end if;
  update public.app_reports set uid = null where uid = p_uid;
  return jsonb_build_object('ok', true);
end $$;

grant execute on function public.admin_logout(text), public.admin_logout_all(text), public.app_config_get(),
  public.admin_config_set(text, text, jsonb), public.admin_config_history(text), public.report_submit(text, text, text, text, text, text),
  public.admin_reports(text), public.admin_report_done(text, bigint), public.delete_my_data(text, text) to anon, authenticated;

-- ------------------------------------------------------------------ 5. film bucket (public read)
insert into storage.buckets (id, name, public, file_size_limit)
values ('absolution-media', 'absolution-media', true, 52428800)
on conflict (id) do update set public = true, file_size_limit = 52428800;

-- CI uploads the film parts once (insert only, fixed names; nobody can overwrite or delete them).
drop policy if exists absolution_media_film_insert on storage.objects;
create policy absolution_media_film_insert on storage.objects for insert to anon
  with check (bucket_id = 'absolution-media' and name in ('film/v2/part0', 'film/v2/part1', 'film/v2/part2', 'film/v2/manifest.json'));
