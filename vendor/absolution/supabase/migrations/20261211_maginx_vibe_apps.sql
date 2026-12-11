-- MAGIN X v-1:18 Vibe Studio: one-tap live links for apps built by chatting.
-- Served by the separate Vercel project maginx-apps (apps-site/): https://maginx-apps.vercel.app/api/a/<slug>
-- Applied as migrations maginx_vibe_apps + maginx_vibe_apps_url (final state below).

create table if not exists public.mx_apps (
  slug text primary key,
  install text not null,
  token_hash text not null,
  name text not null default '',
  html text not null,
  views integer not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists mx_apps_install on public.mx_apps(install);
alter table public.mx_apps enable row level security;

create table if not exists public.mx_app_log (
  id bigint generated always as identity primary key,
  install text not null,
  at timestamptz not null default now()
);
create index if not exists mx_app_log_at on public.mx_app_log(at);
create index if not exists mx_app_log_install on public.mx_app_log(install, at);
alter table public.mx_app_log enable row level security;

-- Publish or update one app page. New apps get a slug + an edit token (only its sha256 is stored).
-- Limits: 800 KB per app, 30 publishes / hour per install, 600 / hour overall, 100 live apps per install.
create or replace function public.mx_app_publish(p_install text, p_slug text, p_token text, p_name text, p_html text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare
  base constant text := 'https://maginx-apps.vercel.app/api/a/';
  s text; t text; n int; nm text;
begin
  if p_install is null or length(p_install) < 8 or length(p_install) > 100 then
    return jsonb_build_object('ok', false, 'error', 'This app install is not recognised.');
  end if;
  if p_html is null or length(p_html) < 20 then
    return jsonb_build_object('ok', false, 'error', 'The app is empty.');
  end if;
  if length(p_html) > 800000 then
    return jsonb_build_object('ok', false, 'error', 'The app is too big to publish (800 KB max). Push it to GitHub instead.');
  end if;
  delete from mx_app_log where at < now() - interval '1 day';
  select count(*) into n from mx_app_log where install = p_install and at > now() - interval '1 hour';
  if n >= 30 then
    return jsonb_build_object('ok', false, 'error', 'Too many publishes this hour. Try again later.');
  end if;
  select count(*) into n from mx_app_log where at > now() - interval '1 hour';
  if n >= 600 then
    return jsonb_build_object('ok', false, 'error', 'Publishing is busy right now. Try again in a few minutes.');
  end if;
  insert into mx_app_log(install) values (p_install);
  nm := left(coalesce(nullif(trim(p_name), ''), 'App'), 80);

  if p_slug is not null and p_token is not null and length(p_token) between 16 and 100 then
    update mx_apps set html = p_html, name = nm, updated_at = now()
      where slug = p_slug and token_hash = encode(digest(p_token, 'sha256'), 'hex')
      returning slug into s;
    if s is not null then
      return jsonb_build_object('ok', true, 'slug', s, 'token', p_token, 'url', base || s, 'updated', true);
    end if;
  end if;

  select count(*) into n from mx_apps where install = p_install;
  if n >= 100 then
    return jsonb_build_object('ok', false, 'error', 'You already have 100 live apps.');
  end if;
  t := encode(gen_random_bytes(18), 'hex');
  loop
    s := trim(both '-' from lower(regexp_replace(left(nm, 24), '[^a-zA-Z0-9]+', '-', 'g')));
    if s = '' then s := 'app'; end if;
    s := s || '-' || substr(encode(gen_random_bytes(4), 'hex'), 1, 6);
    exit when not exists (select 1 from mx_apps where slug = s);
  end loop;
  insert into mx_apps(slug, install, token_hash, name, html) values (s, p_install, encode(digest(t, 'sha256'), 'hex'), nm, p_html);
  return jsonb_build_object('ok', true, 'slug', s, 'token', t, 'url', base || s, 'updated', false);
end $$;

-- The live page (read by the maginx-apps site).
create or replace function public.mx_app_get(p_slug text)
returns jsonb language plpgsql security definer set search_path = public as $$
declare r record;
begin
  update mx_apps set views = views + 1 where slug = p_slug returning name, html, updated_at into r;
  if not found then return jsonb_build_object('ok', false); end if;
  return jsonb_build_object('ok', true, 'name', r.name, 'html', r.html, 'updated', r.updated_at);
end $$;

create or replace function public.mx_app_delete(p_slug text, p_token text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
begin
  delete from mx_apps where slug = p_slug and token_hash = encode(digest(coalesce(p_token, ''), 'sha256'), 'hex');
  return jsonb_build_object('ok', found);
end $$;

revoke all on function public.mx_app_publish(text, text, text, text, text) from public;
revoke all on function public.mx_app_get(text) from public;
revoke all on function public.mx_app_delete(text, text) from public;
grant execute on function public.mx_app_publish(text, text, text, text, text) to anon, authenticated;
grant execute on function public.mx_app_get(text) to anon, authenticated;
grant execute on function public.mx_app_delete(text, text) to anon, authenticated;
