-- Owner Console "Cloud & memory" view: how MAGIN X account sync is doing (compressed vs plain chats, memory
-- records, storage per account, size spread). Read-only, owner session required, no chat content returned.
create or replace function public.admin_mx_cloud_stats(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('error', err); end if;
  return jsonb_build_object(
    'generated_at', now(),
    'chats', (select count(*) from mx_chats where not deleted and id <> 'mx-profile'),
    'deleted', (select count(*) from mx_chats where deleted),
    'compressed', (select count(*) from mx_chats where not deleted and blob like 'gz1:%'),
    'plain', (select count(*) from mx_chats where not deleted and blob is not null and blob not like 'gz1:%'),
    'bytes', (select coalesce(sum(size), 0) from mx_chats),
    'avg_bytes', (select coalesce(round(avg(size)), 0) from mx_chats where not deleted),
    'memory_profiles', (select count(*) from mx_chats where id = 'mx-profile' and not deleted),
    'synced_24h', (select count(*) from mx_chats where updated > (extract(epoch from now()) * 1000 - 86400000)),
    'per_account', (select coalesce(jsonb_agg(s.x order by (s.x->>'bytes')::bigint desc), '[]'::jsonb) from (
        select jsonb_build_object(
          'email', a.email, 'name', a.name,
          'chats', count(*) filter (where not c.deleted and c.id <> 'mx-profile'),
          'bytes', coalesce(sum(c.size), 0),
          'compressed', count(*) filter (where c.blob like 'gz1:%'),
          'memory', coalesce(bool_or(c.id = 'mx-profile' and not c.deleted), false),
          'last_sync', max(c.updated)) as x
        from mx_chats c left join mx_accounts a on a.sub = c.sub
        group by c.sub, a.email, a.name
        limit 200) s),
    'size_buckets', (select jsonb_build_object(
        'lt10k', count(*) filter (where size < 10240),
        'lt100k', count(*) filter (where size >= 10240 and size < 102400),
        'lt1m', count(*) filter (where size >= 102400 and size < 1048576),
        'ge1m', count(*) filter (where size >= 1048576))
      from mx_chats where not deleted)
  );
end $$;

revoke all on function public.admin_mx_cloud_stats(text) from public;
grant execute on function public.admin_mx_cloud_stats(text) to anon, authenticated;
