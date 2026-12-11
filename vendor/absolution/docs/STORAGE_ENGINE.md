# Storage engine: files, caches, uploads, cloud buckets, backups (draft)

**Status: plan only, nothing built yet.**
Storage is engine 11 of 16 (`docs/ENGINES.md`). Today it is 1 file (`engine/storage/StorageEngine.kt`, 108 lines). It scans space by category and has a safe "clear cache" that keeps the voice and line caches, which save Groq quota.

**Owner decisions (3 Dec):**
- **Storage Pool: yes.** Supabase + Backblaze B2 + Google Drive app folder + Telegram, routed by purpose.
- **Telegram: Mode B.** The app's bot sits behind a free Cloudflare Worker proxy. Users need no Telegram account, and the bot token never goes in the APK.
- **Two copies of important files: yes.**
- **New skill: "compress without quality loss"** (see the Compression skill section below).
- **Backup-rules fix ships in v-2:2.**
- **Weekly cloud backup: ON by default, with high compression.**
- **Per-person upload limit: 500 MB** for now, to be lowered to 200 MB later. It's set in the Owner Console, so changing it doesn't need an app update.

**How it splits with Core:**
- **Core Store** (`docs/CORE_ENGINE.md` §3) saves *settings and small data* (keys and values, plus the encrypted secrets store).
- **Storage** owns everything that is a *file*: photos, videos, downloads, AI models, caches, uploads, cloud buckets and backups.

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Files on the phone** | 14 files write to app folders on their own: `vault_media`, `offline_llm`, `magin_ai_core`, `kokoro_voice_pack`, `groq_voice`, `meme_feed`, `lounge_voice`, `share_cards`, `ar_snaps`, backup files… | No owner, no size limits, no auto-cleanup. Temporary files (share cards, AR snaps, backups in cache) pile up until the user clears the cache by hand. |
| **Big downloads** | Offline AI model 250–480 MB, browser AI 250–480 MB, offline voices about 110 MB. Each has its own download code | Three separate downloaders. Nothing shows "AI models: 600 MB" with a delete button per model. |
| **Android's automatic backup** | `allowBackup="true"`, but the rules files are still the **unedited samples**, so Android backs up *everything* | ⚠ **Backup silently fails for most users.** Android's cloud backup has a **25 MB limit**, and the downloaded models and voice packs sit in the backed-up folder. When it's too big, **nothing is backed up at all.** On phones where it does fit, **API keys saved in plain settings files are copied to Google Drive.** |
| **Uploads** | **No upload code anywhere.** No Supabase Storage and no Firebase Storage calls | Memory photos never leave the phone (Memory engine finding). A **profile photo picked from the gallery is saved as a `content://` link that only works on that phone**. Other people, and your next phone, can't see it (Google profile photos work). |
| **Cloud buckets** | None. `chat-media` is mentioned only in the meme plan | — |
| **Backups (export)** | `VaultBackupCodec`: a JSON export of memories (and an HTML "capsule"). Photos are only tiny thumbnails | Not encrypted and not a full backup: no settings, no chats, no full-size media. |

