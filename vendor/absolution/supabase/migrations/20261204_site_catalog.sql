-- Absolution website (absolution-app.vercel.app): public catalog of app downloads + the trailer.
--
-- Rows are written only by the `site-publish` edge function (service role) after it has verified a
-- GitHub Actions OIDC token from jevibeapexer/Manux, so nobody can point the site at a fake APK.
-- The site reads everything through site_catalog() with the publishable key.
-- Files live in the public `absolution-media` bucket under apk/ and site/ (uploaded through signed
-- upload URLs the edge function issues; anon still has no insert rights there).

create table if not exists public.site_items (
  slug       text primary key check (slug ~ '^[a-z0-9-]{1,40}$'),
  kind       text not null check (kind in ('app', 'media')),
  data       jsonb not null default '{}'::jsonb,
  sort       int not null default 100,
  updated_at timestamptz not null default now()
);
alter table public.site_items enable row level security;
revoke all on public.site_items from anon, authenticated;

create or replace function public.site_catalog()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
  select jsonb_build_object(
    'ok', true,
    'generated_at', now(),
    'items', coalesce((
      select jsonb_agg(jsonb_build_object('slug', slug, 'kind', kind, 'data', data, 'updated_at', updated_at)
                       order by sort, slug)
      from site_items), '[]'::jsonb));
$$;
revoke all on function public.site_catalog() from public;
grant execute on function public.site_catalog() to anon, authenticated;

-- Owner override: point an app at an external link (e.g. a mirror) or clear it again.
create or replace function public.admin_site_link(p_key text, p_slug text, p_url text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare err text := admin_private.check_key(p_key);
begin
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  if p_url is not null and p_url <> '' and p_url !~ '^https://' then return jsonb_build_object('ok', false, 'error', 'Link must start with https://'); end if;
  update site_items
     set data = case when coalesce(p_url, '') = '' then data - 'external_url' else data || jsonb_build_object('external_url', p_url) end,
         updated_at = now()
   where slug = p_slug;
  if not found then return jsonb_build_object('ok', false, 'error', 'Unknown app'); end if;
  return jsonb_build_object('ok', true);
end $$;
revoke all on function public.admin_site_link(text, text, text) from public;
grant execute on function public.admin_site_link(text, text, text) to anon, authenticated;
