-- MAGIN X v-1:19 · The AI's Linux (Owner Console → Linux).
--  * Settings (tiers on/off, extra command rules, tested plugins, cloud minutes) live as JSON in admin_private.config
--    under 'mx_linux' and reach phones through mx_remote as "linux".
--  * Cloud sessions (the owner's Vercel Sandbox) are tracked in mx_linux_sessions. Only the security-definer functions
--    below touch it; maginx-apps.vercel.app/api/linux calls them with the publishable key.

create or replace function admin_private.mx_linux_cfg() returns jsonb
language plpgsql stable security definer set search_path = public as $$
declare raw text;
begin
  select v into raw from admin_private.config where k = 'mx_linux';
  if raw is null or raw = '' then return '{}'::jsonb; end if;
  return raw::jsonb;
exception when others then
  return '{}'::jsonb;
end $$;
revoke all on function admin_private.mx_linux_cfg() from public, anon, authenticated;

create table if not exists public.mx_linux_sessions (
  id bigserial primary key,
  install text not null,
  name text not null,
  url text not null,
  secret text not null,
  ports jsonb not null default '[]'::jsonb,
  started timestamptz not null default now(),
  expires timestamptz not null,
  ended timestamptz
);
create index if not exists mx_linux_sessions_install on public.mx_linux_sessions (install, started desc);
create index if not exists mx_linux_sessions_started on public.mx_linux_sessions (started desc);
alter table public.mx_linux_sessions enable row level security;
revoke all on public.mx_linux_sessions from anon, authenticated;

-- Minutes a session counts: from start until it ended or expired (whichever came first), never in the future.
create or replace function admin_private.mx_linux_minutes(p_install text, p_since timestamptz) returns numeric
language sql stable security definer set search_path = public as $$
  select coalesce(sum(greatest(extract(epoch from (least(coalesce(ended, now()), expires, now()) - started)), 0)) / 60.0, 0)
  from public.mx_linux_sessions
  where started >= p_since and (p_install is null or install = p_install);
$$;
revoke all on function admin_private.mx_linux_minutes(text, timestamptz) from public, anon, authenticated;

-- ------------------------------------------------------------------ Owner Console

create or replace function public.admin_mx_linux_get(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  err text := admin_private.check_key(p_key);
  m0 timestamptz := date_trunc('month', now());
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return jsonb_build_object(
    'ok', true, 'config', admin_private.mx_linux_cfg(), 'ver', admin_private.mx_ver(),
    'usage', jsonb_build_object(
      'minutes', round(admin_private.mx_linux_minutes(null, m0), 1),
      'sessions', (select count(*) from mx_linux_sessions where started >= m0),
      'people', (select count(distinct install) from mx_linux_sessions where started >= m0),
      'active', (select count(*) from mx_linux_sessions where ended is null and expires > now())),
    'recent', coalesce((select jsonb_agg(jsonb_build_object('install', left(install, 8), 'started', started, 'expires', expires, 'ended', ended,
                          'minutes', round(greatest(extract(epoch from (least(coalesce(ended, now()), expires, now()) - started)), 0) / 60.0, 1)) order by started desc)
                        from (select * from mx_linux_sessions order by started desc limit 25) s), '[]'::jsonb));
end $$;

-- Only known settings are kept, each clamped (the app clamps again).
create or replace function public.admin_mx_linux_put(p_key text, p_config jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  err text := admin_private.check_key(p_key);
  clean jsonb;
  plugins jsonb := '[]'::jsonb;
  p jsonb;
  k text;
  lists jsonb := '{}'::jsonb;
  arr jsonb;
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_config is null or jsonb_typeof(p_config) <> 'object' or length(p_config::text) > 30000 then
    return jsonb_build_object('ok', false, 'error', 'Bad settings');
  end if;
  foreach k in array array['extra_auto', 'extra_ask', 'extra_blocked'] loop
    arr := '[]'::jsonb;
    if jsonb_typeof(p_config->k) = 'array' then
      select coalesce(jsonb_agg(to_jsonb(x)), '[]'::jsonb) into arr
      from (select btrim(e) x from jsonb_array_elements_text(p_config->k) e where btrim(e) <> '' and length(e) <= 300 limit 200) t;
    end if;
    lists := lists || jsonb_build_object(k, arr);
  end loop;
  if jsonb_typeof(p_config->'plugins') = 'array' then
    for p in select * from jsonb_array_elements(p_config->'plugins') limit 40 loop
      if jsonb_typeof(p) = 'object' and coalesce(p->>'id', '') ~ '^[a-z0-9][a-z0-9_-]{0,39}$'
         and length(coalesce(p->>'command', '')) between 1 and 400 then
        plugins := plugins || jsonb_build_array(jsonb_build_object(
          'id', p->>'id', 'name', left(coalesce(nullif(p->>'name', ''), p->>'id'), 60), 'command', p->>'command',
          'description', left(coalesce(p->>'description', ''), 200), 'icon', left(coalesce(nullif(p->>'icon', ''), '🧩'), 8)));
      end if;
    end loop;
  end if;
  clean := jsonb_build_object(
    'on', coalesce((p_config->>'on')::boolean, true),
    'termux', coalesce((p_config->>'termux')::boolean, true),
    'codespaces', coalesce((p_config->>'codespaces')::boolean, true),
    'cloud', coalesce((p_config->>'cloud')::boolean, false),
    'cloud_minutes', least(greatest(coalesce((p_config->>'cloud_minutes')::int, 30), 0), 600),
    'cloud_session', least(greatest(coalesce((p_config->>'cloud_session')::int, 15), 5), 45),
    'cloud_total', least(greatest(coalesce((p_config->>'cloud_total')::int, 240), 0), 6000),
    'notice', left(coalesce(p_config->>'notice', ''), 300)) || lists;
  -- No plugins key = the app's built-in tested list.
  if jsonb_typeof(p_config->'plugins') = 'array' and jsonb_array_length(plugins) > 0 then
    clean := clean || jsonb_build_object('plugins', plugins);
  end if;
  insert into admin_private.config (k, v) values ('mx_linux', clean::text)
  on conflict (k) do update set v = excluded.v;
  return jsonb_build_object('ok', true, 'config', clean, 'ver', admin_private.mx_bump());
exception when invalid_text_representation then
  return jsonb_build_object('ok', false, 'error', 'Bad value in settings');
end $$;

-- Kill switch: marks every running cloud session ended and returns their names (api/linux then stops them).
create or replace function public.admin_mx_linux_end_all(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); names jsonb;
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  with e as (update mx_linux_sessions set ended = now() where ended is null and expires > now() returning name)
  select coalesce(jsonb_agg(name), '[]'::jsonb) into names from e;
  return jsonb_build_object('ok', true, 'names', names);
end $$;

-- ------------------------------------------------------------------ api/linux (cloud sessions)

-- Before creating a sandbox: switched on? minutes left (person + everyone)? an open session to reuse?
create or replace function public.mx_linux_begin(p_install text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  cfg jsonb := admin_private.mx_linux_cfg();
  m0 timestamptz := date_trunc('month', now());
  per int := least(greatest(coalesce((cfg->>'cloud_minutes')::int, 30), 0), 600);
  total int := least(greatest(coalesce((cfg->>'cloud_total')::int, 240), 0), 6000);
  sess int := least(greatest(coalesce((cfg->>'cloud_session')::int, 15), 5), 45);
  used numeric;
  everyone numeric;
  s record;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' then return jsonb_build_object('ok', false, 'error', 'Update MAGIN X and try again.'); end if;
  if not exists (select 1 from mx_installs where install = p_install) then
    return jsonb_build_object('ok', false, 'error', 'Open MAGIN X once while online, then try again.');
  end if;
  if not coalesce((cfg->>'on')::boolean, true) or not coalesce((cfg->>'cloud')::boolean, false) then
    return jsonb_build_object('ok', false, 'error', 'The MAGIN X cloud Linux is switched off right now. Use Termux or your Codespace.');
  end if;
  used := admin_private.mx_linux_minutes(p_install, m0);
  select * into s from mx_linux_sessions where install = p_install and ended is null and expires > now() + interval '90 seconds'
  order by started desc limit 1;
  if found then
    return jsonb_build_object('ok', true, 'reuse', true, 'name', s.name, 'url', s.url, 'secret', s.secret, 'ports', s.ports,
      'expires', (extract(epoch from s.expires) * 1000)::bigint, 'minutes_left', greatest(floor(per - used), 0)::int);
  end if;
  if (select count(*) from mx_linux_sessions where install = p_install and started > now() - interval '1 hour') >= 6 then
    return jsonb_build_object('ok', false, 'error', 'Too many cloud starts this hour. Try again later.');
  end if;
  if per - used < 1 then
    return jsonb_build_object('ok', false, 'error', 'You''ve used your ' || per || ' cloud minutes this month. Termux on your phone and your GitHub Codespace stay free.');
  end if;
  everyone := admin_private.mx_linux_minutes(null, m0);
  if total - everyone < 1 then
    return jsonb_build_object('ok', false, 'error', 'The MAGIN X cloud is full for this month. Termux and your GitHub Codespace still work.');
  end if;
  if (select count(*) from mx_linux_sessions where ended is null and expires > now()) >= 8 then
    return jsonb_build_object('ok', false, 'error', 'The MAGIN X cloud is busy. Try again in a few minutes.');
  end if;
  return jsonb_build_object('ok', true, 'reuse', false,
    'session_minutes', least(sess, floor(per - used)::int, floor(total - everyone)::int),
    'minutes_left', floor(per - used)::int);
end $$;

-- After the sandbox answered: record it. Older open sessions of this person are ended; their names come back to stop.
create or replace function public.mx_linux_started(p_install text, p_name text, p_url text, p_secret text, p_minutes int, p_ports jsonb)
returns jsonb
language plpgsql security definer set search_path = public as $$
declare prev jsonb; exp_at timestamptz;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' or coalesce(p_name, '') !~ '^[A-Za-z0-9_.-]{1,80}$'
     or coalesce(p_url, '') !~ '^https://[a-z0-9.-]+\.vercel\.run/?$' or length(coalesce(p_secret, '')) not between 16 and 128 then
    return jsonb_build_object('ok', false, 'error', 'Bad session');
  end if;
  with e as (update mx_linux_sessions set ended = now() where install = p_install and ended is null returning name)
  select coalesce(jsonb_agg(name), '[]'::jsonb) into prev from e;
  exp_at := now() + make_interval(mins => least(greatest(coalesce(p_minutes, 15), 1), 45));
  insert into mx_linux_sessions (install, name, url, secret, ports, expires)
  values (p_install, p_name, p_url, p_secret, coalesce(p_ports, '[]'::jsonb), exp_at);
  return jsonb_build_object('ok', true, 'old', prev, 'expires', (extract(epoch from exp_at) * 1000)::bigint);
end $$;

create or replace function public.mx_linux_end(p_install text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare names jsonb;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' then return jsonb_build_object('ok', false, 'error', 'Bad install'); end if;
  with e as (update mx_linux_sessions set ended = now() where install = p_install and ended is null and expires > now() returning name)
  select coalesce(jsonb_agg(name), '[]'::jsonb) into names from e;
  return jsonb_build_object('ok', true, 'names', names);
end $$;

create or replace function public.mx_linux_status(p_install text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  cfg jsonb := admin_private.mx_linux_cfg();
  per int := least(greatest(coalesce((cfg->>'cloud_minutes')::int, 30), 0), 600);
  s record;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' then return jsonb_build_object('ok', false, 'error', 'Bad install'); end if;
  select * into s from mx_linux_sessions where install = p_install and ended is null and expires > now() order by started desc limit 1;
  return jsonb_build_object('ok', true,
    'cloud', coalesce((cfg->>'on')::boolean, true) and coalesce((cfg->>'cloud')::boolean, false),
    'minutes', per,
    'minutes_left', greatest(floor(per - admin_private.mx_linux_minutes(p_install, date_trunc('month', now()))), 0)::int,
    'active', case when found then jsonb_build_object('url', s.url, 'expires', (extract(epoch from s.expires) * 1000)::bigint) else null end);
end $$;

-- ------------------------------------------------------------------ mx_remote: same as before plus 'linux'

create or replace function public.mx_remote(p_install text, p_ver bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare cur_ver bigint := admin_private.mx_ver();
begin
  if p_install is not null and p_install ~ '^[0-9a-f-]{16,40}$' then
    update public.mx_installs set cfg_ver = cur_ver, cfg_at = now() where install = p_install;
  end if;
  if p_ver is not null and p_ver = cur_ver then return jsonb_build_object('ok', true, 'ver', cur_ver, 'same', true); end if;
  return jsonb_build_object(
    'ok', true, 'ver', cur_ver,
    'cloud', exists (select 1 from mx_models where enabled),
    'cloud_vision', exists (select 1 from mx_models where enabled and vision),
    'plugins', coalesce((select jsonb_agg(c.data || jsonb_build_object('id', c.id) order by c.sort, c.id)
                         from mx_catalog c where c.kind = 'plugin' and c.enabled), '[]'::jsonb),
    'skills', coalesce((select jsonb_agg(c.data || jsonb_build_object('id', c.id) order by c.sort, c.id)
                        from mx_catalog c where c.kind = 'skill' and c.enabled), '[]'::jsonb),
    'templates', coalesce((select jsonb_agg(c.data || jsonb_build_object('id', c.id) order by c.sort, c.id)
                           from mx_catalog c where c.kind = 'template' and c.enabled), '[]'::jsonb),
    'research', admin_private.mx_research_cfg(),
    'linux', admin_private.mx_linux_cfg());
end $$;

do $$
declare f text;
begin
  foreach f in array array[
    'public.admin_mx_linux_get(text)', 'public.admin_mx_linux_put(text, jsonb)', 'public.admin_mx_linux_end_all(text)',
    'public.mx_linux_begin(text)', 'public.mx_linux_started(text, text, text, text, int, jsonb)', 'public.mx_linux_end(text)',
    'public.mx_linux_status(text)', 'public.mx_remote(text, bigint)'] loop
    execute format('revoke all on function %s from public', f);
    execute format('grant execute on function %s to anon, authenticated', f);
  end loop;
end $$;
