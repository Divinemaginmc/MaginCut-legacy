-- MAGIN X AI Brain: the owner's editable memory about people, groups, lore and behaviour rules.
-- Edited in the Owner Console (🧠 AI Brain), downloaded by every phone (gzip) and used by retrieval, so an entry can be
-- as long as the owner wants: the phone only puts the relevant parts into each reply's prompt.

create table if not exists public.mx_brain (
  id         text primary key check (id ~ '^[a-z0-9_-]{2,64}$'),
  kind       text not null check (kind in ('person', 'group', 'lore', 'rule')),
  data       jsonb not null default '{}'::jsonb,
  enabled    boolean not null default true,
  sort       int not null default 100,
  updated_at timestamptz not null default now()
);
alter table public.mx_brain enable row level security;
revoke all on public.mx_brain from anon, authenticated;

create or replace function admin_private.mx_brain_bump() returns bigint
language plpgsql security definer set search_path = public as $$
declare nv bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
begin
  insert into admin_private.config (k, v) values ('mx_brain_ver', nv::text)
  on conflict (k) do update set v = excluded.v;
  return nv;
end $$;
revoke all on function admin_private.mx_brain_bump() from public, anon, authenticated;

create or replace function admin_private.mx_brain_ver() returns bigint
language sql stable security definer set search_path = public as $$
  select coalesce((select v::bigint from admin_private.config where k = 'mx_brain_ver'), 1);
$$;
revoke all on function admin_private.mx_brain_ver() from public, anon, authenticated;

-- ------------------------------------------------------------------ owner

create or replace function public.admin_mx_brain_list(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_brain_ver(),
    'entries', coalesce((select jsonb_agg(jsonb_build_object('id', b.id, 'kind', b.kind, 'data', b.data, 'enabled', b.enabled,
                                                             'sort', b.sort, 'updated_at', b.updated_at, 'size', length(b.data::text))
                                          order by b.kind, b.sort, b.id) from mx_brain b), '[]'::jsonb));
end $$;

create or replace function public.admin_mx_brain_put(p_key text, p_id text, p_kind text, p_data jsonb, p_enabled boolean, p_sort int)
returns jsonb language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_kind not in ('person', 'group', 'lore', 'rule') then return jsonb_build_object('ok', false, 'error', 'Unknown type'); end if;
  if p_id is null or p_id !~ '^[a-z0-9_-]{2,64}$' then
    return jsonb_build_object('ok', false, 'error', 'ID: 2-64 lowercase letters, digits, - or _');
  end if;
  if p_data is null or jsonb_typeof(p_data) <> 'object' then return jsonb_build_object('ok', false, 'error', 'Bad data'); end if;
  -- Practical ceiling only (5 million characters per entry); the phone uses retrieval, so long memories are fine.
  if length(p_data::text) > 5000000 then return jsonb_build_object('ok', false, 'error', 'This entry is over 5 million characters. Split it in two.'); end if;
  if coalesce(trim(p_data->>'name'), '') = '' then return jsonb_build_object('ok', false, 'error', 'A name is required.'); end if;
  insert into mx_brain (id, kind, data, enabled, sort, updated_at)
  values (p_id, p_kind, p_data, coalesce(p_enabled, true), coalesce(p_sort, 100), now())
  on conflict (id) do update set kind = excluded.kind, data = excluded.data, enabled = excluded.enabled, sort = excluded.sort, updated_at = now();
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_brain_bump());
end $$;

create or replace function public.admin_mx_brain_delete(p_key text, p_id text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  delete from mx_brain where id = p_id;
  return jsonb_build_object('ok', true, 'ver', admin_private.mx_brain_bump());
end $$;

-- ------------------------------------------------------------------ phones

-- The whole enabled brain, or {same: true} when the phone already has this version.
create or replace function public.mx_brain(p_install text, p_ver bigint) returns jsonb
language plpgsql security definer set search_path = public as $$
declare cur bigint := admin_private.mx_brain_ver();
begin
  if p_ver is not null and p_ver = cur then return jsonb_build_object('ok', true, 'ver', cur, 'same', true); end if;
  return jsonb_build_object('ok', true, 'ver', cur,
    'entries', coalesce((select jsonb_agg(b.data || jsonb_build_object('id', b.id, 'kind', b.kind) order by b.kind, b.sort, b.id)
                         from mx_brain b where b.enabled), '[]'::jsonb));
end $$;

do $$
declare f text;
begin
  foreach f in array array[
    'public.admin_mx_brain_list(text)', 'public.admin_mx_brain_put(text, text, text, jsonb, boolean, int)',
    'public.admin_mx_brain_delete(text, text)', 'public.mx_brain(text, bigint)'
  ] loop
    execute format('revoke all on function %s from public', f);
    execute format('grant execute on function %s to anon, authenticated', f);
  end loop;
end $$;
