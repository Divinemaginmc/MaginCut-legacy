# Chat engine: messaging, Absolutions servers, mesh (draft)

**Status: plan only, nothing built yet.**
Chat is engine 7 of 16 (`docs/ENGINES.md`). It covers 23 files and about 11,000 lines today. The look is in `MESSAGES_REDESIGN_PLAN.md`; this file covers the engine underneath.

## How chat works today
- **Live delivery:** MQTT over secure websockets through **free public brokers** (`broker.emqx.io`, `test.mosquitto.org`) on topics like `app_chat_v1/dm/<idA>_<idB>`.
- **Sync and backup:** the Gun.js mesh in a hidden WebView. DMs there are end-to-end encrypted, and so are the vault and the MAGIN-X DM.
- **On the phone:** a SQLite store for conversations, contacts and history.
- **Absolutions servers:** retained MQTT topics under `app_chat_v1/abs/`.

## ⚠ Privacy problem found (most important item)
The **MQTT copy of every message is plain JSON on public brokers.** The code builds the message and publishes it as plain text; only the Gun mesh copy is encrypted. Public brokers let anyone subscribe to every topic at once (`app_chat_v1/#`). So:
- Anyone who knows the topic prefix can **read every DM and room live**: text, names, replies and reactions.
- The **user directory** (`app_chat_v1/users/…`) and presence are readable by anyone.
- **Private Absolutions servers aren't private.** Their "unguessable" IDs show up to anyone subscribed to everything.
- Anyone can also **post as anyone**, because nothing checks the sender.

