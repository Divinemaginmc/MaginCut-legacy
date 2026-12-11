# Absolution website

Public site at https://absolution-app.vercel.app (Vercel project `absolution-app`, static, output dir `public`).
- `public/index.html`: the app hub. Downloads for Absolution and MAGIN X, the ABSOLUTION trailer, install guide,
  releases with SHA-256. Also the GamePix publishing domain (keep `public/ads.txt`).
- `public/privacy.html`: privacy + account deletion page.
- `media/`: site art. CI uploads it to the public `absolution-media` bucket (`site/art/<hash>/`).

Where the links come from: every build runs `tools/site_publish.py` (step "Website - publish apps, trailer and art").
It authenticates with the job's GitHub OIDC token to the `site-publish` Supabase edge function, uploads the APKs
(40 MB parts when bigger than 45 MB; the page joins them in the browser), a web cut of the film (once, `TRAILER_V`)
and the art, then writes rows in `site_items`. The page reads them with `site_catalog()`.
An owner can point an app at an external mirror with `admin_site_link(passphrase, slug, url)`.

The owner dashboard is a separate project (`absolution-owner`).
