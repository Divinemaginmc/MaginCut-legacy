-- MAGIN X v-1:17 · Research mode settings (Owner Console → Research), sent to phones with mx_remote as "research".
-- Stored as JSON text in admin_private.config under 'mx_research' (owner-only), so no new table or catalog kind.

create or replace function admin_private.mx_research_cfg() returns jsonb
language plpgsql stable security definer set search_path = public as $$
declare raw text;
begin
  select v into raw from admin_private.config where k = 'mx_research';
  if raw is null or raw = '' then return '{}'::jsonb; end if;
  return raw::jsonb;
exception when others then
  return '{}'::jsonb;
end $$;
revoke all on function admin_private.mx_research_cfg() from public, anon, authenticated;

create or replace function public.admin_mx_research_get(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return jsonb_build_object('ok', true, 'config', admin_private.mx_research_cfg(), 'ver', admin_private.mx_ver());
end $$;

-- Only the known settings are kept, each clamped (the app clamps again).
create or replace function public.admin_mx_research_put(p_key text, p_config jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  err text := admin_private.check_key(p_key);
  personas jsonb := '{}'::jsonb;
  k text;
  v jsonb;
  clean jsonb;
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_config is null or jsonb_typeof(p_config) <> 'object' or length(p_config::text) > 4000 then
    return jsonb_build_object('ok', false, 'error', 'Bad settings');
  end if;
  if jsonb_typeof(p_config->'personas') = 'object' then
    for k, v in select * from jsonb_each(p_config->'personas') loop
      if k ~ '^[a-z0-9_-]{2,30}$' and jsonb_typeof(v) = 'boolean' then personas := personas || jsonb_build_object(k, v); end if;
    end loop;
  end if;
  clean := jsonb_build_object(
    'on', coalesce((p_config->>'on')::boolean, true),
    'auto', coalesce((p_config->>'auto')::boolean, true),
    'personas', personas,
    'shorts', least(greatest(coalesce((p_config->>'shorts')::int, 4), 1), 8),
    'full_videos', coalesce((p_config->>'full_videos')::boolean, true),
    'reddit', coalesce((p_config->>'reddit')::boolean, true),
    'pages', least(greatest(coalesce((p_config->>'pages')::int, 3), 0), 5),
    'seconds', least(greatest(coalesce((p_config->>'seconds')::int, 45), 15), 120));
  insert into admin_private.config (k, v) values ('mx_research', clean::text)
  on conflict (k) do update set v = excluded.v;
  return jsonb_build_object('ok', true, 'config', clean, 'ver', admin_private.mx_bump());
exception when invalid_text_representation then
  return jsonb_build_object('ok', false, 'error', 'Bad value in settings');
end $$;

-- mx_remote: same as before plus 'research'.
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
    'research', admin_private.mx_research_cfg());
end $$;

do $$
declare f text;
begin
  foreach f in array array['public.admin_mx_research_get(text)', 'public.admin_mx_research_put(text, jsonb)', 'public.mx_remote(text, bigint)'] loop
    execute format('revoke all on function %s from public', f);
    execute format('grant execute on function %s to anon, authenticated', f);
  end loop;
end $$;
