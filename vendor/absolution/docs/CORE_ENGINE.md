# Core engine: Absolution's kernel (draft)

**Status: plan only, nothing built yet.**
Core is engine 1 of 16 (`docs/ENGINES.md`). Every other engine runs on it, and nothing may bypass it.

## What I found in the code
| What | Today | Problem |
|---|---|---|
| Internet | **13 separate OkHttp clients in 11 files**, plus **7 files** using the old `HttpURLConnection` | Every feature has its own timeouts, retries and fallbacks. That's why one source (Reddit) failing broke memes with no backup. |
| Background work | **53 separate coroutine scopes** and **27 raw threads or handlers** | Nobody sees or controls the total. Work keeps running on screens you've left, which costs battery and heat. |
| Saving settings and data | **38 files** read and write `SharedPreferences` directly, plus 3 DataStore users and 14 files writing to app folders | No quotas and no single owner, so Storage can't clean up safely. |
| Jobs after the app closes | **No WorkManager** | Uploads, syncs and reminder sync die when Android kills the app. |
| Cloud | Supabase (7 files) and Firestore (5 files), each called its own way | Keys, retries and offline handling are repeated everywhere. |
| Crashes | Telemetry and native-exit reports exist | No record of *what happened before* the crash. |

## The design
```
Core  (kernel, owned by Absolution)
├─ Net        the ONLY door to the internet
├─ Scheduler  the ONLY way to run background work
├─ Store      the ONLY way to save or read data
├─ Jobs       work that must finish even if the app closes
├─ Clock      one frame clock for every animation
├─ Guard      permissions · kill switches · who may use what
├─ Device     network · battery · heat · orientation · PiP · notifications · haptics
├─ Bus        dispatch(action) → the engine that owns it; state flows back to the UI
└─ Black box  the last 300 actions/events, attached to every crash report
```

### 1. Net: one door to the internet
- **One shared HTTP client** for the whole app instead of 13. It shares connections, which makes it faster and uses less memory and battery.
- **Rules per destination,** declared by the engine that uses it:
  - timeout and retries, with exponential backoff and jitter;
  - which backup source to try next;
  - cache time.
  - For example: `klipy` has a 4 s timeout, 1 retry, GIPHY as backup and a 30-minute cache.
- **Budgets:** Groq, NVIDIA, KLIPY and GIPHY limits are counted in one place. Engines ask before they spend ("may I make 1 KLIPY call?"), and the Owner Console shows what's left.
- **Allowed servers:** only listed servers can be called. Anything else is blocked and reported, which stops dead sources from creeping back in.
- **Offline queue:** sends, uploads and syncs made offline wait and go out automatically when the internet returns. The UI shows "will send when online".
- **Health:** each destination tracks success rate and speed. Failing ones are benched for a while (a circuit breaker), the same way MAGIN-X's brain board works.
- **Supabase and Firestore** get one client each, wrapped by Net, with shared keys and retries.

### 2. Scheduler: one place for background work
- **4 lanes with priorities:**
  - **Frame:** animation and anything that must finish before the next frame.
  - **User:** what you just tapped (send, search, open).
  - **Background:** sync, prefetch, AI banter.
  - **Idle:** cleanup, titles, summaries. Runs only when the phone is quiet.
- **Owned work:** every job belongs to an engine and a screen. Leave the screen and its work is cancelled. Pause an engine and all its work pauses.
- **Device-aware:** on low battery, heat, or Battery Saver, the background and idle lanes slow down or stop.
- **Live numbers in the Engines panel:** jobs running per engine and the slowest jobs.
- **Replaces:** the 53 separate scopes and 27 raw threads.

### 3. Store: one way to save
- **Typed keys per engine,** like `Store.chat.lastTab` or `Store.memory.items`, so the 38 files stop reading settings directly.
- **Fast reads:** small settings stay in memory and are written in the background, which is quicker than today.
- **Quotas per engine:** for example memes cache ≤ 150 MB and voice cache ≤ 80 MB. Storage can see exactly who owns what and clean up safely.
- **Encrypted area** for secrets: the owner passphrase, sign-in tokens, user-pasted API keys.
- **Migrations:** when an engine's data format changes, Store moves old data over once, so nothing is lost.
- **Backups:** one export or import of everything, using the existing vault backup format.

