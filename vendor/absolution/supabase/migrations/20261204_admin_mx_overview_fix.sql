-- Fix: admin_mx_overview declared a variable `r` that clashed with the `r` alias of its reports
-- sub-query (42702 "column reference r is ambiguous"), so the MAGIN X owner overview always failed.
create or replace function public.admin_mx_overview(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare v_out jsonb; err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  delete from public.mx_daily where day < current_date - 90;
  select jsonb_build_object(
    'generated_at', now(),
    'installs', (select count(*) from mx_installs),
    'accounts', (select count(*) from mx_accounts),
    'online_now', (select count(*) from mx_installs where last_seen > now() - interval '3 minutes'),
    'active_today', (select count(*) from mx_daily where day = current_date),
    'new_today', (select count(*) from mx_installs where first_seen > date_trunc('day', now())),
    'msgs_today', (select coalesce(sum(msgs), 0) from mx_daily where day = current_date),
    'msgs_total', (select coalesce(sum(msgs_total), 0) from mx_installs),
    'synced_chats', (select count(*) from mx_chats where not deleted),
    'synced_mb', (select round(coalesce(sum(size), 0) / 1048576.0, 2) from mx_chats),
    'open_reports', (select count(*) from mx_reports where not done),
    'daily', (select coalesce(jsonb_agg(d order by d->>'day'), '[]'::jsonb) from (
        select jsonb_build_object('day', to_char(g.day, 'YYYY-MM-DD'),
          'active', (select count(*) from mx_daily x where x.day = g.day::date),
          'msgs', (select coalesce(sum(msgs), 0) from mx_daily x where x.day = g.day::date)) d
        from generate_series((current_date - 13)::timestamp, current_date::timestamp, interval '1 day') as g(day)) y),
    'personas', (select coalesce(jsonb_agg(p), '[]'::jsonb) from (
        select persona, count(*) as n from mx_installs where persona is not null and last_seen > now() - interval '30 days'
        group by persona order by n desc limit 10) p),
    'accounts_list', (select coalesce(jsonb_agg(a), '[]'::jsonb) from (
        select a.email, a.name, a.picture, a.created_at, a.last_seen,
               (select count(*) from mx_chats c where c.sub = a.sub and not c.deleted) as chats
        from mx_accounts a order by a.last_seen desc limit 200) a),
    'installs_list', (select coalesce(jsonb_agg(i), '[]'::jsonb) from (
        select i.install, i.version, i.device, i.android, i.locale, i.first_seen, i.last_seen, i.sessions, i.msgs_total, i.persona,
               a.email, (i.last_seen > now() - interval '3 minutes') as online
        from mx_installs i left join mx_accounts a on a.sub = i.sub order by i.last_seen desc limit 200) i),
    'reports', (select coalesce(jsonb_agg(r), '[]'::jsonb) from (
        select r.id, r.kind, r.body, r.version, r.at, r.done, a.email
        from mx_reports r left join mx_accounts a on a.sub = r.sub order by r.done, r.at desc limit 60) r),
    'announcements', (select coalesce(jsonb_agg(n), '[]'::jsonb) from (
        select id, title, body, active, created_at, expires_at from mx_announcements order by created_at desc limit 20) n)
  ) into v_out;
  return v_out;
end $$;
