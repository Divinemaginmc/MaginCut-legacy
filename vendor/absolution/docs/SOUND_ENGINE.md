# Sound engine: music, ambience, sound effects, haptics, the audio mixer (draft)

**Status: plan only, nothing built yet.**
Sound is engine 13 of 16 (`docs/ENGINES.md`). Today it is 4 files and about 1,300 lines:
- `util/MaginMusicEngine.kt`: procedural music, 9 tracks plus start jingles;
- `util/ProceduralAmbientMixer.kt`: rain, vinyl and cyber hum;
- `ui/components/AmbientMixerDialog.kt`;
- `ui/chat/MinecraftSounds.kt`: 16 chat sound effects.

`util/AlarmSoundPlayer.kt` belongs to the Planner engine but plays through this mixer.

**Owner decisions (3 Dec):**
- **Audio focus + headphones-unplugged pause + voice ducking ship in v-2:2.**
- **Music keeps playing when you leave the app,** with lock-screen and notification controls (play/pause, next, stop). It still pauses for calls and other apps' music (audio focus).
- **Auto mood music ON by default, plus PHONK for "aura" moments** (see §4b).

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Who controls the speaker** | **6 separate players:** music, ambience, sound effects, alarm, voice (MediaPlayer), Lounge (MediaPlayer), plus WebView audio for mobs and cutscenes and YouTube. Each opens its own audio stream. | **No "audio focus" anywhere** (0 uses). The app's music **keeps playing over Spotify or YouTube Music**, and doesn't pause for **phone calls** or other apps' sounds. Voices don't lower the music, so a mob line and the music fight at full volume. Videos pause the music only in 2 hand-coded places. |
| **Sound effects** | `res/raw` doesn't exist, so **all 16 effects use the synthesised fallback** (beeps generated in code) | The good effect files were never added. They sound thin. |
| **Names** | "Minecraft sounds" (bow_shoot, warden_boom, ender_dragon…) | ⚠ **Real Minecraft sound files are copyrighted by Mojang/Microsoft.** We must use our own or royalty-free effects. The synthesised ones are fine. |
| **Music** | 9 tracks generated live (lo-fi, synthwave, anime battle…) at 24 kHz | Nice and tiny (no files). But it runs on its own thread at all times, and there's no crossfade between tracks. |
| **Ambience** | Rain, vinyl and cyber hum generated live at 22 kHz | Fine. It has a separate volume and isn't lowered for voices either. |
| **Haptics** | 17 files vibrate the phone their own way | No shared vibration patterns, and it ignores the phone's "touch vibration off" setting in places. |
| **Volume settings** | Music volume only | No separate sliders for effects, voices and ambience. |

## The design
```
Sound  (engine, managed by Absolution)
├─ Mixer      ONE audio output with buses: Music · Ambience · Voice · SFX · Alarm(Planner) · Video
├─ Focus      plays nicely with the phone: pauses for calls, other apps, headphones unplugged
├─ Ducking    music/ambience dip automatically when someone speaks or a video plays
├─ Music      9 procedural tracks + new PHONK tracks · crossfades · mood auto-pick (ON) · aura drops
├─ Ambience   rain · vinyl · cyber hum (kept) + new: forest, café, space station
├─ SFX        one royalty-free effect pack (small, compressed) with the synth as backup
├─ Haptics    one set of vibration patterns that follow the phone's settings
└─ Settings   sliders per bus · "quiet mode" · respects silent/vibrate mode
```

### 1. Mixer: one engine instead of six
- **Every sound goes through one mixer** with separate **buses**: Music, Ambience, Voice, SFX, Alarm and Video. Each bus has its own volume and mute.
- **Saves battery and memory:** the procedural music and ambience are mixed into **one** audio stream instead of three. Each idle bus sleeps, so no threads run when it's quiet.
- **WebView audio (mobs, cutscenes):** the 3D stage reports when it's speaking or playing music. The mixer treats it as part of the Voice/SFX bus for ducking.
- **The alarm bus always wins.** Planner alarms play on the phone's alarm channel even in silent mode (with the user's permission), and never get ducked.

### 2. Focus: playing nicely with the phone
- **Android audio focus:**
  - When another app starts music or a call comes in, the app's music and ambience **pause**, then resume afterwards (or stay paused if the user started something else).
  - Short notification sounds from other apps just **lower** the app's music briefly.
- **Headphones unplugged / Bluetooth disconnects:** music pauses instantly, so it doesn't blast from the speaker.
- **Silent / vibrate mode:** the app's sound effects follow it. Music only plays if the user started it.
- **YouTube and videos** (Media engine): they take focus automatically, which replaces the 2 hand-coded pauses.

### 3. Ducking: voices always clear
- **When a mob, MAGIN-X or a voice note speaks,** music and ambience smoothly dip to about 30% and come back after it finishes (a quarter-second fade).
- **Cutscenes:** music is replaced by the cutscene's own score (Cinema engine), then the track resumes.

