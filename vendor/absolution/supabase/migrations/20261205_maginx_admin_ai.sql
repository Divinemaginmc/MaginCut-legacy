-- MAGIN X admin AI (owner console → "MAGIN X AI" section).
--
--  * mx_models      : OpenAI-compatible engines the owner connects (URL + model, key or keyless). Keys live in
--                     admin_private.mx_model_keys and are only ever read by the maginx-llm / maginx-admin edge
--                     functions (shared-secret RPCs below). Phones never see model names, URLs or keys: they call
--                     the maginx-llm proxy, which picks the engine.
--  * mx_catalog     : plugins (remote MCP servers), skills and image templates the owner publishes; phones pull them
--                     with mx_remote() and show them next to the built-in ones.
--  * mx_reports     : + the whole chat (thread) and debug info, so a reported chat can be replayed in the console.
--  * own accounts   : "MAGIN X account" (email + password, bcrypt) next to Google sign-in, same mxs_ sessions.
--  * site_items     : + 'content' items (website text, links, trailers) the owner edits from the console.
--
-- Same security model as before: RLS on, no policies, no table grants; only validated SECURITY DEFINER RPCs.

-- ------------------------------------------------------------------ columns on existing tables

alter table public.mx_accounts add column if not exists provider text not null default 'google';
alter table public.mx_accounts add column if not exists disabled boolean not null default false;
alter table public.mx_installs add column if not exists cfg_ver bigint;
alter table public.mx_installs add column if not exists cfg_at timestamptz;
alter table public.mx_reports add column if not exists thread jsonb;
alter table public.mx_reports add column if not exists debug jsonb;
alter table public.mx_reports add column if not exists note text;

alter table public.site_items drop constraint if exists site_items_kind_check;
alter table public.site_items add constraint site_items_kind_check check (kind in ('app', 'media', 'content'));

-- ------------------------------------------------------------------ new tables

