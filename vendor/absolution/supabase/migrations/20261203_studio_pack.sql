-- Absolution Director (Theme engine admin level): the design the owner publishes to every user.
-- Read: anyone (studio_pack_get, the active pack only). Write: owner passphrase only (admin_studio_*),
-- checked server-side by admin_private.check_key (bcrypt + lockout, see 20261129_absolution_monitoring.sql).

create table if not exists public.app_studio_pack (
  id bigserial primary key,
  pack text not null,
  note text,
  active boolean not null default true,
  published_at timestamptz not null default now()
);
alter table public.app_studio_pack enable row level security;
-- No policies: tables are only reachable through the functions below.

create or replace function public.studio_pack_get() returns jsonb
language sql security definer set search_path = public stable as $$
  select coalesce(
    (select jsonb_build_object('pack', pack, 'at', published_at) from app_studio_pack where active order by id desc limit 1),
    jsonb_build_object('pack', '')
  );
$$;

create or replace function public.admin_studio_publish(p_key text, p_pack text, p_note text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare new_id bigint; err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  if coalesce(p_pack, '') not like 'absolution-studio-pack/1%' then return jsonb_build_object('error', 'Not a studio pack.'); end if;
  if length(p_pack) > 200000 then return jsonb_build_object('error', 'Pack too large.'); end if;
  update app_studio_pack set active = false where active;
  insert into app_studio_pack(pack, note) values (p_pack, left(coalesce(p_note, ''), 120)) returning id into new_id;
  return jsonb_build_object('ok', true, 'id', new_id);
end $$;

create or replace function public.admin_studio_unpublish(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  update app_studio_pack set active = false where active;
  return jsonb_build_object('ok', true);
end $$;

revoke all on function public.studio_pack_get() from public;
revoke all on function public.admin_studio_publish(text, text, text) from public;
revoke all on function public.admin_studio_unpublish(text) from public;
grant execute on function public.studio_pack_get() to anon, authenticated;
grant execute on function public.admin_studio_publish(text, text, text) to anon, authenticated;
grant execute on function public.admin_studio_unpublish(text) to anon, authenticated;
