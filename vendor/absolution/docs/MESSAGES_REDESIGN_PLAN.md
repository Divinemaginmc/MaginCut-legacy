# Messages and MAGIN-X DM: "2027" redesign (v-2:2)

**Status: BUILT in v-2:6** (see "What shipped" at the end). Still open: swipe on rows (pin / mute / archive needs ChatEngine support), the pull-down search, the shared MAGIN-X threads in the DM (≡✦ in the DM header), the shared-element open animation, the ＋ sheet's photo/camera/files/memories, and a preview image before building (the owner said "2.6 continue").

**Owner feedback (3 Dec, two screenshots of the MAGIN-X DM and the inbox):**
- "The app looks 2027 but this looks 1845."
- Default wallpaper: white.

## Why it looks old
- **Two styles at once:** Messages still uses its own pre-Deluxe "Sky" palette (`private object Sky` in `ui/screens/MessagesScreen.kt`) on top of the Deluxe pink wallpaper.
- **Bubbles:** pale lavender boxes with thick outlines and heavy borders. They look like 2015 messengers.
- **Header:** crowded with 5 controls in a row. The Referee, vibe and trophy pills form a second cluttered row, and the subtitle gets cut off ("supreme AI core · b…").
- **Inbox:** a big "YOUR CHAT ID" card, a basic segmented control and a flat row for each chat.
- **Composer:** emoji, a game pad, a plain field and a grey send button, unlike the rest of the app.

## Design direction
- Same family as the Deluxe theme and the new MAGIN-X chat (`docs/MAGINX_CHAT_PLAN.md`): liquid glass, one accent colour, lots of air.
- Clean type (theme fonts) and soft depth instead of outlines.

### Wallpaper
- **Messages default:** clean white with a very faint grid or ink texture and two soft accent glows in the corners.
- **Old installs:** existing installs switch once to the new default unless the owner or user picked a wallpaper.
- **Contrast:** text colours adapt automatically, using the `WallpaperContrast` code that already exists.

