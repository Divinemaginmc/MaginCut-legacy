# World engine: the 3D stage, mobs, Player Twin, Siege, AR, aura (draft)

> **REMOVED in v-2:7 (5 Dec 2026).** Minecraft mode (3D mobs, Siege, AR battle, cutscenes, cheat codes, World Director) was taken out of Absolution completely. This plan is kept only as history; nothing in it is built or planned any more.

**Status: mostly a plan. Built so far: the cast rename (v-2:4, table below; old names still work as `/summon` aliases).** The rest is not built yet.
World is engine 14 of 16 (`docs/ENGINES.md`). Today it is 19 Kotlin files and about 5,500 lines:
- `siege/*` and the mob, HUD and AR parts of `ui/chat/*`;
- the 3D web stage: `assets/mobs3d/mobs.js` (3,979 lines), `assets/siege/siege.js` (1,409), `assets/shared/voxkit.js` (834), `assets/ar/ar.js`, and three.js r158 (651 KB).

The Siege rules are in `docs/SIEGE_PLAN.md`. Phases 1–3 are shipped (Builds #131, #135, #136); **phase 4 (Aura Overdrive FX + Quality Governor) and phase 5 (big dreams) are not built yet.**

**Owner rules (kept):**
- The Player Twin is **female**.
- **The whole army stays visible.** The Dragon and the Skeleton fight first and **die mid-battle**, and the squad stays as a background row.
- Real-time 3D in the app, never MP4s. Light and smooth, and the animations must be "crispy hot".

**Owner decisions (3 Dec):**
- **Rename every Minecraft-named character** to an original name that fits its personality (table below).
- **The Governor + real tier detection + 90/120 Hz + thermal ship in v-2:2.**
- **Twin customiser:** the owner left it to me (see §4).

### The new cast names
| Old (Minecraft) | **New name** | Why it fits | Look twist (so the model is clearly ours, still blocky) |
|---|---|---|---|
| Herobrine | **Vael, the Null King** | Cold, silent, god-complex, 6-word one-liners; "Null Form" and lightning | Tall, pale void-blue skin, cracked crown of floating cubes, white-hot eyes, lightning veins |
| Entity 303 | **Razz, the Glitch Reaper** | Fast, cocky trash-talker ("razz" = to tease); scythe dashes, glitch voice, shadow clones | Hooded, red-black glitch stripes, pixel-tear scythe, afterimage trail |
| Ender Dragon (fallen) | **Nyxara, the Void Wyrm** | Regal, female voice, falls first then returns in glory | Deep violet with nebula wing membranes, star-dust breath, ring of orbiting shards |
| Skeleton (fallen) | **Rattles, the Bone Archer** | Laughs a lot, quick Aussie banter, dies first and taunts as a ghost | Ivory bones with gold rivets, glowing teal bowstring, a tiny bandana |
| Warden | **Thrum, the Deep Listener** | Ancient, blind, senses vibrations; sonic booms | Huge, dark teal, glowing chest "speaker" rings that pulse with the sound, no eyes |
| Iron Golem | **Ferro, the Gentle Wall** | Gentle protective tank; hands a flower to the MVP | Brass-and-steel plates, moss on the shoulders, a heart-shaped core light |
| Sunglasses Creeper | **Slick** | Too cool, street swagger, lowrider drive-by | Chrome-green body with flame decals, gold chain, mirrored visor shades |
| Wild Creeper | **Ruckus** | Chaos gremlin, explosions, kicks crate stacks | Orange-and-black hazard stripes, fizzing fuse antenna, wide grin |
| Villager | **Barto the Trader** | Merchant who barters ("barter"), "HRMMM?!" | Big merchant coat with pockets, monocle, a sack of glowing gems (emeralds become **"aura gems"**) |
| Allay | **Lumi** | Sweet, musical, shields and carries | Small glowing sky-blue sprite with note-shaped wings that chime |
| *(kept)* MAGIN-X, Player Twin | — | Already ours | — |

**How the rename is done:**
- Display names come **only** from the Cast table, so every screen, line, subtitle and voice uses the new names from one place.
- **Internal ids stay** (`herobrine`, `e303`…) as hidden aliases, so saved battles and permadeath state keep working. Code identifiers are renamed gradually.
- **Line banks are rewritten:** about 1,500 name mentions across Kotlin, JS and lines, using the new names and in-character lines.
- **Neutral wording:**
  - "Ender", "Sculk" and "Nether" are replaced with our words: **Void**, **Echo-moss**, **Underdark**.
  - The HUD is called the **Street HUD** instead of "GTA".
  - Effect files get neutral names (Sound engine).
- **The look twists are added to the box models**, with the same blocky style and new silhouettes and colours.

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Quality detection** | `LOW_END = CPU cores < 6` (`mobs.js` :59) | Almost every phone has 8 cores, so **nearly every phone counts as high-end**. Antialiasing and **soft shadows** are switched on for mid and low phones too, which causes **lag and heat**. Phase 4's Quality Governor was never built. |
| **Heat** | No thermal monitoring (0 uses) | When the phone gets hot, Android slows it down and the stage stutters. Nothing lowers effects in response. |
| **Refresh rate** | No 90/120 Hz request anywhere | The owner goal is **60–120 Hz**, but the app never asks for high refresh, so many phones stay at 60. |
| **3D stages** | **3 separate WebGL web views:** chat mobs (+ Siege + cutscenes inside), AR battle, trailer. Each loads its own 651 KB three.js | Each web view costs about 50–100 MB of memory. Opening AR or the trailer starts a fresh 3D engine from scratch (slow first frame). |
| **Loading** | All mobs and effects in `mobs.js` are loaded at start-up (247 KB) | Slower first appearance; memory is spent on mobs that aren't on screen. |
| **Siege sync** | The elected "referee" phone sends battle moves as **plain messages on the public chat broker** | **Anyone could send fake moves** (kill a villain, force a forfeit). Fixed by the Chat privacy fix: moves are **signed** with the referee's device key (Identity). |
| **Tests** | 3 Siege rule test classes (good); `tools/mobs3d-harness/test.js` **fails 2–4 checks per run** | The harness uses random numbers (33 `Math.random` calls), so results change every run. |
| **⚠ Names** | Herobrine, Ender Dragon, Warden, Creeper, Allay, Villager, Golem, "MinecraftFx" | The mobs are **our own box-built models** (no game files are copied, which is good). But the **names and characters are Minecraft's (Mojang/Microsoft) trademarks.** That's fine for a GitHub APK, but risky if the app goes on Google Play (it could be rejected or taken down). |

## The design
```
World  (engine, managed by Absolution)
├─ Stage      ONE shared 3D stage (pooled web view) for chat mobs, Siege, cutscenes, AR, trailer
├─ Governor   real quality control: measures fps + phone heat → picks a tier live · 60/90/120 Hz
├─ Cast       every mob's look, brain, voice and moves as data (Director-editable)
├─ Twin       the female Player Twin: look customiser, Range Mode, aura poses
├─ Siege      rules kept (SiegeMath) · signed referee moves · phase 4 FX · phase 5 dreams
├─ Aura       AuraLedger + phonk drops (Sound) + synced visuals (slow-mo, shake, glow)
├─ HUD        boss bars, GTA-style HUD, buff chips as AbsoluteMagin Blocks
├─ AR         camera battle on the same stage, cast and governor
└─ Harness    repeatable tests (seeded randomness) + logic tests without WebGL
```

### 1. Stage: one shared 3D stage
- **One 3D web view, kept warm** and reused by chat mobs, Siege, cutscenes (Cinema), the AR battle and the trailer. Scenes are swapped instead of starting a new 3D engine each time.
- **Memory:** about **100–200 MB saved** when switching between them, plus an instant first frame.
- **Lazy loading:**
  - `mobs.js` is split into small modules: one per mob, one per effect pack, one per scene.
  - Only what's on screen is loaded; unused modules are unloaded when the phone is low on memory (Core memory pressure).
- **Sleeps when idle (kept):** the render loop already stops when nothing moves.
- **Safe with the WebView rules:** it's never clipped, blurred or faded as a whole (known trap), and transitions use `absTransition(webSafe = true)`.

### 2. Governor: real quality control (Siege phase 4)
- **Measures, not guesses:**
  - The stage measures the **actual frame time** during the first seconds and then continuously.
  - It reads **phone heat** (Android thermal status) and **battery saver**.
- **Tiers, changed live and smoothly:**
| Tier | When | What's on |
|---|---|---|
| **S** | Fast phone, cool, fps steady | 120 Hz where supported, antialiasing, soft shadows, full particles, post effects |
| **A** | Normal | 90/60 Hz, sharp shadows, most particles |
| **B** | Busy or warm | 60 Hz, no shadows, half particles, lower resolution scale (0.85×) |
| **C** | Hot, battery saver, or a weak phone | 30–60 Hz, simple lighting, minimal particles, resolution 0.7× |
- **Changes are gradual:** it steps down within about 1 second of stutter and steps up only after 20 seconds of smooth play, so it doesn't flicker between tiers.
- **High refresh:**
  - The app asks Android for **90/120 Hz** while 3D or animations are running, and drops back to save battery when idle.
  - This applies across the whole app (owner goal: 60–120 Hz), together with AbsoluteMagin.
- **Owner view:** current tier, fps and heat appear on the Perf HUD (Experimental) and in Ops health.

### 3. Cast: mobs as data
- **One table per character:** box-model parts and colours, animation set, brain (MAGIN-X brain board), voice (Voice cast), battle role and line bank.
- **Director-editable:** the owner can recolour a mob, swap its voice, change its lines or add a new mob variant without an update (AbsoluteMagin Kit + Engine Packs).
- **Names:** renamed to originals (owner decision, see the table at the top).

### 4. Player Twin
- **Female (owner rule).** Auto-styled from the profile (avatar colours).
- **Customiser order (my decision, since it fits the aura/phonk direction):**
  1. **Aura colour** (8 colours + gradient) and **signature aura pose** (6 poses, e.g. arms-crossed float, blade-point, hair-flip glow). These show in every aura drop, so they give the biggest "look at me" effect for the least work.
  2. **Outfit colour palette** (3-colour scheme), applied to the current outfit.
  3. **Hair styles** (8) and **outfits** (6: street, shinobi, armour, hoodie, formal, mage).
  4. **Accessories** (visor, scarf, wings, halo), unlockable with Aura/rank (Arcade & Social).
- **Range Mode (kept):** strong messages become beams against the villains.
- **Aura poses:** synced to the Sound engine's **phonk aura drops** (owner decision).

### 5. Siege
- **The rules stay exactly as they are** (`SiegeMath`, `SiegeDirector` and the line banks), including permadeath, forfeit and resurrection, enrage, teamwork, Last Stand and MVP.
- **Signed referee moves:** every battle move carries the referee phone's signature. Other phones ignore unsigned or forged moves.
- **Phase 4, Aura Overdrive FX** (on the Governor): the full FX stack, 3D grade stamps, post effects, the 808 score through the Sound mixer, and haptic patterns.
- **Phase 5, big dreams** (pick and choose later): Recap Reels (Cinema), grudges, baby dragon, biomes, emerald shop, achievements (Arcade & Social).

### 6. Aura
- **AuraLedger (kept):** points for strong messages, MVP and wins.
- **Aura moments:** each sends one cue on the Core Bus:
  - **Sound** plays the phonk drop;
  - the **Stage** does slow-mo, a camera punch and a glow;
  - the **Twin/mobs** strike poses;
  - **AbsoluteMagin** pulses the UI.
- Everything stays in sync from that one cue.

### 7. HUD
- **Moved to AbsoluteMagin Blocks:** boss bars with the damage trail, floating damage numbers, buff chips, the GTA-style HUD and the Aura ledger. So the owner can restyle them in the Director.

### 8. AR battle
- **Uses the same shared stage,** cast and governor (no second three.js).
- Camera access only while AR is open.

### 9. Harness: tests that give the same answer every run
- **Seeded randomness:** the stage uses one random generator that tests can fix to a seed. The **same run gives the same result**, which fixes the 2–4 random failures.
- **Logic without WebGL:** choreography, timing and Governor decisions are separated from drawing, so they can be tested in Node in CI. A real-GPU stage can't run in CI (known dead end).
- **A device smoke test** (manual checklist) for the visual parts.

## Files
| Part | Today | Becomes |
|---|---|---|
| Stage host | `ui/chat/MobStage.kt` (chat), AR and trailer hosts | `world/stage/*` (one pooled web view, scene switching) |
| 3D code | `assets/mobs3d/mobs.js` (one file), `siege.js`, `voxkit.js`, `ar.js` | `assets/world/` modules (core, governor, one file per mob, effects, scenes), loaded on demand |
| Governor | `LOW_END` guess in `mobs.js` | `assets/world/governor.js` + `world/governor/*` (thermal, battery saver, refresh rate) |
| Cast | Hard-coded in `mobs.js` + `MobDirector.kt` | Cast table in the Kit + per-mob modules |
| Siege | `siege/*` | Kept; moves signed via Identity keys; phase 4 on the Governor |
| Aura | `ui/chat/AuraLedger.kt` | `world/aura/*` + Bus cue to Sound and AbsoluteMagin |
| HUD | `GtaHud.kt`, `SiegeHud.kt`, `MobChatViews.kt` | AbsoluteMagin Blocks |
| AR | `ui/chat/ArBattle.kt`, `assets/ar/*` | A scene on the shared stage |
| Tests | `SiegePhase2/3Test`, `SiegePlayerHpTest`, `tools/mobs3d-harness` | Kept + seeded harness + Governor/choreography tests |

## Order
1. **Governor + real tier detection + 90/120 Hz + thermal.** This is the biggest smoothness gain for every phone.
2. **Seeded harness** (stop the random test failures).
3. **One shared stage + lazy-loaded modules.**
4. **Signed Siege moves** (with the Chat privacy fix and Identity keys).
5. **Aura cues + phonk drops + Twin customiser.**
6. **Siege phase 4 FX**, then phase 5 picks.

## Checks
- **Unit / Node tests:**
  - Governor steps (down within 1 s of stutter, up after 20 s smooth, heat forces tier C).
  - The seeded stage gives the same choreography every run; forged Siege moves are ignored.
  - Aura cue fan-out (Sound, Stage, UI get the same id).
- **Live tests:**
  - A mid-range phone holds a steady 60 fps through an ambush.
  - A 120 Hz phone shows 120 in the Perf HUD while mobs move and drops back when idle.
  - Heat the phone (long Siege) → the tier steps down with no stutter spikes.
  - Chat → AR → back: no reload pause, and memory stays flat.