### 4. Music (kept, upgraded)
- **The same 9 procedural tracks and start jingles,** still generated live, so they add no file size.
- **Crossfade** (2 seconds) when changing tracks.
- **Mood auto-pick (ON by default, owner decision):** see §4b. Battle music rotates phonk with Getsuga Overdrive.
- **Keeps playing in the background (owner decision)** with lock-screen and notification controls.

### 4b. Phonk for aura (owner ask)
- **New procedural phonk tracks**, generated live like the others, so no files and no copyright issues:
  - **"Aura Drift"** (~140 BPM drift phonk): distorted 808 slides, cowbell melody, hard clap;
  - **"Shadow Memphis"** (~130 BPM, darker): detuned bell, tape-hiss, chopped vocal-like synth stabs (synthesised, never sampled from real songs).
- **Aura moments:** a **5–8 second phonk drop** on:
  - Siege victory, boss kill, rank-up, level-up;
  - a perfect streak;
  - MAGIN-X "aura +1000" roasts;
  - the owner can add moments in the Director.
- **During the drop:** the current music ducks, the drop hits, then the track fades back.
- **The drop is a cue on the Bus.** AbsoluteMagin can sync visuals to it (slow-mo, screen shake, a glow pulse) and the Twin/mobs can do an aura pose (World engine).
- **Auto mood:** Siege/battle plays Aura Drift or Getsuga Overdrive (rotating); journaling plays Astral Sanctuary; focus plays Obsidian Focus Flow; chill/lounge plays Neon Rain Lo-Fi.
- **Settings:** Aura drops on/off (on by default) and phonk volume follows the Music slider.

### 5. Ambience (kept, upgraded)
- **Kept:** rain, vinyl and cyber hum.
- **New generated scenes:** forest, café murmur, space station.
- **Sleep timer:** fade out after 15, 30 or 60 minutes.
- **Pairs with Planner focus mode:** an ambience can start with a focus timer.

### 6. Sound effects
- **One royalty-free effect pack** (CC0 or our own), about **300 KB in total** (Opus, compressed by the Storage Compression skill), for the same 16 moments: send, receive, level up, XP, arrow hit, boom and so on.
- **Same feel, not Minecraft's files.** Names become neutral (`xp_orb` becomes `xp_chime`, `warden_boom` becomes `deep_boom`).
- **The synthesised versions stay as backup,** so a sound never goes silent.
- **Kit-driven:** the owner can swap which sound plays for which moment in the Director.

### 7. Haptics
- **One set of named patterns:** tap, success, warning, hit, heartbeat and level up. They use the phone's rich haptic effects where available.
- **Follows the phone's "touch vibration" setting** and the app's own Haptics switch.
- **Replaces the 17 separate vibration calls.**

### 8. Settings
- **Sliders:** Master · Music · Voices · Effects · Ambience. Alarm volume stays in Planner.
- **Quiet mode:** one tap mutes everything except alarms and voice notes you play yourself.
- **"Lower music when someone speaks"** (on by default).

## Files
| Part | Today | Becomes |
|---|---|---|
| Mixer + focus + ducking | — (each player opens its own stream) | `sound/mixer/*` (buses, one output, focus, ducking) |
| Music | `util/MaginMusicEngine.kt`, `MusicTrack` in `model/MemoryModels.kt` | `sound/music/*` (tracks kept, crossfade, mood) |
| Ambience | `util/ProceduralAmbientMixer.kt`, `AmbientMixerDialog.kt` | `sound/ambience/*` + Blocks for the dialog |
| SFX | `ui/chat/MinecraftSounds.kt` (synth only) | `sound/sfx/*` + `res/raw` royalty-free pack, neutral names |
| Haptics | `triggerHapticPulse` + 17 files | `sound/haptics/*` |
| Alarm output | `util/AlarmSoundPlayer.kt` (Planner) | Planner logic on the Sound alarm bus |
| Voice/Lounge playback | `VoiceQueueManager` and `Lounge` MediaPlayers | Voice bus on the mixer |

## Order
1. **Audio focus + headphones-unplugged pause + ducking for voices.** Small fixes that are very noticeable, so they could join v-2:2.
2. **The mixer with buses** (music, ambience and voice on one output) + volume sliders.
3. **Royalty-free effect pack + neutral names.**
4. **Haptic patterns.**
5. **Crossfades, mood auto-pick, new ambience scenes, sleep timer.**

## Checks
- **Unit tests:** ducking curve (dips to 30%, restores); bus volume maths; the focus state machine (loss, transient loss, duck, regain); the effect fallback (missing file → synth).
- **Live tests:**
  - Play Spotify → open the app → the app's music doesn't start over it.
  - Receive a call → the music pauses and comes back after.
  - Unplug headphones → silence.
  - A mob speaks during music → the music dips and comes back.
  - Silent mode → no effects, but alarms still ring.