### 4. Jobs: work that finishes even if the app closes
- Built on Android **WorkManager**.
- **Covers:** uploads (chat media, voice), cloud syncs (memory vault, MAGIN-X facts, threads), refreshing Engine Packs and design packs, and update checks.
- **Retries:** jobs retry with backoff, respect "Wi-Fi only" settings, and survive reboots.

### 5. Clock: one heartbeat for animation
- One frame clock that every animation subscribes to, replacing the app's 80 endless animations that each run their own loop.
- **Pauses** when the screen is off or the animation isn't visible (the AbsoluteMagin lifecycle tells it).
- **Quality steps:** the Animation engine's quality tiers read from the Clock (frame time) and step down automatically on a weak or hot phone.

### 6. Guard: permissions and safety
- **One permission flow:** camera, mic, notifications and photos. It explains first, asks once, and remembers the answer.
- **Kill switches:** any feature or engine can be turned off remotely from the Owner Console, for example "turn off KLIPY", "turn off AR battle" or "turn off auto-voice".
- **Access rules:** engines declare what they need (internet destinations, storage quota, permissions). Anything not declared is refused. That makes it obvious when code tries to go around the engines.
- **Owner level:** the owner passphrase unlocks the Director and Owner Console (the same as today, but kept in the encrypted Store).

### 7. Device
- One live view of network type, battery, Battery Saver, heat, refresh rate, orientation, picture-in-picture and notifications.
- **Replaces** today's `NetworkMonitor`, `OrientationLock`, `PipController` and `NotificationHelper`.
- **Haptics:** one shared vibration helper with strength levels, which respects the system setting.

### 8. Bus: how everything talks
- **Screens send actions** with `Absolution.dispatch(SendMessage(...))`.
- **The Bus delivers** each action to the engine that owns it.
- **Engines publish state** that screens just display.
- **Logged:** every action is recorded in the Black box. It's also what makes the Director's Screens tool and MAGIN-X's "open this screen" work.
- **Typed:** actions are Kotlin classes, not strings, so mistakes are caught when the code is built.

### 9. Black box
- A ring buffer of the last 300 actions, screen changes, network failures and engine state changes, with private text removed.
- **Crash reports:** it's attached to every crash, native-exit and ANR report, so each bug comes with the steps that led to it.
- **Owner Console:** a "Replay" view shows the timeline before any crash.

## Files
| Part | Today | Becomes |
|---|---|---|
| Absolution (boot, supervision, upgrades) | `engine/AbsoluteMagin.kt`, `EngineGraph.kt`, `MaginVersion.kt`, `Experimental.kt` | `engine/Absolution.kt` (renamed) + `core/*` |
| Net | 13 OkHttp clients and 7 `HttpURLConnection` files spread around | `core/net/Net.kt`, `Destinations.kt`, `Budgets.kt`, `OfflineQueue.kt` |
| Scheduler and Jobs | 53 scopes and 27 threads | `core/run/Scheduler.kt`, `Jobs.kt` (WorkManager) |
| Store | 38 files using SharedPreferences, 3 DataStore, 14 writing files | `core/store/Store.kt`, `SecureStore.kt`, `Migrations.kt` |
| Clock | the endless animations | `core/clock/FrameClock.kt` (shared with AbsoluteMagin Motion) |
| Guard and Device | `AppCheckInit`, `NetworkMonitor`, `OrientationLock`, `PipController`, `NotificationHelper` | `core/guard/*`, `core/device/*` |
| Bus and Black box | (new) | `core/bus/Bus.kt`, `core/bus/BlackBox.kt` |

## Order (so nothing breaks)
1. **Net + Store + Black box first.** The meme/GIF fix and the MAGIN-X brain board are built directly on Net.
2. **Scheduler + Jobs.** Engines move their background work over one at a time.
3. **Clock.** This happens together with AbsoluteMagin's motion work.
4. **Guard, Device and Bus.** The Bus grows as each engine moves in.
5. **Lock it down:** a build check fails if any file outside Core creates its own HTTP client, SharedPreferences, CoroutineScope or Thread.

## Checks
- **Unit tests:**
  - Retry and backoff timing, the circuit breaker, budget counting and the offline queue order.
  - Scheduler lane priorities and cancel-on-leave.
  - Store migrations and quotas.
  - Black box ring size and private-text removal.
- **Engines panel:** live numbers for requests per destination, jobs per engine, storage per engine, and Black box size.