**Fix (first thing the Chat engine does):**
1. **End-to-end encryption on the MQTT copy too:**
   - **DMs:** encrypted with the same keys the mesh already uses (ECDH between the two users' SEA keys, then AES-GCM).
   - **Rooms and servers:** a room key shared with members.
   - **What the broker sees:** only scrambled bytes and the topic.
2. **Signed messages:** every message is signed with the sender's key and checked on arrival. Fakes are dropped.
3. **Hidden topics:** topic names become hashes, so they don't reveal who talks to whom.
4. **Private directory:** user cards and presence carry only public-safe fields (name, avatar, badge).
5. **Later option:** move live delivery to **Supabase Realtime** (your project), which has real access rules, and keep MQTT as a backup. This removes the reliance on free public brokers, which can go down or rate-limit at any time.

## The design
```
Chat  (engine, managed by Absolution)
├─ Transport   Supabase Realtime (main, later) · MQTT (backup) · Gun mesh (sync)
│              all through Core Net · offline queue · auto-reconnect
├─ Crypto      E2E keys · signing · room keys · key backup with the account
├─ Store       messages, conversations, contacts (SQLite via Core Store)
├─ Sync        one merged timeline from all transports, no duplicates, correct order
├─ Presence    online · typing · last seen (privacy settings)
├─ Delivery    sent → delivered → read ticks · retries · "will send when online"
├─ Media       memes/GIFs/photos/voice via Media + Storage (upload queue)
├─ Absolutions servers · rooms · roles · events/RSVP · invites · discover
├─ Moderation  block · report · mute · slow mode · server mod tools
├─ Commands    cheat codes (/nuke, /dragon…), slash menu, markdown
├─ MAGIN-X     the MAGIN-X DM, @ai, Referee hooks (calls MAGIN-X skills only)
└─ Notify      notifications that open the exact chat (Navigator deep links)
```

### 1. Transport: reliable, through Core
- **One combined connection:**
  - MQTT reconnects automatically with backoff and switches broker if one fails.
  - Supabase Realtime becomes the main route once it's added.
  - The Gun mesh keeps doing sync and backup.
- **Offline queue:** messages sent offline wait in Core's offline queue and go out on reconnect. The bubble shows a clock icon, then ticks.
- **Battery:** fewer always-on subscriptions. Typing indicators only while a chat is open (as today), and presence is batched.

### 2. Sync: one clean timeline
- **No duplicates:** the same message can arrive from MQTT, the mesh and the inbox topic. It's matched by message id, so it shows once.
- **Correct order:** messages are sorted by the sender's timestamp, adjusted for clock differences between phones.
- **Edits, deletes and reactions** apply in the right order even if they arrive early.
- **History** loads in pages of 50 for fast opens; older messages load as you scroll up.

### 3. Delivery and presence
- **Ticks:** sent ✓, delivered ✓✓, read ✓✓ in the accent colour. Read receipts can be turned off in privacy settings.
- **Presence:** online, typing and last seen, each with a privacy choice (everyone, contacts or nobody).

### 4. Media in chat
- **Memes and GIFs:** picked through the Media engine (KLIPY first, then GIPHY). You send exactly what you saw.
- **Photos and voice notes:** uploaded through the Storage upload queue, with progress, retry and pause on mobile data.
- **Encrypted media:** in DMs, files are encrypted before upload and only the two people can open them.

### 5. Absolutions (Discord-style servers)
- **Kept:** servers, rooms, members, events and RSVPs, invites and Discover.
- **Upgraded:**
  - **Roles** (owner, mod, member) with permissions, checked through signatures.
  - **Private servers** that are actually private (room keys).
  - **Server settings** editable by mods.
  - **Pinned messages, announcements channel** and slow mode.

### 6. Moderation and safety
- **Block** (they can't message you or see your presence), **mute** and **report**. Reports go to the Owner Console.
- **Spam limits** on how fast messages can be sent.
- **Link and media checks** using the existing `MediaSanitizer`.

### 7. Commands
- **Cheat codes stay:** `/nuke`, `/dragon`, `/godmode` and the rest.
- **Slash menu:** typing `/` opens a searchable command list with descriptions.
- **Markdown:** proper rendering for bold, code and lists.

### 8. MAGIN-X inside chat
- **MAGIN-X DM:** runs on the MAGIN-X engine (threads, Mentor mood, memory).
- **Skills only:** @ai, Referee, Vibe, Roast and Cheer call MAGIN-X skills through its front door. No separate AI code lives in Chat.
- **Per-chat switch:** "MAGIN-X can read this chat", on or off.

### 9. Notifications
- **Grouped per chat,** with inline reply and "mark as read".
- **Opens the exact chat** (Navigator deep link).
- **Quiet hours,** plus mute per chat.

## Files
| Part | Today | Becomes |
|---|---|---|
| Engine and protocol | `chat/ChatEngine.kt` (1,345 lines), `ChatModels.kt`, `AccountHash.kt` | `chat/ChatEngine.kt` (slim), `chat/protocol/*` |
| Transport | `MqttSession.kt`, `MqttCodec.kt`, `OkHttpWebSocketTransport.kt`, `mesh/*` | `chat/transport/*` on Core Net |
| Crypto | (only in the Gun mesh) | `chat/crypto/ChatCrypto.kt` (new) |
| Store and sync | `ChatStore.kt` | `chat/store/*` on Core Store, `chat/sync/Timeline.kt` |
| Absolutions | `chat/abs/*`, `ui/abs/*` | `chat/abs/*` (logic) + Blocks built with the AbsoluteMagin Kit |
| Commands and markdown | `ui/chat/CheatCodes.kt`, `CheatSheet.kt`, `ChatMarkdown.kt` | `chat/commands/*` |
| UI | `MessagesScreen.kt` (3,206 lines), `DiscoverUsersScreen.kt`, `ChatNeonKit`, `ChatImpact`, `MediaSanitizer` | Blocks built with the AbsoluteMagin Kit (`MESSAGES_REDESIGN_PLAN.md`) |

## Order
1. **Encryption and signing on the MQTT copy.** This is a privacy fix, so it ships first, in the same release as the meme fix.
2. **Move transport onto Core Net,** add the offline queue and the one clean timeline.
3. **The Messages redesign** on the AbsoluteMagin Kit.
4. **Absolutions roles, private servers and moderation.**
5. **(Optional) Supabase Realtime** as the main route.

## Checks
- **Unit tests:**
  - Encrypt and decrypt round-trip; a fake signature is rejected.
  - Duplicate removal across transports; ordering with clock differences.
  - Offline queue replay; topic hashing.
- **Live test:** two phones exchange messages, and a third client subscribed to `app_chat_v1/#` sees **only scrambled bytes**.
