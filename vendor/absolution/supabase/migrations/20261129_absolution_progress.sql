-- Absolution progression board: XP + lifetime Aura per account, so Discover can show everyone's
-- Minecraft XP bar. Clients only touch it through the two SECURITY DEFINER RPCs below.
create table if not exists public.app_progress (
  uid        text primary key,
  chat_id    text,
  name       text,
  xp         integer not null default 0,
  aura       integer not null default 0,
  updated_at timestamptz not null default now()
);

alter table public.app_progress enable row level security;
revoke all on public.app_progress from anon, authenticated;

-- Upsert my progress. XP can only grow (no griefing by lowering), capped to sane bounds.
create or replace function public.progress_sync(
  p_uid text, p_chat_id text, p_name text, p_xp integer, p_aura integer
) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if p_uid is null or length(p_uid) < 6 or length(p_uid) > 128 then
    return jsonb_build_object('error', 'bad uid');
  end if;
  insert into public.app_progress as ap (uid, chat_id, name, xp, aura, updated_at)
  values (p_uid, left(coalesce(p_chat_id, ''), 64), left(coalesce(p_name, ''), 60),
          greatest(0, least(coalesce(p_xp, 0), 10000000)),
          greatest(-1000000, least(coalesce(p_aura, 0), 10000000)), now())
  on conflict (uid) do update set
    chat_id    = excluded.chat_id,
    name       = excluded.name,
    xp         = greatest(ap.xp, excluded.xp),
    aura       = excluded.aura,
    updated_at = now();
  return jsonb_build_object('ok', true);
end $$;

-- Batch read for the Discover list (max 200 uids).
create or replace function public.progress_get(p_uids text[])
returns jsonb
language sql security definer stable set search_path = public as $$
  select coalesce(jsonb_agg(jsonb_build_object('uid', uid, 'xp', xp, 'aura', aura)), '[]'::jsonb)
  from public.app_progress
  where uid = any (p_uids[1:200]);
$$;

revoke all on function public.progress_sync(text, text, text, integer, integer) from public;
revoke all on function public.progress_get(text[]) from public;
grant execute on function public.progress_sync(text, text, text, integer, integer) to anon, authenticated;
grant execute on function public.progress_get(text[]) to anon, authenticated;
