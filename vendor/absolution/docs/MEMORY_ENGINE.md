# Memory engine: the Recall vault (draft)

**Status: plan only, nothing built yet.**

**Owner decision (3 Dec): sync goes to Supabase.** The owner asked me to decide based on free-plan limits. The comparison (sources checked 3 Dec 2026):

| | Supabase free | Firebase free (Spark) |
|---|---|---|
| API requests | **Unlimited** | Firestore: **50,000 reads/day, 20,000 writes/day** (live listeners re-read lists, so a few hundred active users can hit this) |
| Photo/video storage | **1 GB included, no card needed** | **Cloud Storage needs the paid Blaze plan with a billing card** (required since 3 Feb 2026). On free, bucket calls fail with 402/403 |
| Database | 500 MB (text memories are tiny, so this holds a lot) | 1 GiB |
| Data out | 5 GB/month (+5 GB cached) | 10 GiB/month |
| Catch | Free projects **pause after 7 days with no activity** | Daily quotas reset at midnight Pacific time. The app uses a *named* Firestore database, and the free quota only covers one database per project |

**Why Supabase:**
- Media upload (the #1 Memory fix) is impossible on Firebase's free plan.
- Supabase already runs chat backup, MAGIN-X memory, design packs and telemetry.
- Unlimited requests means no daily lock-out.

**How we stay inside the free limits:**
- Photos go through the Storage **Compression skill** (no visible quality loss: lossless, or visually lossless in Smart mode), and the Storage Pool spreads media across Supabase, B2, Drive and Telegram. Grids load small thumbnails.
- Media is cached on the phone, so it's downloaded once, not on every view (saves egress).
- A daily scheduled ping (Supabase cron) stops the project from pausing.
- The Owner Console shows storage, database size and egress against the free limits, and warns at 80%.
- **Upgrade path:** Supabase Pro ($25/month: 100 GB storage, 250 GB egress, never pauses) if the app outgrows the free plan.
- Firestore stays read-only during migration, so existing memories are copied over once and then the Firestore code is removed.
Memory is engine 9 of 16 (`docs/ENGINES.md`). It covers 12 files and about 8,300 lines today, plus a large part of the 2,833-line `RecallViewModel`. It is the app's original heart: saving notes, photos, links, writings, ideas and starred YouTube videos, organised into categories, moods, boards and spaces.

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Where memories live** | **Four different places:**<br>• signed in: Firestore `memories` (`RecallRepository`);<br>• guest: one big JSON text inside a DataStore setting (`LocalVaultStore`);<br>• the Gun mesh vault (encrypted);<br>• Supabase `memory_vault` (MAGIN-X memory). | Each has different rules and different offline behaviour. Moving from guest to signed-in needs a one-off copy step (`syncLocalVaultToCloudIfAny`). |
| **Guest storage** | Every memory and space is stored as **one JSON string** in a preference | Every save, edit or delete rewrites *everything*. It gets slower as the vault grows, and a crash mid-write can corrupt it. |
| **Photos and videos** | Saved as a **file path on this phone** (`file://…/vault_media` or a picker URI). Only that path goes to the cloud. **No media is uploaded anywhere.** | On a new phone, after a reinstall or on another device, **memory photos and videos are missing**; only the text comes back. |
| **Search** | Plain "contains" text match on title, content and tags | No typo tolerance, no searching inside photos, nothing like "that thing about Minecraft from last week", no ranking. |
| **Structure** | Categories (Photos, Writings, Recalls, Ideas, Starred YT, Personal), statuses, element moods (Fire, Water, Shadow…), tags, subtasks, spaces ("shared lists") with members | Works, but the logic is spread across `RecallViewModel`, the screens and the repository. |
| **Reminders** | `reminderAtMillis` and snoozes live on memories | They overlap with the Planner engine; that ownership has to be clear. |

## The design
```
Memory  (engine, managed by Absolution)
├─ Vault        ONE local database (Room/SQLite) · instant · offline-first
├─ Sync         one sync to the cloud · works for guests and signed-in · conflict-safe
├─ Media        photos/videos uploaded with the memory (Storage engine) · follow you to any phone
├─ Organise     categories · moods · tags · boards/spaces · pins · archive · trash (30 days)
├─ Search       instant full-text · typo-tolerant · filters · "ask MAGIN-X" smart search
├─ Capture      quick capture · share-in · voice note → text · photo/video · link previews
├─ Spaces       shared boards with people · roles · live updates
├─ AI assist    auto-title · auto-tags · auto-category/mood · summaries · "related memories"
├─ Backup       export/import everything (one file) · encrypted
└─ Privacy      Shadow Vault (locked memories) · per-space sharing · delete = really gone
```

### 1. Vault: one local database
- **One proper database on the phone** (Room, on Core Store) replaces the big JSON text and the scattered copies.
  - Saving, editing and deleting change only that one memory: instant, even with thousands of memories.
  - It's crash-safe, with no corrupted vault.
- **Offline-first:** everything works with no internet, and changes sync when you're back online.
- **Same for guests and signed-in users:** guest mode is the same database without sync. Signing in turns sync on, with no one-off copy step.
- **Migration:** the first launch after the update moves everything from the guest JSON and the Firestore cache into the database once, keeping a backup copy until it's confirmed.

### 2. Sync: one cloud, done right
- **One sync engine** sends changes both ways in the background (Core Jobs, so it finishes even if the app closes).
- **Where it syncs: Supabase** (decided, see the top of this file). Tables with row-level security so each user reads only their own memories and the spaces shared with them, plus a private `memory-media` storage bucket.
- **Conflict-safe:** if two phones edit the same memory, the latest change per field wins and nothing is silently lost. The older version is kept in history.
- **Sync status:** "Synced ✓ / Syncing… / Will sync when online" on the Memories screen.

### 3. Media that follows you
- **Photos and videos are uploaded** with their memory through the Storage engine's upload queue (progress, retry, pause on mobile data).
  - They're compressed first, with location removed (Media engine decisions).
  - They go to a private bucket that only you, and the members of a shared space, can read.
- **Local copy first:** the phone keeps a local copy for instant viewing. On a new phone, media downloads on demand and is cached.
- **Fix for old memories:** existing memories whose photo exists only on this phone get uploaded once in the background, so they survive a reinstall from then on.

### 4. Organise
- **Kept:** categories (Photos, Writings, Recalls, Ideas, Starred YT, Personal), element moods (All · Fire · Water · Shadow…), tags, subtasks, status (Saved, Archived, Snoozed) and spaces.
- **New:**
  - **Pins:** pinned memories always show first.
  - **Boards:** spaces become boards with cover images, Pinterest-style, matching the current Memories look.
  - **Trash:** deleted memories wait 30 days and can be restored, then are gone for good.
  - **Bulk select:** move, tag, archive or delete many at once.
  - **Sort:** newest, oldest, recently edited, reminders first.

### 5. Search: find anything instantly
- **Full-text search** built into the database: instant, ranked by relevance, and forgiving of typos ("minecrft" finds Minecraft).
- **Searches everything:** titles, content, tags, AI notes, link titles, and text inside photos (read on the phone by ML Kit, so nothing leaves the device).
- **Filter chips:** category, mood, board, has photo, has reminder, date range.
- **Smart search with MAGIN-X:** "that Minecraft thing from last week", "my dev mode note", "photos from my birthday".
  - MAGIN-X turns the question into filters and search terms and returns the matches.
  - It's the same tool MAGIN-X uses in chat ("find my dev mode note").

### 6. Capture
- **Kept:** quick capture bar, Add screen, photos and videos, YouTube star, and share-in from other apps.
- **New:**
  - **Voice note to text:** hold the mic, speak, and it's saved as a writing with the audio attached.
  - **Link previews:** paste a link to get its title, image and site name automatically.
  - **Camera straight to memory**, using the Media engine's camera.

### 7. Spaces: shared boards
- **Members with roles:** owner, editor, viewer.
- **Live updates:** see changes from others instantly.
- **Invite** by chat ID or link. Activity shows "Jevi added 3 photos".
- Shared media follows the space's permissions.

### 8. AI assist (through MAGIN-X skills, never its own AI code)
- **On save:** auto-title, auto-tags, auto-category and mood (`aiOrganized` and `aiNote` today). Every suggestion can be undone, as now.
- **Summaries:** for long writings and boards.
- **"Related memories"** at the bottom of each memory.
- **Proactive briefing:** "3 reminders today, and you saved this a year ago" (kept and upgraded).
- **MAGIN-X facts:** MAGIN-X's long-term facts about you (on by default) are stored *separately* from your memories. Both are searchable, but you control each on its own.

### 9. Backup
- **One encrypted export file** of every memory, board and media (based on the existing `VaultBackupCodec`). Restore on any phone.
- **Auto-backup:** an optional weekly backup to your cloud storage.

### 10. Privacy
- **Shadow Vault:** locked memories (the existing `isShadowVault`) are hidden behind fingerprint or PIN and encrypted on the phone and in the cloud.
- **Sharing:** only spaces you share are visible to others. Nothing else is, ever.
- **Delete means delete:** emptying the trash removes the memory and its media from the phone *and* the cloud.

## Who owns what (Memory vs Planner)
- **Memory owns the memory itself**, including its optional reminder time.
- **Planner owns *when things happen*:** the alarms, notifications, timeline, goals and timers. It reads reminder times from Memory and schedules them.
- One memory, one reminder, no duplicates.

## Files
| Part | Today | Becomes |
|---|---|---|
| Vault and models | `model/MemoryModels.kt` (706 lines, mixed with settings enums), `data/LocalVaultStore.kt` | `memory/vault/*` (Room database, DAOs, Memory models only; settings enums move to the Settings engine) |
| Sync | `data/RecallRepository.kt` (Firestore), `RecallViewModel.syncLocalVaultToCloudIfAny` | `memory/sync/*` (Firestore or Supabase adapter) |
| Media | `util/MediaPersistence.kt` | `memory/media/*` on the Storage upload queue |
| Search | the filter in `RecallViewModel.filteredMemories` | `memory/search/*` (full-text search + MAGIN-X smart search) |
| Screens | `AddMemoryScreen` (1,659 lines), `MemoriesScreen` (1,933), `SpacesScreen`, `MemoryCard`, `MemoryDetailSheet`, `QuickCaptureBar`, `VaultSheets` | Blocks built with the AbsoluteMagin Kit (MemoryGrid, MemoryCard, BoardHeader, CaptureBar, MemoryDetail) |
| Backup | `util/VaultBackupCodec.kt`, `social/Vault.kt` | `memory/backup/*` |
| ViewModel | `RecallViewModel` (memory parts) | `MemoryEngine` state; the screens only display it |

## Order
1. **Vault database + migration.** This ends the slow, fragile JSON storage.
2. **Media upload**, so memory photos survive reinstalls. This is the most painful current bug for users.
3. **Search:** full-text search, then MAGIN-X smart search.
4. **Sync rewrite onto Supabase** (one-time copy from Firestore, then Firestore removed), plus trash and conflict history.
5. **Screens** rebuilt on the AbsoluteMagin Kit, plus pins, boards, bulk select and voice notes.

## Checks
- **Unit tests:**
  - Migration (guest JSON and Firestore cache into the database, nothing lost).
  - Conflict merging per field; trash expiry.
  - Search ranking and typo tolerance; reminder ownership (no duplicate alarms).
  - Backup round-trip.
- **Live test:** save a memory with a photo, reinstall the app, sign in, and the **photo is still there**.