## Free storage options besides Supabase (researched 3 Dec, owner to choose)
| Service | Free amount | Card needed? | When the limit is hit | Fit |
|---|---|---|---|---|
| **Google Drive app folder** (each user's own Drive) | Uses **the user's own 15 GB** Google storage, so it grows with every user and costs the app nothing | No | That user's Drive is full | ⭐ **Best for personal stuff:** memory photos/videos and backups. Hidden folder only this app can see. Scope `drive.appdata` is *non-sensitive* (light Google review). Needs Google sign-in, can't share files with others, and is deleted if the user removes the app from Drive. |
| **Backblaze B2** | **10 GB** storage, all API calls free, downloads free up to 3× stored (~30 GB/month) | Not for the free 10 GB | Set daily caps to stop at the limit | ⭐ **Best for shared stuff:** avatars, chat media, shared spaces. S3-compatible. Upload links are signed by a Supabase Edge Function, so the keys never go in the app. |
| **Cloudflare R2** | **10 GB** storage, **unlimited free downloads**, 1M writes + 10M reads/month | **Yes**, a card is required even for free | Bills the card (no hard cap) | Great limits, but needs a card and can't be capped. |
| **ImageKit** | 3 GB storage, 20 GB downloads/month, free resizing | No | Stops serving until next month | Good for images only. |
| **Appwrite Cloud** | 2 GB storage, 5 GB downloads, 50 MB per file | No | Project freezes; pauses after 7 idle days | Same as Supabase but smaller, so no gain. |
| **Cloudinary** | 25 credits (1 credit = 1 GB stored *or* 1 GB downloaded) | No | **Account suspended** | Risky. |
| Firebase Storage | — | **Yes** (Blaze since Feb 2026) | — | ✗ |
| **Telegram** (owner suggestion, 3 Dec) | **Unlimited total**, 2 GB per file (4 GB Premium). Bots on the public Bot API: 50 MB upload, **20 MB download**, so files are split into 19 MB pieces | No | Rate limits (~20 messages/min per group or channel, ~30/s per bot) give 429 errors | ⚠ **Works, with conditions.** (1) **Never put the bot token in the app:** anyone who unpacks the APK could download or delete *everyone's* files. The token stays in a free Cloudflare Worker proxy (or the user links their *own* Telegram). (2) Encrypt every piece on the phone first (Telegram bot files are not end-to-end encrypted). (3) Telegram can change limits or block a bot, so it's a *backup/overflow* tier, not the only copy. |
| GitHub / Imgur as storage | — | — | — | ✗ Against their rules for app storage. |

**Telegram tier design (if chosen):**
- **Mode A, "Connect your Telegram"** (most private):
  - Files go to the user's **own Saved Messages** through TDLib (Telegram's official client library), with 2 GB per file and unlimited space.
  - No shared token and no shared rate limit.
  - Cost: users need a Telegram account (one-time login code) and the app gets bigger.
- **Mode B, app bot via proxy:**
  - The app sends encrypted 19 MB pieces to a Cloudflare Worker on the free Workers plan (100k requests a day, no card). The Worker checks the user's Supabase sign-in and forwards the pieces to a private channel through the bot.
  - Downloads stream back the same way. A small table in Supabase records which pieces make up each file.
  - Spread across several channels to stay under the rate limits.
- **Use it for:** big videos (over the 50 MB Supabase/B2 limit) and full backups. Photos and thumbnails stay on Drive, B2 or Supabase for fast loading.

