-- MAGIN X v-1:19 · Cloud Linux: only maginx-apps.vercel.app/api/linux may begin, record or end cloud sessions.
-- Without this, anyone with an install id could call mx_linux_started straight from the public REST API and fill the
-- shared monthly cloud minutes with fake sessions (or skip the starts-per-hour limit in mx_linux_begin).
-- The key lives in admin_private.config under 'mx_linux_api' (set by hand, never in git) and in the Vercel env var
-- MX_LINUX_API of the maginx-apps project. No key configured = these three functions refuse everything (fail closed).
-- mx_linux_status (no secrets) and the owner functions are unchanged.

create or replace function admin_private.mx_linux_api_ok(p_api text) returns boolean
language plpgsql stable security definer set search_path = public as $$
declare want text;
begin
  select c.v into want from admin_private.config c where c.k = 'mx_linux_api';
  return want is not null and length(want) >= 32 and p_api is not null and p_api = want;
end $$;
revoke all on function admin_private.mx_linux_api_ok(text) from public, anon, authenticated;

-- Rename the v1 functions out of the public API, then wrap them with a key check under the same names.
alter function public.mx_linux_begin(text) set schema admin_private;
alter function public.mx_linux_started(text, text, text, text, int, jsonb) set schema admin_private;
alter function public.mx_linux_end(text) set schema admin_private;
revoke all on function admin_private.mx_linux_begin(text) from public, anon, authenticated;
revoke all on function admin_private.mx_linux_started(text, text, text, text, int, jsonb) from public, anon, authenticated;
revoke all on function admin_private.mx_linux_end(text) from public, anon, authenticated;

create or replace function public.mx_linux_begin(p_install text, p_api text default null) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if not admin_private.mx_linux_api_ok(p_api) then return jsonb_build_object('ok', false, 'error', 'The MAGIN X cloud Linux isn''t set up yet.'); end if;
  return admin_private.mx_linux_begin(p_install);
end $$;

create or replace function public.mx_linux_started(p_install text, p_name text, p_url text, p_secret text, p_minutes int, p_ports jsonb,
  p_api text default null) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if not admin_private.mx_linux_api_ok(p_api) then return jsonb_build_object('ok', false, 'error', 'The MAGIN X cloud Linux isn''t set up yet.'); end if;
  return admin_private.mx_linux_started(p_install, p_name, p_url, p_secret, p_minutes, p_ports);
end $$;

create or replace function public.mx_linux_end(p_install text, p_api text default null) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if not admin_private.mx_linux_api_ok(p_api) then return jsonb_build_object('ok', false, 'error', 'The MAGIN X cloud Linux isn''t set up yet.'); end if;
  return admin_private.mx_linux_end(p_install);
end $$;

do $$
declare f text;
begin
  foreach f in array array[
    'public.mx_linux_begin(text, text)', 'public.mx_linux_started(text, text, text, text, int, jsonb, text)', 'public.mx_linux_end(text, text)'] loop
    execute format('revoke all on function %s from public', f);
    execute format('grant execute on function %s to anon, authenticated', f);
  end loop;
end $$;
