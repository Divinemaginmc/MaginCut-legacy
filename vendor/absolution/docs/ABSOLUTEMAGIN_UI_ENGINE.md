# AbsoluteMagin: one engine controls the entire UI

**Status: plan only, nothing built yet.**

**Owner's goal:**
> "The engine controls the entire UI, so making the UI is easy: just edit the engine. 1 place instead of 10000909."

## The problem today
Every screen styles itself:
- **1,023 hard-coded colours** spread across **70 files**.
- **198 hard-coded corner sizes** and **522 hard-coded font sizes**.
- Screens with their own private palettes: `Sky` in Messages and `AbsSky` in Absolutions. That's why Messages looks "1845" while Home looks 2027.

Changing the look of a button, a card or a chat bubble today means hunting through dozens of files.

## The fix: four levels, each edited in exactly one place

| Level | What it is | Edit once → changes |
|---|---|---|
| **1. Tokens** | Every colour, font, size, corner, spacing, glass, shadow, glow and motion curve | The whole app |
| **2. Kit** | About 30 components: Screen, TopBar, Card, Button, Chip, Tabs, ListRow, Avatar and ring, Badge, Bubble, Composer, Sheet, Dialog, Menu, Toast, SearchBar, Toggle, Slider, EmptyState, Loader… | That component everywhere it's used |
| **3. Blocks** | Feature pieces made only from Kit parts: ChatList, ChatThread, MemoryGrid, MiniMusic, YouTubePlayer, MemePicker, MaginThread… | That feature everywhere |
| **4. Layouts** | Each screen is a short list of Blocks with their settings (order, size, visibility, spacing) | That one screen |

**Rules (enforced by an automatic check in the cloud build):**
- Screens and features may **not** use raw colours, sizes, fonts or shapes, only Tokens and the Kit.
- A raw `Color(0x…)`, `RoundedCornerShape(12.dp)` or `fontSize = 14.sp` outside AbsoluteMagin fails the build.
- Data, network and logic come from the other engines (Chat, MAGIN-X, Media…). AbsoluteMagin only *draws*.

## Editing without code: the Director becomes the UI editor
- **Tokens:** "Theme" in the Director edits colours, fonts, corners and glass for the whole app, live.
- **Kit:** pick "Button" or "Bubble" in the Director and restyle it, and every instance changes. Every Kit part is editable automatically, so the whole app becomes editable instead of 56 spots.
- **Layouts:** drag Blocks up or down, hide them, resize them or change spacing on any screen.
- **Publish:** it all saves into the existing **studio pack** on Supabase. PUBLISH updates every phone with no new APK, and Revert goes back.

## What still needs code (honest limits)
- **New Blocks:** a brand-new *kind* of feature still needs code once, for example a new game. After that it's placed and styled by the engine like everything else.
- **Special views keep their own insides:** heavy views like the YouTube WebView, the 3D mob stage and cutscenes are positioned, sized and framed by AbsoluteMagin, but draw their own content.
- **The Director's limits:** Layouts are lists and stacks, not free-form design. The Director moves, hides, resizes and restyles; inventing a brand-new screen from nothing is still a code job, but a small one, because it's just a Layout of existing Blocks.

## Inside AbsoluteMagin
```
AbsoluteMagin  (UI engine, managed by Absolution)
├─ Tokens      ← Theme engine grows into this (one file + the studio pack)
├─ Kit         ← ~30 components, every one Director-editable
├─ Blocks      ← feature UI built from the Kit
├─ Layouts     ← each screen as a list of Blocks
├─ Navigator   ← every screen in one stack, one Back, deep links
├─ Layers      ← what sits on top of what (WebView-safe)
├─ Motion      ← Animation + Transition + Text effects, one clock
├─ Feedback    ← toasts, banners, haptics, sounds in one queue
└─ Director    ← the editor for all of the above
```

## Moving the app over (screen by screen, nothing breaks)
1. **Tokens + Kit.** Map today's palettes (Deluxe, Sky, AbsSky, NeonInk) onto one token set, then build the 30 Kit parts.
2. **Messages + MAGIN-X** first. This *is* the 2027 redesign, built on the Kit.
3. **Home shell, Memories and Add.**
4. **YouTube, Settings, Account, Spaces, Reminders, Arcade, Owner Console.**
5. **Lock it:** turn on the build check so no raw colours or sizes can come back.

**Progress tracking:** the Engines panel shows "UI on the engine: X of 88 files" and "raw colours left: 1,023 → 0".