create table if not exists public.mx_models (
  id         text primary key check (id ~ '^[a-z0-9-]{2,40}$'),
  label      text not null,
  base_url   text not null check (base_url ~ '^https://'),
  model      text not null,
  enabled    boolean not null default true,
  priority   int not null default 100,
  vision     boolean not null default false,
  tools      boolean not null default true,
  deep       boolean not null default false,
  notes      text,
  last_test  jsonb,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists admin_private.mx_model_keys (
  id      text primary key references public.mx_models(id) on delete cascade,
  api_key text not null
);

create table if not exists public.mx_catalog (
  kind       text not null check (kind in ('plugin', 'skill', 'template')),
  id         text not null check (id ~ '^[a-z0-9_-]{2,48}$'),
  data       jsonb not null default '{}'::jsonb,
  enabled    boolean not null default true,
  sort       int not null default 100,
  updated_at timestamptz not null default now(),
  primary key (kind, id)
);

create table if not exists admin_private.mx_passwords (
  sub          text primary key references public.mx_accounts(sub) on delete cascade,
  email        text not null unique,
  hash         text not null,
  fails        int not null default 0,
  locked_until timestamptz
);

create table if not exists admin_private.mx_signups (
  who text not null,
  at  timestamptz not null default now()
);
create index if not exists mx_signups_who_at on admin_private.mx_signups(who, at);

create table if not exists public.mx_llm_usage (
  day date not null,
  who text not null,
  n   int not null default 0,
  primary key (day, who)
);

alter table public.mx_models enable row level security;
alter table public.mx_catalog enable row level security;
alter table public.mx_llm_usage enable row level security;
revoke all on public.mx_models, public.mx_catalog, public.mx_llm_usage from anon, authenticated;

-- ------------------------------------------------------------------ helpers (not callable by clients)

create or replace function admin_private.mx_bump() returns bigint
language plpgsql security definer set search_path = public as $$
declare nv bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
begin
  insert into admin_private.config (k, v) values ('mx_cfg_ver', nv::text)
  on conflict (k) do update set v = excluded.v;
  return nv;
end $$;
revoke all on function admin_private.mx_bump() from public, anon, authenticated;

create or replace function admin_private.mx_ver() returns bigint
language sql stable security definer set search_path = public as $$
  select coalesce((select v::bigint from admin_private.config where k = 'mx_cfg_ver'), 1);
$$;
revoke all on function admin_private.mx_ver() from public, anon, authenticated;

create or replace function admin_private.fn_ok(p_secret text) returns boolean
language plpgsql stable security definer set search_path = public, extensions as $$
declare h text;
begin
  select v into h from admin_private.config where k = 'mx_fn_secret';
  return h is not null and p_secret is not null and encode(extensions.digest(p_secret, 'sha256'), 'hex') = h;
end $$;
revoke all on function admin_private.fn_ok(text) from public, anon, authenticated;

-- Caller IP as PostgREST sees it (first X-Forwarded-For hop), for sign-up rate limits.
create or replace function admin_private.caller_ip() returns text
language sql stable as $$
  select coalesce(split_part(coalesce(current_setting('request.headers', true)::json->>'x-forwarded-for', ''), ',', 1), '');
$$;
revoke all on function admin_private.caller_ip() from public, anon, authenticated;

-- Disabled accounts can't use their sessions any more.
create or replace function admin_private.mx_sub(p_tok text) returns text
language plpgsql security definer set search_path = public, extensions as $$
declare s text;
begin
  if p_tok is null or p_tok not like 'mxs\_%' then return null; end if;
  select x.sub into s from public.mx_sessions x join public.mx_accounts a on a.sub = x.sub
   where x.token_hash = encode(extensions.digest(p_tok, 'sha256'), 'hex') and x.expires_at > now() and not a.disabled;
  if s is not null then update public.mx_accounts set last_seen = now() where sub = s; end if;
  return s;
end $$;
revoke all on function admin_private.mx_sub(text) from public, anon, authenticated;

create or replace function admin_private.mx_new_session(p_sub text) returns text
language plpgsql security definer set search_path = public, extensions as $$
declare tok text;
begin
  delete from public.mx_sessions where expires_at < now();
  tok := 'mxs_' || encode(extensions.gen_random_bytes(32), 'hex');
  insert into public.mx_sessions (token_hash, sub, expires_at)
  values (encode(extensions.digest(tok, 'sha256'), 'hex'), p_sub, now() + interval '180 days');
  return tok;
end $$;
revoke all on function admin_private.mx_new_session(text) from public, anon, authenticated;

-- Google sign-in (maginx-auth edge function): same as before, but refuses disabled accounts.
create or replace function public.mx_session_issue(p_secret text, p_sub text, p_email text, p_name text, p_picture text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare tok text; dis boolean;
begin
  if not admin_private.fn_ok(p_secret) then
    perform pg_sleep(0.5);
    return jsonb_build_object('ok', false, 'error', 'forbidden');
  end if;
  if p_sub is null or p_sub !~ '^[0-9]{5,40}$' then
    return jsonb_build_object('ok', false, 'error', 'bad account');
  end if;
  select disabled into dis from public.mx_accounts where sub = p_sub;
  if coalesce(dis, false) then return jsonb_build_object('ok', false, 'error', 'This account has been disabled.'); end if;
  insert into public.mx_accounts as a (sub, email, name, picture, provider)
  values (p_sub, left(p_email, 200), left(p_name, 120), left(p_picture, 500), 'google')
  on conflict (sub) do update set email = excluded.email, name = excluded.name, picture = excluded.picture, last_seen = now();
  tok := admin_private.mx_new_session(p_sub);
  return jsonb_build_object('ok', true, 'token', tok, 'sub', p_sub, 'email', p_email, 'name', p_name, 'picture', p_picture);
end $$;

-- ------------------------------------------------------------------ MAGIN X accounts (email + password)

create or replace function admin_private.mx_create_account(p_email text, p_password text, p_name text, p_provider text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare e text := lower(trim(coalesce(p_email, ''))); s text; n text := left(trim(coalesce(p_name, '')), 120);
begin
  if e !~ '^[^@\s]{1,64}@[^@\s]{1,190}\.[a-z]{2,24}$' then return jsonb_build_object('ok', false, 'error', 'Enter a valid email address.'); end if;
  if coalesce(length(p_password), 0) < 8 then return jsonb_build_object('ok', false, 'error', 'Use a password with at least 8 characters.'); end if;
  if length(p_password) > 200 then return jsonb_build_object('ok', false, 'error', 'That password is too long.'); end if;
  if exists (select 1 from admin_private.mx_passwords where email = e) then
    return jsonb_build_object('ok', false, 'error', 'An account with this email already exists. Sign in instead.');
  end if;
  s := 'mx_' || replace(gen_random_uuid()::text, '-', '');
  insert into public.mx_accounts (sub, email, name, picture, provider) values (s, e, nullif(n, ''), null, coalesce(p_provider, 'magin'));
  insert into admin_private.mx_passwords (sub, email, hash) values (s, e, extensions.crypt(p_password, extensions.gen_salt('bf', 10)));
  return jsonb_build_object('ok', true, 'sub', s, 'email', e, 'name', n);
end $$;
revoke all on function admin_private.mx_create_account(text, text, text, text) from public, anon, authenticated;

create or replace function public.mx_register(p_email text, p_password text, p_name text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare ip text := admin_private.caller_ip(); r jsonb; is_open boolean;
begin
  select coalesce((select c.v from admin_private.config c where c.k = 'mx_signup_open'), 'true') = 'true' into is_open;
  if not is_open then return jsonb_build_object('ok', false, 'error', 'New MAGIN X accounts are paused right now. Use Google sign-in.'); end if;
  if (select count(*) from admin_private.mx_signups where who = ip and at > now() - interval '1 hour') >= 5 then
    return jsonb_build_object('ok', false, 'error', 'Too many new accounts from this network. Try again later.');
  end if;
  r := admin_private.mx_create_account(p_email, p_password, p_name, 'magin');
  if not (r->>'ok')::boolean then return r; end if;
  insert into admin_private.mx_signups (who) values (ip);
  delete from admin_private.mx_signups where at < now() - interval '1 day';
  return r || jsonb_build_object('token', admin_private.mx_new_session(r->>'sub'), 'picture', '');
end $$;

create or replace function public.mx_login(p_email text, p_password text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare e text := lower(trim(coalesce(p_email, ''))); p record; a record;
begin
  select * into p from admin_private.mx_passwords where email = e;
  if not found then
    perform pg_sleep(0.4);
    return jsonb_build_object('ok', false, 'error', 'Wrong email or password.');
  end if;
  if p.locked_until is not null and p.locked_until > now() then
    return jsonb_build_object('ok', false, 'error', 'Too many wrong tries. Wait 15 minutes and try again.');
  end if;
  if extensions.crypt(coalesce(p_password, ''), p.hash) <> p.hash then
    update admin_private.mx_passwords
       set fails = fails + 1, locked_until = case when fails + 1 >= 8 then now() + interval '15 minutes' end
     where sub = p.sub;
    perform pg_sleep(0.4);
    return jsonb_build_object('ok', false, 'error', 'Wrong email or password.');
  end if;
  select * into a from public.mx_accounts where sub = p.sub;
  if a.disabled then return jsonb_build_object('ok', false, 'error', 'This account has been disabled.'); end if;
  update admin_private.mx_passwords set fails = 0, locked_until = null where sub = p.sub;
  update public.mx_accounts set last_seen = now() where sub = p.sub;
  return jsonb_build_object('ok', true, 'token', admin_private.mx_new_session(p.sub), 'sub', p.sub,
                            'email', a.email, 'name', coalesce(a.name, ''), 'picture', coalesce(a.picture, ''));
end $$;

create or replace function public.mx_password_change(p_tok text, p_old text, p_new text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare s text := admin_private.mx_sub(p_tok); h text;
begin
  if s is null then return jsonb_build_object('ok', false, 'error', 'signed_out'); end if;
  select hash into h from admin_private.mx_passwords where sub = s;
  if h is null then return jsonb_build_object('ok', false, 'error', 'This account signs in with Google.'); end if;
  if extensions.crypt(coalesce(p_old, ''), h) <> h then return jsonb_build_object('ok', false, 'error', 'Your current password is wrong.'); end if;
  if coalesce(length(p_new), 0) < 8 then return jsonb_build_object('ok', false, 'error', 'Use at least 8 characters.'); end if;
  update admin_private.mx_passwords set hash = extensions.crypt(p_new, extensions.gen_salt('bf', 10)) where sub = s;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ app: remote config + reports

-- Plugins, skills and templates the owner published, plus whether the cloud engine is on.
-- Never includes model names, URLs or keys. [p_ver] = what the phone has; same version = tiny answer.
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
                           from mx_catalog c where c.kind = 'template' and c.enabled), '[]'::jsonb));
end $$;

-- "Report" with the whole chat + debug info (engine, timings, tools, persona, skills, errors).
create or replace function public.mx_report2(p_install text, p_tok text, p_kind text, p_body text, p_version text, p_thread jsonb, p_debug jsonb)
returns jsonb language plpgsql security definer set search_path = public as $$
declare n int; nid bigint;
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' or coalesce(length(p_body), 0) < 2 then
    return jsonb_build_object('ok', false);
  end if;
  if length(coalesce(p_thread::text, '')) > 250000 or length(coalesce(p_debug::text, '')) > 60000 then
    return jsonb_build_object('ok', false, 'error', 'Report too large.');
  end if;
  select count(*) into n from public.mx_reports where install = p_install and at > now() - interval '1 hour';
  if n >= 20 then return jsonb_build_object('ok', false, 'error', 'Too many reports, try later.'); end if;
  insert into public.mx_reports (install, sub, kind, body, version, thread, debug)
  values (p_install, admin_private.mx_sub(p_tok), left(coalesce(p_kind, 'chat'), 30), left(p_body, 6000), left(p_version, 40), p_thread, p_debug)
  returning id into nid;
  return jsonb_build_object('ok', true, 'id', nid);
end $$;

-- ------------------------------------------------------------------ edge functions (shared secret)

-- maginx-llm: the enabled engines (with keys) in priority order, and a per-caller daily cap.
create or replace function public.mx_fn_models(p_secret text, p_who text, p_cap int) returns jsonb
language plpgsql security definer set search_path = public as $$
declare cnt int;
begin
  if not admin_private.fn_ok(p_secret) then return jsonb_build_object('ok', false, 'error', 'forbidden'); end if;
  if p_who is not null then
    insert into public.mx_llm_usage as u (day, who, n) values (current_date, left(p_who, 80), 1)
    on conflict (day, who) do update set n = u.n + 1 returning u.n into cnt;
    if cnt > coalesce(p_cap, 400) then return jsonb_build_object('ok', false, 'error', 'limit'); end if;
    delete from public.mx_llm_usage where day < current_date - 30;
  end if;
  return jsonb_build_object('ok', true, 'models', coalesce((
    select jsonb_agg(jsonb_build_object('id', m.id, 'base_url', m.base_url, 'model', m.model, 'vision', m.vision,
                     'tools', m.tools, 'deep', m.deep, 'key', coalesce(k.api_key, '')) order by m.priority, m.id)
      from mx_models m left join admin_private.mx_model_keys k on k.id = m.id where m.enabled), '[]'::jsonb));
end $$;

-- maginx-admin: one saved engine with its key (to test it), after the edge function checked the owner session.
create or replace function public.mx_fn_model(p_secret text, p_id text) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if not admin_private.fn_ok(p_secret) then return jsonb_build_object('ok', false, 'error', 'forbidden'); end if;
  return coalesce((select jsonb_build_object('ok', true, 'id', m.id, 'base_url', m.base_url, 'model', m.model, 'vision', m.vision,
                          'tools', m.tools, 'deep', m.deep, 'key', coalesce(k.api_key, ''))
                     from mx_models m left join admin_private.mx_model_keys k on k.id = m.id where m.id = p_id),
                  jsonb_build_object('ok', false, 'error', 'Unknown engine'));
end $$;

create or replace function public.mx_fn_model_tested(p_secret text, p_id text, p_result jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if not admin_private.fn_ok(p_secret) then return jsonb_build_object('ok', false, 'error', 'forbidden'); end if;
  update mx_models set last_test = p_result || jsonb_build_object('at', now()) where id = p_id;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ owner console

create or replace function public.admin_check(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return jsonb_build_object('ok', true);
end $$;

-- Everything the "MAGIN X AI" pages show (keys never leave the database: only has_key).
create or replace function public.admin_mx_ai(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); cur_ver bigint := admin_private.mx_ver();
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object(
    'ver', cur_ver,
    'signup_open', coalesce((select c.v from admin_private.config c where c.k = 'mx_signup_open'), 'true') = 'true',
    'models', coalesce((select jsonb_agg(jsonb_build_object('id', m.id, 'label', m.label, 'base_url', m.base_url, 'model', m.model,
        'enabled', m.enabled, 'priority', m.priority, 'vision', m.vision, 'tools', m.tools, 'deep', m.deep, 'notes', m.notes,
        'last_test', m.last_test, 'has_key', k.id is not null, 'updated_at', m.updated_at) order by m.priority, m.id)
      from mx_models m left join admin_private.mx_model_keys k on k.id = m.id), '[]'::jsonb),
    'llm_today', (select coalesce(sum(n), 0) from mx_llm_usage where day = current_date),
    'llm_callers_today', (select count(*) from mx_llm_usage where day = current_date),
    'catalog', coalesce((select jsonb_agg(jsonb_build_object('kind', kind, 'id', id, 'data', data, 'enabled', enabled,
        'sort', sort, 'updated_at', updated_at) order by kind, sort, id) from mx_catalog), '[]'::jsonb),
    'sync', jsonb_build_object(
        'active_7d', (select count(*) from mx_installs where last_seen > now() - interval '7 days'),
        'synced', (select count(*) from mx_installs where cfg_ver = cur_ver),
        'ever', (select count(*) from mx_installs where cfg_ver is not null),
        'list', coalesce((select jsonb_agg(i) from (
            select install, version, device, cfg_ver, cfg_at, last_seen, (cfg_ver = cur_ver) as current
            from mx_installs where cfg_at is not null order by cfg_at desc limit 25) i), '[]'::jsonb)));
end $$;

create or replace function public.admin_mx_catalog_put(p_key text, p_kind text, p_id text, p_data jsonb, p_enabled boolean, p_sort int)
returns jsonb language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_kind not in ('plugin', 'skill', 'template') then return jsonb_build_object('ok', false, 'error', 'Unknown kind'); end if;
  if p_id is null or p_id !~ '^[a-z0-9_-]{2,48}$' then return jsonb_build_object('ok', false, 'error', 'ID: 2-48 lowercase letters, digits, - or _'); end if;
  if p_data is null or jsonb_typeof(p_data) <> 'object' or length(p_data::text) > 60000 then
    return jsonb_build_object('ok', false, 'error', 'Bad data');
  end if;
  if coalesce(trim(p_data->>'name'), '') = '' then return jsonb_build_object('ok', false, 'error', 'A name is required.'); end if;
  if p_kind = 'plugin' and coalesce(p_data->>'url', '') !~ '^https://' then
    return jsonb_build_object('ok', false, 'error', 'The MCP server URL must start with https://');
  end if;
  if p_kind = 'skill' and coalesce(length(p_data->>'instruction'), 0) < 20 then
    return jsonb_build_object('ok', false, 'error', 'The skill needs an instruction (at least 20 characters).');
  end if;
  if p_kind = 'template' and coalesce(length(p_data->>'prompt'), 0) < 8 then
    return jsonb_build_object('ok', false, 'error', 'The template needs a prompt.');
  end if;
  insert into mx_catalog (kind, id, data, enabled, sort, updated_at)
  values (p_kind, p_id, p_data, coalesce(p_enabled, true), coalesce(p_sort, 100), now())
  on conflict (kind, id) do update set data = excluded.data, enabled = excluded.enabled, sort = excluded.sort, updated_at = now();
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_bump());
end $$;

create or replace function public.admin_mx_catalog_delete(p_key text, p_kind text, p_id text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  delete from mx_catalog where kind = p_kind and id = p_id;
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_bump());
end $$;

-- p_api_key: null = keep the saved key, '' = keyless (remove it), anything else = new key.
create or replace function public.admin_mx_model_put(p_key text, p_id text, p_label text, p_base_url text, p_model text,
  p_enabled boolean, p_priority int, p_vision boolean, p_tools boolean, p_deep boolean, p_notes text, p_api_key text)
returns jsonb language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); u text := regexp_replace(trim(coalesce(p_base_url, '')), '/+$', '');
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_id is null or p_id !~ '^[a-z0-9-]{2,40}$' then return jsonb_build_object('ok', false, 'error', 'ID: 2-40 lowercase letters, digits or -'); end if;
  u := regexp_replace(u, '/chat/completions$', '');
  if u !~ '^https://[^\s/]+' then return jsonb_build_object('ok', false, 'error', 'The base URL must start with https:// (e.g. https://api.example.com/v1)'); end if;
  if coalesce(trim(p_model), '') = '' then return jsonb_build_object('ok', false, 'error', 'Pick a model id.'); end if;
  insert into mx_models (id, label, base_url, model, enabled, priority, vision, tools, deep, notes, updated_at)
  values (p_id, coalesce(nullif(trim(p_label), ''), p_id), u, trim(p_model), coalesce(p_enabled, true), coalesce(p_priority, 100),
          coalesce(p_vision, false), coalesce(p_tools, true), coalesce(p_deep, false), left(p_notes, 500), now())
  on conflict (id) do update set label = excluded.label, base_url = excluded.base_url, model = excluded.model, enabled = excluded.enabled,
     priority = excluded.priority, vision = excluded.vision, tools = excluded.tools, deep = excluded.deep, notes = excluded.notes, updated_at = now();
  if p_api_key is not null then
    if trim(p_api_key) = '' then delete from admin_private.mx_model_keys where id = p_id;
    else insert into admin_private.mx_model_keys (id, api_key) values (p_id, trim(p_api_key))
         on conflict (id) do update set api_key = excluded.api_key;
    end if;
  end if;
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_bump());
end $$;

create or replace function public.admin_mx_model_delete(p_key text, p_id text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  delete from mx_models where id = p_id;
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_bump());
end $$;

-- Reported chats: list (no thread) + one full report + note/done.
create or replace function public.admin_mx_reports(p_key text, p_all boolean) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object('items', coalesce((select jsonb_agg(x) from (
    select r.id, r.kind, left(r.body, 400) as body, r.version, r.at, r.done, r.note, r.install, a.email,
           (r.thread is not null) as has_thread, jsonb_array_length(coalesce(r.thread->'messages', '[]'::jsonb)) as msgs,
           r.debug->>'persona' as persona, r.debug->>'reason' as reason
      from mx_reports r left join mx_accounts a on a.sub = r.sub
     where coalesce(p_all, false) or not r.done
     order by r.done, r.at desc limit 150) x), '[]'::jsonb));
end $$;

create or replace function public.admin_mx_report_get(p_key text, p_id bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return coalesce((select jsonb_build_object('id', r.id, 'kind', r.kind, 'body', r.body, 'version', r.version, 'at', r.at, 'done', r.done,
      'note', r.note, 'install', r.install, 'email', a.email, 'thread', r.thread, 'debug', r.debug,
      'device', i.device, 'android', i.android, 'locale', i.locale)
    from mx_reports r left join mx_accounts a on a.sub = r.sub left join mx_installs i on i.install = r.install where r.id = p_id),
    jsonb_build_object('error', 'Not found'));
end $$;

create or replace function public.admin_mx_report_note(p_key text, p_id bigint, p_note text, p_done boolean) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  update mx_reports set note = left(p_note, 4000), done = coalesce(p_done, done) where id = p_id;
  return jsonb_build_object('ok', true);
end $$;

-- Accounts (Google + MAGIN X).
create or replace function public.admin_mx_accounts(p_key text, p_q text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); q text := '%' || lower(coalesce(trim(p_q), '')) || '%';
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object(
    'total', (select count(*) from mx_accounts),
    'magin', (select count(*) from mx_accounts where provider <> 'google'),
    'google', (select count(*) from mx_accounts where provider = 'google'),
    'disabled', (select count(*) from mx_accounts where disabled),
    'items', coalesce((select jsonb_agg(x) from (
      select a.sub, a.email, a.name, a.picture, a.provider, a.disabled, a.created_at, a.last_seen,
             (select count(*) from mx_chats c where c.sub = a.sub and not c.deleted) as chats,
             (select count(*) from mx_sessions s where s.sub = a.sub and s.expires_at > now()) as sessions,
             (select count(*) from mx_installs i where i.sub = a.sub) as devices
        from mx_accounts a
       where lower(coalesce(a.email, '')) like q or lower(coalesce(a.name, '')) like q
       order by a.last_seen desc limit 300) x), '[]'::jsonb));
end $$;

create or replace function public.admin_mx_account_create(p_key text, p_email text, p_password text, p_name text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return admin_private.mx_create_account(p_email, p_password, p_name, 'magin');
end $$;

-- p_disabled null = unchanged; p_password non-empty = new password (MAGIN X accounts only).
create or replace function public.admin_mx_account_set(p_key text, p_sub text, p_disabled boolean, p_password text, p_name text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if not exists (select 1 from mx_accounts where sub = p_sub) then return jsonb_build_object('ok', false, 'error', 'Unknown account'); end if;
  if p_disabled is not null then
    update mx_accounts set disabled = p_disabled where sub = p_sub;
    if p_disabled then delete from mx_sessions where sub = p_sub; end if;
  end if;
  if p_name is not null then update mx_accounts set name = left(trim(p_name), 120) where sub = p_sub; end if;
  if coalesce(p_password, '') <> '' then
    if length(p_password) < 8 then return jsonb_build_object('ok', false, 'error', 'Use at least 8 characters.'); end if;
    update admin_private.mx_passwords set hash = extensions.crypt(p_password, extensions.gen_salt('bf', 10)), fails = 0, locked_until = null
     where sub = p_sub;
    if not found then return jsonb_build_object('ok', false, 'error', 'This account signs in with Google (no password).'); end if;
    delete from mx_sessions where sub = p_sub;
  end if;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_mx_account_delete(p_key text, p_sub text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  delete from mx_accounts where sub = p_sub;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_mx_signup_open(p_key text, p_open boolean) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  insert into admin_private.config (k, v) values ('mx_signup_open', case when p_open then 'true' else 'false' end)
  on conflict (k) do update set v = excluded.v;
  return jsonb_build_object('ok', true);
end $$;

-- Website: edit content items / trailers; apps (written by CI) only get their text fields merged.
create or replace function public.admin_site_put(p_key text, p_slug text, p_kind text, p_data jsonb, p_sort int) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); cur text; allowed jsonb;
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_slug is null or p_slug !~ '^[a-z0-9-]{1,40}$' then return jsonb_build_object('ok', false, 'error', 'Slug: lowercase letters, digits and -'); end if;
  if p_data is null or jsonb_typeof(p_data) <> 'object' or length(p_data::text) > 60000 then return jsonb_build_object('ok', false, 'error', 'Bad data'); end if;
  select kind into cur from site_items where slug = p_slug;
  if cur = 'app' then
    select coalesce(jsonb_object_agg(k, v), '{}'::jsonb) into allowed from jsonb_each(p_data) as e(k, v)
     where k in ('tagline', 'description', 'changelog', 'features', 'external_url', 'hidden', 'badge');
    update site_items set data = data || allowed, sort = coalesce(p_sort, sort), updated_at = now() where slug = p_slug;
    return jsonb_build_object('ok', true);
  end if;
  if coalesce(p_kind, 'content') not in ('media', 'content') then return jsonb_build_object('ok', false, 'error', 'Kind must be media or content'); end if;
  insert into site_items (slug, kind, data, sort, updated_at) values (p_slug, coalesce(p_kind, 'content'), p_data, coalesce(p_sort, 100), now())
  on conflict (slug) do update set kind = excluded.kind, data = excluded.data, sort = excluded.sort, updated_at = now();
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.admin_site_delete(p_key text, p_slug text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  delete from site_items where slug = p_slug and kind <> 'app';
  if not found then return jsonb_build_object('ok', false, 'error', 'Not found (apps are managed by the build)'); end if;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------------ grants

do $$
declare f text;
begin
  foreach f in array array[
    'public.mx_register(text, text, text)', 'public.mx_login(text, text)', 'public.mx_password_change(text, text, text)',
    'public.mx_remote(text, bigint)', 'public.mx_report2(text, text, text, text, text, jsonb, jsonb)',
    'public.mx_fn_models(text, text, int)', 'public.mx_fn_model(text, text)', 'public.mx_fn_model_tested(text, text, jsonb)',
    'public.admin_check(text)', 'public.admin_mx_ai(text)', 'public.admin_mx_catalog_put(text, text, text, jsonb, boolean, int)',
    'public.admin_mx_catalog_delete(text, text, text)',
    'public.admin_mx_model_put(text, text, text, text, text, boolean, int, boolean, boolean, boolean, text, text)',
    'public.admin_mx_model_delete(text, text)', 'public.admin_mx_reports(text, boolean)', 'public.admin_mx_report_get(text, bigint)',
    'public.admin_mx_report_note(text, bigint, text, boolean)', 'public.admin_mx_accounts(text, text)',
    'public.admin_mx_account_create(text, text, text, text)', 'public.admin_mx_account_set(text, text, boolean, text, text)',
    'public.admin_mx_account_delete(text, text)', 'public.admin_mx_signup_open(text, boolean)',
    'public.admin_site_put(text, text, text, jsonb, int)', 'public.admin_site_delete(text, text)',
    'public.mx_session_issue(text, text, text, text, text)'
  ] loop
    execute format('revoke all on function %s from public', f);
    execute format('grant execute on function %s to anon, authenticated', f);
  end loop;
end $$;