**Proposed free combo (about 11 GB + each user's Drive):**
- **Personal media and backups** go to each user's **Google Drive app folder**.
- **Shared media** (avatars, chat, shared spaces) goes to **Backblaze B2** (10 GB).
- **Supabase** keeps the database and small files, and is the fallback for guests without Google.

## Storage Pool: many free providers acting as one (owner idea, 3 Dec)
One **router** inside the Storage engine decides where each file goes. A **manifest** (a small table in Supabase) remembers where every file and copy lives. Engines just call `Storage.put(file, purpose)` and `Storage.get(id)` and never know which provider was used.

**Providers in the pool (all free, no card):**
| Provider | Free space | Who can read | Role |
|---|---|---|---|
| Supabase Storage | 1 GB | Rules per user | **Brain + fast small files:** the manifest, thumbnails, avatars, and fallback for guests |
| Backblaze B2 *(replaces R2: R2 needs a card and can't be capped)* | 10 GB | Signed links | **Shared media:** chat photos, voice notes, shared spaces |
| Google Drive app folder | User's own 15 GB *(shared with their Gmail/Photos)* | **Only that user** | **Personal vault:** their memory photos/videos and backups. Never used for shared files, because nobody else can open them. |
| Telegram (Mode A or B) | Unlimited, 2 GB per file | Through proxy / own account | **Heavy overflow:** big videos and full backups, split into 19 MB encrypted pieces |
| The phone itself | — | — | Cache plus the original until the upload is confirmed |

**Routing by purpose, not at random:**
- **Random routing is a trap.** A shared chat photo could land in someone's private Drive, where the other person can't open it, or a gallery thumbnail could land on slow Telegram.
- **Rules:**
  - thumbnails and avatars go to Supabase;
  - shared media goes to B2;
  - personal media goes to Drive (or B2 for guests);
  - anything over 50 MB, and full backups, go to Telegram;
  - if a target is full, unhealthy or rate-limited, the file goes to the **next allowed provider for that purpose**.

**Manifest row (Supabase, protected by user rules):**
`file_id · owner · purpose · size · sha256 · encrypted · copies: [{provider, location, pieces, status, checked_at}]`

**Safety rules (beyond Google's answer):**
- **Important files are kept in 2 places** (memory photos on Drive **and** B2; backups on Telegram **and** Drive). With only one copy, a provider ban or pause means lost files. Failover only helps new uploads, not files already stored.
- **Encrypted on the phone** before going to Telegram, B2 or Drive. Providers only see scrambled data.
- **No secret keys in the app:**
  - B2 and Telegram are reached through signed links from a free Cloudflare Worker or Supabase Edge Function.
  - Drive uses the user's own Google sign-in.
- **Health and quota tracking:** each provider's used space and recent errors are tracked. A provider at 90% stops taking new files. The Owner Console shows the whole pool.
- **Repair job (weekly, Core Jobs):**
  - checks that copies still exist (sha256);
  - re-copies anything missing from the surviving copy;
  - moves files off a provider that is full or shutting down.
- **Restore:** read the manifest, try the fastest healthy copy first, and fall back to the next copy automatically.
- **Pluggable:** a new free provider is added by writing one small adapter (`put/get/delete/health/quota`). Nothing else changes.

## The design
```
Storage  (engine, managed by Absolution)
├─ Files       one map of app folders · every engine asks Storage for its folder
├─ Caches      size limit per cache · oldest removed first · cleared on low space
├─ Downloads   one downloader for AI models / voice packs / GIF packs · resume · Wi-Fi only option
├─ Uploads     one queue · progress · retry · pause on mobile data · resumes after restart
├─ Pool        router + manifest over Supabase · Backblaze B2 · Google Drive · Telegram · 2 copies of important files
├─ Cloud       provider adapters (put/get/delete/health/quota)
├─ Backup      full encrypted backup file + optional weekly cloud backup + Android backup fixed
├─ Compress    lossless skill (WebP-lossless, JPEG optimise, FLAC, zstd, dedupe) + visually-lossless Smart mode
├─ Space       space screen by category · one-tap Optimise · warnings
└─ Budget      tracks the free 1 GB cloud quota (owner view) · warns at 80 %
```

### Compression skill: smaller files, no quality loss (owner ask, 3 Dec)
A Storage skill that every upload, backup and Optimise run goes through. **Two levels.** The app never uses old-style "shrink to 300 KB" compression that visibly damages photos.

**Level 1: truly lossless** (every pixel and sample identical; used by default for everything)
| File | How | Typical saving |
|---|---|---|
| Screenshots, PNG, stickers | Re-encode as **lossless WebP** (built into Android) | ~25–35% |
| JPEG photos | **Lossless JPEG optimisation** (rebuild the Huffman tables and make progressive, like `jpegtran -optimize`; same pixels) + remove hidden metadata (location, thumbnails, camera data) | ~5–15% |
| Recorded audio (WAV) | **FLAC** (lossless) | ~40–50% |
| Text, JSON, chat history, backups | **Zstandard (zstd)**, level 19 with long range for the weekly backup ("high compression"), fast level 3 for live sync | 70–90% on text |
| Duplicates | Same fingerprint (sha256) means **stored once** | 100% of each duplicate |
| Already-compressed files (MP4, HEIC, MP3, ZIP) | **Left untouched**, because recompressing makes them bigger or worse | — |

**Level 2: visually lossless** (*"looks identical"*; used only where Level 1 isn't enough, such as big camera photos and videos, and can be turned off)
- **Photos:**
  - The app tries **HEIF** or **WebP** at decreasing quality and measures each attempt against the original with a perceptual score (SSIM/butteraugli-style).
  - It **keeps the smallest version that scores as indistinguishable**, and stops before any visible change.
  - Full resolution is always kept, with no downscaling.
  - Typical saving is 40–70%.
- **Videos:**
  - Re-encoded to **HEVC (H.265)** with Media3 Transformer, at a quality-targeted setting (not a fixed low bitrate). Same resolution and frame rate.
  - This is done only when the result is at least 25% smaller. Otherwise the original is kept.
- **Original on the phone:** the original stays on the phone until the compressed copy is uploaded and verified.

**Safety rules:**
- **The result is always kept only if it's smaller.**
- **Level 1 is verified:** both files are decoded and pixels or samples compared before the original is replaced.
- **It runs as a background Core Job** when the phone is charging or has over 30% battery, so it never makes the app stutter.
- **Settings → Storage → Quality:** "Original (lossless only)" · "Smart (looks identical)", the default · "Data saver".
- **Owner decisions kept:** location is removed by default, and Data Saver limits apply only when Data Saver is on.

### 1. Files: one map of the app's folders
- **One folder per engine,** requested from Storage: `memory/media`, `chat/media`, `voice/cache`, `models/llm`, `models/voices`, `temp`…
- **Each folder has a type**, which sets how it's treated:
  - **Keep** (your photos);
  - **Cache** (can be deleted and re-made);
  - **Temp** (deleted after 24 hours);
  - **Download** (big, can be re-downloaded).
- **Big downloads go to the "no backup" folder** Android provides. This fixes the automatic-backup failure.
- Files are moved into the new folders once on first launch, so nothing is lost.

### 2. Caches
- **Size limit per cache**, oldest removed first. Examples:
  - images and GIFs 150 MB;
  - videos 300 MB;
  - meme feed 30 MB;
  - Groq voice lines 80 MB.
  - The voice and line caches are still "keep if possible", because they save Groq quota.
- **Low space:** when the phone is low on space or Android asks for memory back, temp files and image caches are trimmed automatically (`onTrim` already exists).
- **Temp files** (share cards, AR snaps, export files) are deleted after 24 hours.

### 3. Downloads: one downloader
- **Replaces the 3 downloaders** (offline LLM, browser AI, offline voices). One shared downloader for everything:
  - resumes broken downloads;
  - checks the file is complete;
  - shows progress in a notification;
  - has a "Wi-Fi only" option, on by default for files over 50 MB.
- Checks free space first ("needs 480 MB, you have 300 MB").
- **Models screen:** each model shows its size, with **Delete** and **Re-download** buttons.

### 4. Uploads: one queue
- Used by Memory (photos and videos), Profile (avatar), Chat (photos, voice notes, memes from non-stable servers) and Backup.
- **Before upload:**
  - Photos go through the **Compression skill** (lossless, or visually lossless in Smart mode) with location removed (owner decision).
  - A small thumbnail is made.
  - Videos are kept under the 50 MB per-file limit, or stay on the phone with a "too big to sync" badge.
- **Reliable:**
  - Progress shown on the item.
  - Automatic retry with back-off.
  - **Large files pause on mobile data** when Data Saver is on.
  - **Resumes after the app closes or the phone restarts** (runs as a Core Job).
- **No duplicates:** each file is identified by its fingerprint (hash). The same photo uploaded twice is stored once.

### 5. Cloud: Supabase Storage buckets
| Bucket | Who can read | Used for |
|---|---|---|
| `memory-media` | Only the owner (and people in a shared space) | Memory photos and videos (fixes "lost on reinstall") |
| `avatars` | Everyone (small, public) | Profile photos, so other people and your next phone see them |
| `chat-media` | Only the people in that chat; files are **encrypted on the phone before upload** (matches the chat privacy fix) | Chat photos, voice notes, memes from non-stable servers |
| `backups` | Only the owner; encrypted | The optional weekly cloud backup |
- **Access rules:** each user's files live in their own folder, protected by database rules. Private files open with short-lived links.
- **Downloads are cached on the phone,** so each file is downloaded once (protects the free 5 GB egress).

### 6. Backup
- **Full backup file** (one file, **encrypted with a password you choose**):
  - memories with full-size media;
  - spaces, goals and reminders;
  - settings;
  - MAGIN-X memory;
  - chat history (optional).
  - Restore on any phone. It grows from today's `VaultBackupCodec`.
- **Weekly cloud backup (ON by default, owner decision):** the same encrypted file, **zstd high compression**, goes to the pool (Telegram + Drive, 2 copies). Only the last 2 are kept, to save space.
- **Android's own backup, fixed:**
  - It includes settings and the database only.
  - It excludes models, caches and media, which are synced separately.
  - It **never** includes API keys or the encrypted secrets store.
  - After reinstalling, your settings come back on their own.

### 7. Space screen and Optimise
- **Space by category:**
  - Photos & videos · AI models · Voice packs · Caches · Chats · Database · Web & 3D data.
  - Each category has a short explanation and an action.
- **One-tap Optimise:**
  - clears temp files and over-limit caches;
  - removes duplicate files (same fingerprint);
  - offers to delete unused AI models;
  - offers to free space from **photos already safely uploaded** (they stay viewable and re-download when opened).
  - Shows "freed 420 MB".
- **Warnings:** when the phone has under 500 MB free, a gentle card says "Free up space". It never deletes your files without asking.

### 8. Budget: staying inside the free 1 GB
- **Owner Console:** a cloud usage card for storage, database size and egress against the free-plan limits, with a warning at 80%.
- **Per-user soft limit:** if one user goes over a fair share (**500 MB per person** now, 200 MB later; owner decision), new uploads pause with a friendly message.
  - The limit can be changed in the Owner Console.
  - If the app grows, it's raised on the paid plan.

## Files
| Part | Today | Becomes |
|---|---|---|
| Space scan, clear cache | `engine/storage/StorageEngine.kt` | `storage/space/*` (kept and extended) |
| Folders | 14 files each making their own folder | `storage/files/StorageFolders.kt` (one map + move-once) |
| Downloads | `ai/magin/OfflineLlmCore.kt`, `ai/magin/TransformersJsCore.kt`, `voice/KokoroVoiceCore.kt` (download parts) | `storage/downloads/*` (the engines keep their model logic) |
| Uploads | — (none) | `storage/uploads/*` (queue as Core Jobs, hashing, compression through Media Safety) |
| Cloud | — | `storage/cloud/*` (Supabase Storage on Core Net) + bucket rules in Supabase |
| Backup | `util/VaultBackupCodec.kt`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | `storage/backup/*` + real backup rules |
| Avatars | `auth/AuthManager.kt`, `data/RecallRepository.kt` (saves a `content://` link) | Uploaded to `avatars`; the public link is saved |

## Order
1. **Fix Android backup rules + move big downloads to the no-backup folder.** Small and safe, and it stops keys from going to Google Drive. Can ship in v-2:2.
2. **Folders map + cache limits + temp cleanup.**
3. **Uploads queue + Storage Pool** (router, manifest, adapters: Supabase → B2 → Drive → Telegram). Memory media and avatars come first, chat media with the chat privacy fix. Then the repair job.
4. **One downloader + Models screen.**
5. **Full encrypted backup + weekly cloud backup.**
6. **Space screen, Optimise, budget card.**

## Checks
- **Unit tests:**
  - Cache trimming (oldest first, limits respected, KEEP folders kept).
  - Temp expiry; duplicate detection by hash.
  - Upload retry and back-off; resume after restart.
  - Backup encrypt/decrypt round-trip; the backup rules file excludes keys and models.
- **Live tests:**
  - Save a memory with a photo, reinstall the app, sign in, and the photo is back.
  - Change your profile photo, and a second phone sees it.
  - Kill the app mid-upload, and the upload finishes after reopening.
  - Optimise frees space without touching your photos.
