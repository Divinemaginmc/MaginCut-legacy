# Director: hide completely and bring back with a small icon (v-2:2)

**Status: plan only, nothing built yet.** It ships with the meme/GIF overhaul (`docs/MEME_GIF_PLAN.md`) when the owner says Go.

## What the owner asked for
- One tap hides the whole Director: no top bar, no bottom dock, no outlines, no selection box.
- The app is then completely normal: tabs, the dock, the top-left corner button, chats, scrolling and the Back button all work.
- A small icon stays on screen, and tapping it brings the Director back.

## Design

### Hiding
- A new **hide button (◐ eye-off)** sits in the Director top bar, next to LIVE ▾.
- The LIVE ▾ menu item "Use the app" becomes **"Hide Director"**, which does the same thing.
- When hidden:
  - The Director draws nothing except the icon.
  - It takes no touches and no Back presses.
  - Editing stays on, so edits already made keep showing live.
- This replaces the current "use the app" mode:
  - The full-width BACK TO EDITING bar and the EDIT pill from the earlier draft are removed.
  - Hidden mode is the only way to use the app while the Director is open.

### The icon
- **Look:** 40 dp round glass button with the Director wand glyph and a thin pink ring in the theme colour.
- **Live dot:** a small red dot pulses on the icon when there are unpublished edits.
- **Movement:**
  - Drag it anywhere; on release it snaps to the nearest left or right edge.
  - It stays clear of the status bar, navigation bar, keyboard and the app's own bottom dock.
- **Saved position:** it reopens where you last left it.
- **Fading:** after 3 s untouched it fades to 45 % so it never gets in the way. It becomes fully visible again when touched.
- **Tap:** the Director comes back on the screen you're on now, ready to tap an element.
- **Long-press:** opens a small menu:
  - Screens (Plus · Memory · Watch · Messages): jump straight there and open the Director.
  - Publish…
  - Exit Director

### Kept from the earlier draft
- **▦ Screens tool** in the bottom toolbar: jump to any tab without hiding.
- **Subtitle:** shows the current screen ("Memory · tap anything").

### Safety rules (from `docs/LANDMARKS.md`)
- The icon is a sibling overlay, never a parent of the YouTube WebView.
- No clip, blur or alpha on the WebView subtree. The fade is applied to the icon only.
- No new helper names that clash inside `engine/studio`. Check for duplicates before pushing.

## Where it goes
| Piece | File |
| --- | --- |
| `hidden` state, `hide()`, `show()`, icon position (saved in prefs) | `engine/studio/StudioEngine.kt` (replaces `passThrough`) |
| Edge snapping and safe-area maths (pure Kotlin, unit-tested) | `engine/studio/StudioModel.kt` · `DirectorFab.snap()` |
| Hide button, hidden rendering, `DirectorFab()` icon and long-press menu | `engine/studio/TimelineEditor.kt` |
| Screen jump into the app shell (already drafted) | `ui/screens/RecallHomeScreen.kt` (`StudioEngine.jump`) |
| Landmark entry | `docs/LANDMARKS.md` |

## Checks before release
- **Unit tests:**
  - Snapping goes to the nearest edge.
  - The icon never lands under the system bars or the dock area.
  - The saved position round-trips correctly.
- **Existing tests:** all 54 still pass.
- **Cloud build:** green. The release note says how to hide and bring back the Director.
