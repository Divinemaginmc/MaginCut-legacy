-- v-2:4 · Unique @handles (IDENTITY_ENGINE §3).
-- Everyone picks their own @handle; nobody gets an auto name. A handle is owned by a random
-- per-install secret: the server only stores its SHA-256, so knowing someone's chat id or
-- account id is not enough to take or release their name. Handles unused for 180 days free up.
-- Only the security-definer functions below touch the table (RLS on, no policies).

create table if not exists public.app_handles (
  handle_lc  text primary key,
  handle     text not null,
  owner_hash text not null,
  chat_id    text,
  claimed_at timestamptz not null default now(),
  seen_at    timestamptz not null default now()
);
create index if not exists app_handles_owner on public.app_handles(owner_hash);
create index if not exists app_handles_claimed on public.app_handles(claimed_at desc);
alter table public.app_handles enable row level security;

-- 3–20 chars: a–z, 0–9, _ and . ; starts and ends with a letter/digit; no "..";
-- never the old default or a name that looks official.
create or replace function public.handle_ok(p text) returns boolean
language sql immutable set search_path = public as $$
  select p is not null
     and p ~ '^[a-z0-9][a-z0-9_.]{1,18}[a-z0-9]$'
     and p !~ '\.\.'
     and p !~ '(magin|admin|absolution|official|moderator|support|owner|staff)'
     and p not in ('shadow_01', 'shadow01', 'root', 'system', 'help', 'null', 'undefined', 'me', 'you', 'everyone', 'here')
$$;

create or replace function public.handle_free(h text) returns boolean
language sql stable security definer set search_path = public as $$
  select not exists (select 1 from public.app_handles where handle_lc = h and seen_at > now() - interval '180 days')
$$;

create or replace function public.handle_suggest(h text) returns text
language plpgsql volatile security definer set search_path = public as $$
declare cand text; base text := regexp_replace(left(h, 15), '[_.]+$', '');
begin
  for i in 1..15 loop
    cand := base || '_' || (100 + floor(random() * 900))::int::text;
    if public.handle_free(cand) then return cand; end if;
  end loop;
  return null;
end $$;

-- Live check while typing: free | yours | taken (+ suggestion) | invalid.
create or replace function public.handle_check(p_handle text, p_key text) returns jsonb
language plpgsql volatile security definer set search_path = public as $$
declare h text := lower(trim(coalesce(p_handle, ''))); r public.app_handles; kh text;
begin
  if not public.handle_ok(h) then return jsonb_build_object('status', 'invalid'); end if;
  if coalesce(length(p_key), 0) >= 16 then kh := encode(extensions.digest(p_key, 'sha256'), 'hex'); end if;
  select * into r from public.app_handles where handle_lc = h;
  if not found or r.seen_at <= now() - interval '180 days' then return jsonb_build_object('status', 'free'); end if;
  if kh is not null and r.owner_hash = kh then return jsonb_build_object('status', 'yours'); end if;
  return jsonb_build_object('status', 'taken', 'suggest', public.handle_suggest(h));
end $$;

-- Claim (or re-confirm) a handle. Atomic per name; frees the caller's previous handle.
-- Calling it again with the same name just refreshes seen_at (the app does this at launch).
create or replace function public.handle_claim(p_handle text, p_key text, p_chat text) returns jsonb
language plpgsql volatile security definer set search_path = public as $$
declare
  shown text := trim(coalesce(p_handle, ''));
  h text := lower(shown);
  kh text; r public.app_handles;
begin
  if not public.handle_ok(h) then return jsonb_build_object('status', 'invalid'); end if;
  if coalesce(length(p_key), 0) < 16 or length(p_key) > 200 then return jsonb_build_object('status', 'error', 'error', 'bad key'); end if;
  kh := encode(extensions.digest(p_key, 'sha256'), 'hex');
  perform pg_advisory_xact_lock(hashtext('handle:' || h));
  select * into r from public.app_handles where handle_lc = h;
  if found and r.owner_hash <> kh and r.seen_at > now() - interval '180 days' then
    return jsonb_build_object('status', 'taken', 'suggest', public.handle_suggest(h));
  end if;
  -- Anti-squat: a burst of brand-new claims across everyone means a script, not people.
  if (not found or r.owner_hash <> kh)
     and (select count(*) from public.app_handles where claimed_at > now() - interval '1 minute') > 60 then
    return jsonb_build_object('status', 'busy');
  end if;
  delete from public.app_handles where owner_hash = kh and handle_lc <> h;
  insert into public.app_handles(handle_lc, handle, owner_hash, chat_id)
  values (h, left(shown, 20), kh, left(nullif(p_chat, ''), 80))
  on conflict (handle_lc) do update set
    handle = excluded.handle,
    chat_id = coalesce(excluded.chat_id, app_handles.chat_id),
    claimed_at = case when app_handles.owner_hash = excluded.owner_hash then app_handles.claimed_at else now() end,
    owner_hash = excluded.owner_hash,
    seen_at = now();
  return jsonb_build_object('status', 'ok', 'handle', left(shown, 20));
end $$;

-- Owner Console: newest handles + release one (squatting, impersonation, abuse reports).
create or replace function public.admin_handles(p_key text, p_query text default '') returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); q text := lower(trim(coalesce(p_query, '')));
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object('handles', coalesce((
    select jsonb_agg(jsonb_build_object('handle', handle, 'chat', chat_id, 'claimed', claimed_at, 'seen', seen_at) order by claimed_at desc)
    from (select * from public.app_handles where q = '' or handle_lc like '%' || q || '%' order by claimed_at desc limit 100) t
  ), '[]'::jsonb), 'total', (select count(*) from public.app_handles));
end $$;

create or replace function public.admin_handle_release(p_key text, p_handle text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); n int;
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  delete from public.app_handles where handle_lc = lower(trim(coalesce(p_handle, '')));
  get diagnostics n = row_count;
  return jsonb_build_object('ok', n > 0);
end $$;

revoke all on function public.handle_free(text), public.handle_suggest(text) from public, anon, authenticated;
grant execute on function public.handle_ok(text), public.handle_check(text, text), public.handle_claim(text, text, text),
  public.admin_handles(text, text), public.admin_handle_release(text, text) to anon, authenticated;

-- Account deletion also frees the handle (the app sends the same key).
create or replace function public.handle_release_mine(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if coalesce(length(p_key), 0) < 16 then return jsonb_build_object('ok', false); end if;
  delete from public.app_handles where owner_hash = encode(extensions.digest(p_key, 'sha256'), 'hex');
  return jsonb_build_object('ok', true);
end $$;
grant execute on function public.handle_release_mine(text) to anon, authenticated;
