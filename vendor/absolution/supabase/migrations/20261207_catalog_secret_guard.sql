-- Owner Console: refuse to publish a plugin whose {placeholder} is actually a pasted API key.
-- (Everything in mx_catalog is sent to every phone through mx_remote, so a key there is public.)
create or replace function admin_private.looks_like_secret(s text) returns boolean
language sql immutable as $$
  select s is not null and length(s) >= 20 and s ~ '[0-9]' and s ~ '[a-z]' and s ~ '[A-Z]' and s !~ '^[A-Z0-9_]+$'
$$;
revoke all on function admin_private.looks_like_secret(text) from public, anon, authenticated;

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
  if p_kind = 'plugin' and (
       exists (select 1 from jsonb_array_elements(coalesce(p_data->'settings', '[]'::jsonb)) s
               where admin_private.looks_like_secret(s->>'key') or admin_private.looks_like_secret(s->>'label'))
    or exists (select 1 from jsonb_each_text(coalesce(p_data->'headers', '{}'::jsonb)) h, regexp_matches(h.value, '\{([^}]+)\}', 'g') m
               where admin_private.looks_like_secret(m[1]))
  ) then
    return jsonb_build_object('ok', false, 'error',
      'That looks like a real API key inside { }. Write a name instead, e.g. Authorization: Bearer {api_key}. Each user types their own key in the app; anything published here is visible to every phone.');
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
