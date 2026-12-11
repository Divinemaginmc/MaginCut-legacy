# Absolution · Owner Dashboard

Static, dependency-free owner dashboard (users, online now, last seen, sign-ups per day,
AI/NVIDIA usage, crashes, broadcast announcements). Deployed on Vercel as `absolution-owner`.

* Data lives in Supabase (`app_users`, `app_events`, `app_crashes`, `app_announcements`), all with
  Row Level Security and **no read policies** — the publishable key can't read anything.
* Every read/write goes through `admin_*` SECURITY DEFINER RPCs that check the owner passphrase
  (bcrypt hash in the private `admin_private` schema; 10 wrong tries → 15-minute lockout).
* The same passphrase unlocks the hidden in-app Owner Console (Settings → tap the version line 7×).
* Change the passphrase from the dashboard's **Security** tab.

Deploy layout: `public/index.html` + `vercel.json` (project settings: install `echo skip-install`,
build `echo static-site`, output `public`). Live at https://absolution-owner.vercel.app

## Combined owner console (website)

The full console for **both apps** now lives on the website:
**https://absolution-app.vercel.app/admin** (also `/owner`). Source: `site/public/admin.html`.

- Sign in with the owner passphrase; the server returns a 12-hour `ost_` session token.
  Only that token is kept in the browser (never the passphrase).
- Views: Overview, Live now, Users (Absolution users, MAGIN X installs, MAGIN X accounts; CSV export),
  Reports & safety (both apps, Lounge time-outs/bans, removed voice notes, chat handles), Crashes,
  Broadcast (to either or both apps), Remote switches (feature flags, limits, per-phone API budgets,
  any `app_config` key, change history), Releases & website (download links, in-app update notice,
  film URL), Studio pack, Storage & health, Security (change passphrase, sign out everywhere).
- `site/vercel.json` serves `/admin` with `noindex`, `no-store`, `X-Frame-Options: DENY` and a CSP
  that only allows requests to the Supabase project.
- Server side: `supabase/migrations/20261204_admin_hub.sql` (`admin_hub_status`) and
  `20261204_admin_mx_overview_fix.sql` (fixes error 42702 in `admin_mx_overview`).