### Inbox (Direct Messages · Absolutions)
- **Header:** a big "Messages" title. The chat ID shrinks to a small copyable chip (`abs_e2e9b7b1 ⧉`) next to your avatar, with the rank badge (🥷 SHINOBI) on it.
- **Segmented control:** a liquid-glass pill whose highlight slides with a spring. Unread counts appear as small dots.
- **Chat rows:**
  - No card borders, just rows on glass with thin separators.
  - **Avatars:** animated gradient **story rings** for unread or online (the ring style from the owner's references). They're still when nothing is new.
  - **Each row** shows the name, the last message, the time and a typing indicator ("typing…" with bouncing dots).
  - **MAGIN-X:** stays pinned on top, with its orb avatar and the "AI" badge folded into the ring.
  - **Swipe:** left to pin or mute, right to archive.
- **Search:** a search bar pulls down from the top.

### Chat thread (every chat, including the MAGIN-X DM)
- **Header:** one slim glass bar with back, avatar with ring, the name, and a status line ("online", "typing…", "thinking…").
  - The camera, mic, sound and online dot move into a single **⋯** menu, with only the most-used one kept as an icon.
  - **Referee, vibe meter and trophy** become one thin collapsible strip under the header. It hides itself while you scroll.
- **Bubbles:**
  - **Mine:** a smooth gradient in the theme accent, 20 dp corners with a small tail corner, and no border.
  - **Theirs:** frosted white glass with a soft shadow, and no thick outline.
  - **Grouping:** consecutive messages are grouped, so there's only one avatar and one time per group.
  - **Time and ticks:** small and inside the bubble.
  - **Gestures:** swipe a bubble to reply; long-press for reactions (an emoji bar) and actions.
- **MAGIN-X messages:**
  - In the MAGIN-X DM, answers are Google-style: full width, no bubble, the orb on the left and a streaming fade-in.
  - Tool chips (🔎 Search · 🧠 Memory · 👁 Vision · 🎞 GIF) sit under the answer, with Copy · Regenerate · Save.
  - In group chats MAGIN-X gets a slim glass card with its orb.
- **Date separators:** small floating glass chips ("Today").
- **Mobs:** Skeleton, Creeper and the others stay as they are, walking on top. Only the UI underneath changes.
- **Composer**, the same style as the new MAGIN-X composer:
  - One rounded glass box: "Message…" ("Ask MAGIN-X anything" in the MAGIN-X DM).
  - **＋:** a sheet with memes and GIFs (the new KLIPY/GIPHY picker), photo, camera, games 🎮, files and memories.
  - **Emoji** inside the box. **Mic**, which turns into a **send** button (accent circle) when there's text.

### MAGIN-X in two places becomes one experience
- **Same threads:** the MAGIN-X DM in Messages and the full-screen MAGIN-X panel share the same threads (`MaginThreads`).
- **≡✦ button:** the DM header gets it to open the threads drawer, so you can start a new MAGIN-X chat or reopen an old one from Messages.

### Motion
- **New messages:** they spring up from the composer.
- **Opening a chat:** the row grows into the thread with a shared-element transition. It uses the transitions from the Transition engine and stays editable in Transition Studio.
- **Smoothness:** 60–120 Hz, and lists don't re-render on every new message.

### Director
- Every new piece gets an `absEditable` id, so the owner can restyle it live:
  - `msg.inbox.header`, `msg.row`, `msg.segment`
  - `chat.header`, `chat.strip`
  - `chat.bubble.mine`, `chat.bubble.theirs`, `chat.magin`
  - `chat.composer`

## Files
| Piece | File |
| --- | --- |
| Inbox, thread, bubbles and composer | `ui/screens/MessagesScreen.kt`: the `Sky` palette is replaced by Deluxe theme tokens. Bubble, header and composer move out into `ui/chat/ChatBubbles2.kt`, `ChatHeader2.kt`, `ChatComposer2.kt` to shrink the 3,000-line file |
| Referee, vibe and trophy strip | `ui/chat/MaginFx.kt` (`AI Referee` pill) becomes one strip |
| Wallpaper default | `data/SettingsRepository.kt`, `model/MemoryModels.kt` |
| Shared MAGIN-X threads | `ai/magin/MaginThreads.kt` (from `MAGINX_CHAT_PLAN.md`) |

## Checks
- **Unit tests:** message grouping (same sender within 3 minutes), the date-separator rules and the wallpaper migration.
- **Old messages:** memes, GIFs, voice notes, Siege messages and game cards still render in the new bubbles.
- **Preview:** render a preview image of the inbox and the thread for the owner before building.

## What shipped (v-2:6)
- **Kit:** `ui/chat/Chat2027.kt` (⚑ LANDMARK): `Msg27` tokens, `StoryAvatar` (animated ring = unread, green ring + dot = online, hairline = nothing new), `Modifier.messagesWallpaper(white)` (white paper, faint dot grid, two soft glows), `GlassChip`, `ChatGrouping` (same sender within 3 min; one time per group).
- **Wallpaper:** white by default (`ChatFxPrefs.whiteWallpaper`), chat ⋯ → Wallpaper switches back to the app wallpaper.
- **Inbox:** big plain "Messages" title, the chat ID is a small copyable chip next to your avatar + badge, white sliding segment pill, rows without card borders (thin separators, story rings, delete = long-press), softer MAGIN-X pinned row.
- **Thread:** slim glass header (back, ring avatar, name, status, sound, ⋯ with AR battle / voices / 12 Brains / wallpaper, connection dot); referee/vibe/aura strip is one thin row that folds (˄) and hides while you read history; bubbles: mine = accent gradient, theirs = white with a soft shadow, 20 dp corners with a tail on the last of a group, time only on the last; MAGIN-X answers in its DM are full width with no bubble; glass date chips.
- **Composer:** ＋ (Memes & GIFs, Games) · rounded glass box (memes button, field, ✨ AI replies) · mic (speech to text) that turns into Send.
- **Director ids:** `msg.inbox.header`, `msg.row`, `messages.tabs`, `chat.header`, `chat.strip`, `chat.composer` (+ the existing bubble, meme, arcade, input and send ids).
- **Tests:** `Messages2027Test`.
