# maginx-apps

Vercel project `maginx-apps` (root directory `apps-site`). Two serverless functions:

## `api/a/[slug].js`: Vibe Studio live apps
Live links for apps built in MAGIN X **Vibe Studio** (`https://maginx-apps.vercel.app/api/a/<slug>`).

- The phone publishes with the Supabase RPC `mx_app_publish` (rate-limited, edit token hashed); this site reads `mx_app_get`.
- Separate Vercel project and domain on purpose: user-built pages never share an origin with absolution-app.vercel.app.

## `api/linux.js`: the MAGIN X cloud Linux
`POST https://maginx-apps.vercel.app/api/linux` with `{action: "start" | "stop" | "status", install}`. The owner kill switch is `{action: "stop_all", key}`. `GET` is a health check (`sdk`, `oidc`, `bridge`).

- `start` asks Supabase `mx_linux_begin` (the owner switch in the Owner Console → Linux, per-person minutes, the monthly total). It reuses a running session or makes a fresh **Vercel Sandbox** (2 vCPU, `persistent: false`, ports 8765 bridge + 3000/5173/8080 for app previews). It copies in `linux/mx-bridge.js`, starts it with a random secret and records the session with `mx_linux_started`.
- Credentials come from Vercel OIDC automatically (no token in the code). On the Hobby plan the free Sandbox quota is paused at the limit, never billed.
- `linux/mx-bridge.js` **must be byte-identical** to `maginx/src/main/assets/linux/mx-bridge.js` (`tools/kt/check.sh` fails otherwise). `vercel.json` bundles it into the function with `includeFiles`.
- Offline test: `node tools/linux_cloud_api_test.js` (a fake Sandbox running the real bridge).

## Deploy
Git deployment of this branch. The project settings need **install command `npm install`** (for `@vercel/sandbox`), build `echo static`, output `public`, Node ≥ 22.19. `node_modules/` is git-ignored.
