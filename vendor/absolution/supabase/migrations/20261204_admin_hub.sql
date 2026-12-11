-- Combined owner console on the website (absolution-app.vercel.app/admin).
-- One extra read-only RPC for the "System" tab: database + storage usage, row counts,
-- the published Studio packs and owner-session state. Same passphrase/session gate as every admin_* RPC.
create or replace function public.admin_hub_status(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object(
    'generated_at', now(),
    'db_mb', round(pg_database_size(current_database()) / 1048576.0, 1),
    'storage', coalesce((select jsonb_agg(s order by s->>'bucket') from (
        select jsonb_build_object('bucket', bucket_id, 'files', count(*),
               'mb', round(coalesce(sum((metadata->>'size')::bigint), 0) / 1048576.0, 1)) s
        from storage.objects group by bucket_id) x), '[]'::jsonb),
    'tables', jsonb_build_object(
        'app_users', (select count(*) from app_users),
        'app_events', (select count(*) from app_events),
        'app_crashes', (select count(*) from app_crashes),
        'app_reports_open', (select count(*) from app_reports where status = 'open'),
        'app_handles', (select count(*) from app_handles),
        'mx_installs', (select count(*) from mx_installs),
        'mx_accounts', (select count(*) from mx_accounts),
        'mx_chats', (select count(*) from mx_chats where not deleted),
        'mx_reports_open', (select count(*) from mx_reports where not done)),
    'studio', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'note', note, 'active', active,
        'published_at', published_at, 'kb', round(length(pack) / 1024.0, 1)) order by id desc)
        from (select * from app_studio_pack order by id desc limit 10) p), '[]'::jsonb),
    'owner_sessions', (select count(*) from admin_private.sessions where expires_at > now())
  );
end $$;

revoke all on function public.admin_hub_status(text) from public;
grant execute on function public.admin_hub_status(text) to anon, authenticated;
