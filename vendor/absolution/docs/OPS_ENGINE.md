# Ops engine: monitoring, Owner Console, remote control, alerts, releases (draft)

**Status: plan only, nothing built yet.**
Ops is engine 2 of 16 (`docs/ENGINES.md`). Today it is 5 files and about 1,600 lines:
- `core/telemetry/*`: Telemetry, OwnerAccess, Announcements, SupabaseRpc;
- `ui/components/OwnerConsole.kt`;
- plus the Vercel web dashboard (`dashboard/public/index.html`, https://absolution-owner.vercel.app) and the Supabase tables in `supabase/migrations/20261129_absolution_monitoring.sql`.

**Owner decisions (3 Dec):**
- **The owner session-token fix ships in v-2:2.**
- **Remote switches (`app_config` + Control tab) ship in v-2:2.**
- **In-app updater: yes.** A "New version available" card with the changelog and a one-tap download from GitHub Releases (Android confirms the install), plus minimum-version and staged rollout. This answers the earlier open question.
- **Report a problem: a Settings entry only** (Settings → Help → Report a problem). **No shake gesture.** Reports go to the **Owner Console** inbox (and the web dashboard).

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **⚠ Owner passphrase on the phone** | After unlocking, `OwnerAccess` **saves the passphrase itself in plain text** (`absolution_owner` settings) and **sends it with every admin call** | Android backup currently copies *all* settings files (Storage finding), so **the passphrase can end up in Google Drive backups**. Anyone with that phone's files can read it. **Fix it first.** |
| **Monitoring** | Two pipelines: Firebase Analytics + Crashlytics, and our own Supabase (heartbeat every minute, events in batches, crash reports, 60-day event clean-up) | Good design and well guarded. But there's **no health view of the engines**: Groq budget, voice engines up or down, GIF providers, Storage Pool space, Supabase quota. |
| **Owner Console** | 4 tabs: **Live · Users · Crashes · Broadcast**, plus the web dashboard with the same data | No remote control. If a provider breaks (Edge voice, a GIF API), the only fix is a new app release. |
| **Alerts** | None | The owner only finds a crash spike or a full quota by opening the console. |
| **Feedback** | None | Users can't report a bug with a screenshot and logs. |
| **Releases** | APKs on GitHub Releases | Users don't know a new version exists. *(In-app updater: open question from before.)* |
| **Moderation** | None | Block and report (Identity) need a place where the owner sees reports. |
| **Crash table** | Kept forever until "Clear" | Grows in the 500 MB Supabase database. |

## The design
```
Ops  (engine, managed by Absolution)
├─ Monitor     telemetry (kept) + engine health + budgets + quotas → one live board
├─ Console     Owner Console (in app) + web dashboard (Vercel) — same tabs, same data
├─ Control     remote switches: turn features/providers off, flags, % rollouts, no update needed
├─ Alerts      push to the owner's phone: crash spike, provider down, quota 80 %, Groq low
├─ Feedback    "Report a problem": text + screenshot + recent logs → owner inbox
├─ Moderation  user reports & blocks → review, warn, mute, ban
├─ Releases    "new version" prompt with changelog · staged rollout · minimum version
└─ Owner auth  session tokens (never the passphrase on the phone) · account + passphrase (Identity)
```

### 1. Owner security fix (first)
- **`admin_login` returns a short-lived owner session token.**
  - It lasts 12 hours, is stored hashed on the server and is bound to this device.
  - The phone keeps **only the token**, in Core's encrypted store, **excluded from backup**.
  - The passphrase is never saved and never sent again after login.
- **"Lock console"** revokes the token on the server.
- **Owner devices list:** sessions can be ended from another device (Identity §7).
- **Later, with Identity:** owner = the owner's account **plus** the passphrase (two locks, already agreed).

### 2. Monitor: one live board
- **Kept:** the heartbeat, events, crash reports, online now, users, 14-day chart and top events.
- **New engine health tiles** (green / amber / red):
  - **AI brains:** Groq requests left today (100/day from 14 Dec), NVIDIA, the others; errors in the last hour.
  - **Voice:** Orpheus budget, Edge up or down, Kokoro installs.
  - **GIFs/memes:** KLIPY, GIPHY and Imgflip up or down, plus hit rate.
  - **Storage Pool:** Supabase 1 GB, B2 10 GB, Telegram usage; per-user top uploaders against the 500 MB limit.
  - **Supabase:** database size against 500 MB, egress against 5 GB, monthly users against 50k.
  - **Chat:** broker connection rate and messages per hour.
- **The app reports health itself:** each engine sends a tiny summary with the heartbeat (only counts and statuses, no personal content).

### 3. Control: remote switches (no update needed)
- **A Supabase `app_config` table**, read at start-up and updated live (Realtime):
  - **Kill switches:** turn off a broken provider (for example `voice.edge = off`, `gif.giphy = off`), a feature (Lounge, AR battle) or all Groq use.
  - **Feature flags:** turn Experimental features on for everyone, or for **a % of users** (staged rollout).
  - **Values:** per-user upload limit (500 MB → 200 MB later), Groq budget split, the morning briefing time default, the announcement banner.
- **Owner Console → Control tab:** switches with a confirmation step and a history (who changed what, when, with undo).
- **Safe defaults:** if the config can't load, the app uses the last saved copy, then the built-in defaults. It never breaks.

### 4. Alerts: tell the owner first
- **Push notifications to the owner's phone** through **Firebase Cloud Messaging** (free on the Spark plan), sent by a Supabase Edge Function. The same push service later carries chat notifications (Chat engine).
- **Alert rules:**
  - a crash spike (5+ of the same crash in an hour);
  - a provider down for 10+ minutes;
  - any quota over 80%;
  - Groq budget under 20%;
  - the Supabase project close to pausing;
  - a new user report.
- **Daily digest** at 7:30 with the morning briefing: users, new users, crashes, quotas.

### 5. Feedback: "Report a problem"
- **Settings → Help → Report a problem** (owner decision: a setting only, no shake).
- **Sends:**
  - the user's text;
  - an optional screenshot, with a pen to mark it and **auto-blurred chat text**;
  - app version, device, the last 200 log lines from the Black box (Core);
  - the current screen.
- **The Owner Console inbox** (plus the web dashboard) has statuses New / Seen / Fixed, and the reply appears as a notification for the user.

### 6. Moderation
- **Reports from chat, Lounge and profiles** (Identity) land in a **Reports** tab: the reported message (only what the reporter shared), who reported it, and history.
- **Actions:** dismiss · warn · mute 24 h · ban. Banned accounts can't post in public rooms or the Lounge.
- **Encrypted DMs stay private:** the owner only sees messages a user chooses to report.

### 7. Releases
- **"New version available"** card with the changelog (version format **"Absolution v-2:2"** plus the date) and a one-tap download from GitHub Releases. Android still asks the user to confirm the install.
- **Minimum version:** the owner can mark a version as required (for example after a security fix). Older apps show a friendly "Please update" screen.
- **Staged rollout:** announce the new version to 10% → 50% → 100% of users through Control.

### 8. Housekeeping
- **Crash retention:** 90 days, with the same crash grouped by fingerprint (so 1,000 identical crashes are one row with a count).
- **Event retention:** 60 days (kept); daily totals kept for 1 year in a tiny summary table.
- **Privacy:**
  - "Share usage stats & crash reports" stays in Settings.
  - **A first-launch notice** explains it in one line, with a link to the privacy policy (needed for Google Play's Data safety form).
  - Emails are shown only to the owner.

## Files
| Part | Today | Becomes |
|---|---|---|
| Telemetry | `core/telemetry/Telemetry.kt` | `ops/monitor/*` on Core Net/Jobs + engine health summaries |
| Owner auth | `core/telemetry/OwnerAccess.kt` (stores the passphrase) | `ops/owner/*` (session tokens, encrypted store) + `admin_login` returns a token |
| Console | `ui/components/OwnerConsole.kt` (4 tabs) | Console built from AbsoluteMagin Blocks: Live · Health · Users · Crashes · Reports · Feedback · Control · Broadcast · Releases |
| Web dashboard | `dashboard/public/index.html` (Vercel) | Same tabs, same RPCs |
| Remote config | — | `ops/control/*` + Supabase `app_config` table + Realtime |
| Alerts | — | Supabase Edge Function `ops-alerts` (cron) + FCM |
| Feedback / reports | — | `ops/feedback/*`, `ops/moderation/*` + tables |
| Announcements | `core/telemetry/Announcements.kt` | Kept, under Broadcast |

## Order
1. **Owner session tokens** (stop storing the passphrase). Small and important, so v-2:2.
2. **Remote switches (`app_config`) + Control tab.** Lets us turn off broken providers without a release, which is very useful during the v-2:x rollout.
3. **Engine health tiles + budgets/quotas.**
4. **Owner push alerts + daily digest.**
5. **Report a problem + Reports/moderation.**
6. **Release prompt, minimum version, staged rollout.**

## Checks
- **Unit tests:**
  - The token is used and the passphrase is never stored (prefs have no `k`).
  - Config fallback order (live → saved → built-in); % rollout bucketing is stable per user.
  - Alert thresholds; crash fingerprint grouping; screenshot blur covers chat text areas.
- **Live tests:**
  - Unlock the console → the phone's files contain no passphrase.
  - Flip `voice.edge = off` → phones stop using Edge within a minute.
  - Force a crash loop on a test phone → the owner gets a push.
  - Send a report with a screenshot → it appears in the console inbox.
