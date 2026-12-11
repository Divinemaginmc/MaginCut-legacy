-- ☁️ MAGIN-X memory vault: the user's MAGIN-X memory, end-to-end encrypted on the phone
-- (AES-256-GCM, key derived from the Google account, never sent). The server only stores an opaque
-- blob addressed by a one-way slot hash, plus a revision number for "newest wins" sync.
-- Clients only touch it through the SECURITY DEFINER RPCs below (RLS on, no direct table access).

create table if not exists public.magin_memory_vault (
  slot       text primary key check (slot ~ '^[0-9a-f]{64}$'),
  blob       text not null check (length(blob) <= 60000),
  rev        bigint not null default 0,
  updated_at timestamptz not null default now()
);

alter table public.magin_memory_vault enable row level security;
revoke all on public.magin_memory_vault from anon, authenticated;

-- Save my encrypted memory. Only moves forward: an older revision never overwrites a newer one.
create or replace function public.memory_vault_put(p_slot text, p_blob text, p_rev bigint)
returns jsonb
language plpgsql security definer set search_path = public as $$
declare
  cur bigint;
begin
  if p_slot is null or p_slot !~ '^[0-9a-f]{64}$' then
    return jsonb_build_object('ok', false, 'error', 'bad slot');
  end if;
  if p_blob is null or length(p_blob) > 60000 or left(p_blob, 3) <> 'v1:' then
    return jsonb_build_object('ok', false, 'error', 'bad blob');
  end if;
  select rev into cur from public.magin_memory_vault where slot = p_slot;
  if cur is not null and cur > coalesce(p_rev, 0) then
    return jsonb_build_object('ok', false, 'error', 'stale', 'rev', cur);
  end if;
  insert into public.magin_memory_vault as v (slot, blob, rev, updated_at)
  values (p_slot, p_blob, coalesce(p_rev, 0), now())
  on conflict (slot) do update set blob = excluded.blob, rev = excluded.rev, updated_at = now();
  return jsonb_build_object('ok', true, 'rev', coalesce(p_rev, 0));
end $$;

-- Load my encrypted memory ({} when nothing is saved yet).
create or replace function public.memory_vault_get(p_slot text)
returns jsonb
language sql security definer stable set search_path = public as $$
  select coalesce(
    (select jsonb_build_object('blob', blob, 'rev', rev) from public.magin_memory_vault where slot = p_slot),
    '{}'::jsonb
  );
$$;

-- Forget me: delete the cloud copy.
create or replace function public.memory_vault_delete(p_slot text)
returns jsonb
language sql security definer set search_path = public as $$
  with d as (delete from public.magin_memory_vault where slot = p_slot returning 1)
  select jsonb_build_object('ok', true, 'deleted', (select count(*) from d));
$$;

revoke all on function public.memory_vault_put(text, text, bigint) from public;
revoke all on function public.memory_vault_get(text) from public;
revoke all on function public.memory_vault_delete(text) from public;
grant execute on function public.memory_vault_put(text, text, bigint) to anon, authenticated;
grant execute on function public.memory_vault_get(text) to anon, authenticated;
grant execute on function public.memory_vault_delete(text) to anon, authenticated;
