-- MAGIN X: "new version" announcements with an in-app Install button (Owner Console → Announcements).
-- An announcement can be flagged as an update. While it is live, every phone also gets the LATEST MAGIN X build
-- from the public site catalog (site_items 'maginx': version, build, parts[], sha256), so the app can download,
-- verify and hand the APK to Android's package installer. Phones that already run that build see no Install button.

alter table public.mx_announcements add column if not exists is_update boolean not null default false;

-- Latest public MAGIN X build (only https parts inside our own storage bucket are passed on).
create or replace function admin_private.mx_latest_build() returns jsonb
language sql stable security definer set search_path = public as $$
  select jsonb_build_object(
           'version', si.data->>'version', 'build', (si.data->>'build')::int, 'size', (si.data->>'size')::bigint,
           'sha256', si.data->>'sha256', 'file_name', si.data->>'file_name', 'changelog', si.data->>'changelog',
           'parts', coalesce((select jsonb_agg(jsonb_build_object('url', p->>'url', 'size', (p->>'size')::bigint))
                                from jsonb_array_elements(si.data->'parts') p
                               where p->>'url' like 'https://ykutypzblaanhvxzrmar.supabase.co/storage/v1/object/public/%'), '[]'::jsonb))
    from public.site_items si
   where si.slug = 'maginx' and (si.data->>'build') ~ '^[0-9]+$'
$$;

-- The live announcement as the phone sees it.
create or replace function admin_private.mx_live_announcement() returns jsonb
language plpgsql stable security definer set search_path = public as $$
declare a record; res jsonb;
begin
  select id, title, body, is_update into a
    from public.mx_announcements where active and (expires_at is null or expires_at > now())
   order by created_at desc limit 1;
  if not found then return null; end if;
  res := jsonb_build_object('id', a.id, 'title', a.title, 'body', a.body);
  if a.is_update then res := res || jsonb_build_object('update', admin_private.mx_latest_build()); end if;
  return res;
end $$;

-- Heartbeat: unchanged telemetry, but the announcement now carries the update block.
create or replace function public.mx_heartbeat(p_install text, p_tok text, p_version text, p_device text, p_android text,
  p_locale text, p_new_session boolean, p_msgs int, p_persona text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare s text := admin_private.mx_sub(p_tok); m int := least(greatest(coalesce(p_msgs, 0), 0), 500);
begin
  if p_install is null or p_install !~ '^[0-9a-f-]{16,40}$' then return jsonb_build_object('ok', false); end if;
  insert into public.mx_installs as i (install, sub, version, device, android, locale, sessions, msgs_total, persona)
  values (p_install, s, left(p_version, 40), left(p_device, 80), left(p_android, 20), left(p_locale, 20), 1, m, left(p_persona, 30))
  on conflict (install) do update set
    sub = coalesce(excluded.sub, i.sub), version = excluded.version, device = excluded.device, android = excluded.android,
    locale = excluded.locale, last_seen = now(), persona = coalesce(excluded.persona, i.persona),
    sessions = i.sessions + case when p_new_session then 1 else 0 end, msgs_total = i.msgs_total + m;
  insert into public.mx_daily as d (day, install, msgs) values (current_date, p_install, m)
  on conflict (day, install) do update set msgs = d.msgs + excluded.msgs;
  return jsonb_build_object('ok', true, 'announcement', admin_private.mx_live_announcement());
end $$;

-- For phones with usage stats switched off: the announcement only, nothing recorded.
create or replace function public.mx_announcement() returns jsonb
language sql stable security definer set search_path = public as $$
  select jsonb_build_object('ok', true, 'announcement', admin_private.mx_live_announcement())
$$;

-- Owner: broadcast, optionally as an update with the Install button.
create or replace function public.admin_mx_announce2(p_key text, p_title text, p_body text, p_hours int, p_update boolean) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key); nid bigint; lb jsonb;
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if coalesce(length(trim(p_title)), 0) = 0 or coalesce(length(trim(p_body)), 0) = 0 then
    return jsonb_build_object('ok', false, 'error', 'Title and message are required.');
  end if;
  if coalesce(p_update, false) then
    lb := admin_private.mx_latest_build();
    if lb is null or jsonb_array_length(lb->'parts') = 0 then
      return jsonb_build_object('ok', false, 'error', 'No published MAGIN X build yet. Run a build first.');
    end if;
  end if;
  update mx_announcements set active = false where active;
  insert into mx_announcements (title, body, expires_at, is_update)
  values (left(p_title, 120), left(p_body, 2000), case when coalesce(p_hours, 0) > 0 then now() + make_interval(hours => p_hours) end,
          coalesce(p_update, false))
  returning id into nid;
  return jsonb_build_object('ok', true, 'id', nid, 'build', lb);
end $$;

-- Owner: what an update announcement would ship right now (for the console preview).
create or replace function public.admin_mx_latest_build(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return jsonb_build_object('ok', true, 'build', admin_private.mx_latest_build());
end $$;

revoke all on function admin_private.mx_latest_build() from public;
revoke all on function admin_private.mx_live_announcement() from public;
revoke all on function public.mx_announcement() from public;
revoke all on function public.admin_mx_announce2(text, text, text, int, boolean) from public;
revoke all on function public.admin_mx_latest_build(text) from public;
grant execute on function public.mx_announcement() to anon, authenticated;
grant execute on function public.admin_mx_announce2(text, text, text, int, boolean) to anon, authenticated;
grant execute on function public.admin_mx_latest_build(text) to anon, authenticated;
