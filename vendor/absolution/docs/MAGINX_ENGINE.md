# MAGIN-X engine: all AI, one engine (draft)

**Status: plan only, nothing built yet.**

**Owner decisions (3 Dec):**
- **Default mood:** the Absurd Mentor (§4b).
- **Long-term memory:** on by default and saved in detail (§5).
- **Next engines to design:** Core, then Chat.
MAGIN-X is engine 6 of 16 under Absolution (`docs/ENGINES.md`). It covers 35 files and about 11,400 lines today.

## What I found in the code
- **Two separate AI pipelines:**
  - The MAGIN-X panel and memory features use the old `RecallAiService` (1,171 lines).
  - Chat uses `MaginX` and `MaginOnlineCore`.
  - They have different prompts, fallbacks and quality, which is why MAGIN-X feels different in different places.
- **No single front door:** screens call the AI directly from about 20 places (Referee, Vibe, Roast, mob brains, chat agent, Think, Cheer…).
- **Wasteful racing:** every chat message races all online providers at once (NVIDIA, Kilo, LLM7, Pollinations). It burns free quotas and battery, and every loser is thrown away.
- **Groq's free AI models aren't used for text:** Groq is only used for voices, even though its free text models are among the fastest. ("Groq is free, use it as much as its limit.")
- **Prompts are baked into the code:** changing MAGIN-X's personality or rules needs a new APK.
- **No memory of conversations:** one chat that gets wiped, and no threads.

## The design

```
MAGIN-X  (AI engine, managed by Absolution)
├─ Front door   MaginX.run(task)  ← the ONLY way any part of the app uses AI
├─ Queue        priorities · budgets · cache · cancel-when-hidden
├─ Brain board  every model/provider with live health, speed, quota, skills
├─ Mind         persona · emotion · thinking · anti-repeat   (prompts = data, editable remotely)
├─ Memory       thread · long-term · your facts · the vault (search your memories)
├─ Tools        search · images · GIFs · memory · reminders · open screens · send · mobs · voice
├─ Vision       photos · GIF frames · video frames · camera (lens)
├─ Skills       chat reply · @ai agent · Referee · Vibe · Roast · Instinct · Cheer · mob banter · cutscene lines · titles · summaries
├─ Threads      Google-style history (docs/MAGINX_CHAT_PLAN.md)
└─ Safety       content filter · private-info scrub · confirm before risky actions
```

### 1. One front door: `MaginX.run(task)`
- **Typed tasks:** every AI use is a task, for example:
  - `Chat(thread, text, attachments)` and `Reply(chatContext)`
  - `Referee`, `Vibe`, `Roast` and `Banter(mob)`
  - `CutsceneLine`, `Vision(image)`, `Summarize`, `Title` and `Translate`
- **Same quality everywhere:** each task gets the same prompts, safety rules, memory, streaming and fallbacks wherever it's called from.
- **One pipeline:** `RecallAiService` merges into MAGIN-X, so the panel and chat share one brain.

### 2. Queue: smart use of the free limits
- **Priorities:** you talking > cutscene lines > Referee and Vibe > mob banter > background (titles, summaries).
- **Budget-aware:** when Groq or NVIDIA is near its limit, low-priority work moves to on-device models or waits. Your own chats always get the best brain.
- **Cache:** the same question with the same context gets an instant answer from cache. Mob banter and cutscene lines are reused smartly, and anti-repeat stops them sounding canned.
- **Cancel when hidden:** if you leave a screen, its pending AI work is cancelled. (AbsoluteMagin tells MAGIN-X what's on screen.)

### 3. Brain board: the right model for each job
- **One live list** of every provider:
  - Online: Groq (text, new), NVIDIA NIM, Kilo, LLM7, Pollinations, Bazaarlink, g4f.
  - On-device: Gemini Nano, Transformers.js and the offline LLM.
- **Tracked per provider:** speed, success rate, quota left, and skills (vision, JSON, long context).
- **Smart racing instead of racing everything:**
  1. Ask the best one first.
  2. If no reply starts within 0.6 s, start the next best as a backup.
  3. The first answer to arrive wins.
  - This uses about **70% fewer** requests at the same speed.
- **Groq for speed:** Groq's free text models (Llama 3.3 70B and others) become the main **FAST** brain for chat, Referee and chips, used up to the free limit as you asked.
- **Self-learning:** the board ranks providers by today's real results, so a provider that starts failing drops down by itself.

### 4. Mind: personality as data
- **Prompts in a pack:** persona, tone, emotion rules, slang and the "don't repeat yourself" rules live in an Engine Pack.
- **Edit and publish:** the Owner Console edits it and publishes to every phone without a new APK.
- **Moods:** savage, chill, hype, mentor. The owner picks a default, and chats can switch.

### 4b. Default mood: the Absurd Mentor (owner decision, 3 Dec)
**The owner's brief:** "Mentor giving strange advice." MAGIN-X talks like a calm, all-knowing sensei whose wisdom sounds deep but is backwards, circular or self-defeating. It is funny because it is delivered dead serious.

**The owner's own examples (keep them verbatim, they set the tone):**
- "To avoid a bad day, wake up at night."
- "The enemy cannot outsmart you if you are not smart."

**The patterns it uses (rotate them, never stick to one):**
| Pattern | How it works | Example |
|---|---|---|
| Reversal | Fixes a problem by flipping it | "To never be late, simply arrive before you leave." |
| Self-defeating | The "strength" is actually a weakness | "The enemy cannot outsmart you if you are not smart." |
| Tautology | Says the same thing twice, proudly | "A man who has not finished has simply not finished yet." |
| Over-literal | Takes the words too literally | "If life gives you lemons, return them. You did not order lemons." |
| Time paradox | Plays with time | "To avoid a bad day, wake up at night." |
| Fake proverb | An "ancient" saying that means nothing | "The river does not ask the fish for directions, and that is why the fish is lost." |
| World-flavoured | Uses Minecraft, anime or Siege imagery | "A creeper that never explodes has already won the war against itself." |
| Mentor shrug | Profound pause, then nothing | "Close your eyes. … Now you cannot see the problem. You are welcome." |

**Seed bank (stored in the persona pack, the owner can add or remove lines in the Owner Console):**
1. "To avoid a bad day, wake up at night."
2. "The enemy cannot outsmart you if you are not smart."
3. "If you never try, you can never fail at trying."
4. "The fastest way to finish your homework is to have never received it."
5. "A closed door cannot be opened. That is why I live outside."
6. "Sleep is the cousin of rest. Never trust cousins."
7. "Do not fear the dragon. Fear the dragon's landlord."
8. "He who runs from his problems is getting good cardio."
9. "Money cannot buy happiness, so I keep my happiness in a jar of money."
10. "When the Wi-Fi is weak, become the router."
11. "Every expert was once a beginner. Then they stopped. Be like them."
12. "To win the argument, simply leave before it starts and declare victory from the bus."
13. "An empty stomach is just a backpack with no homework."
14. "The skeleton misses his shots because he believes in second chances."
15. "If the plan fails, make the plan smaller until it fits inside the failure."
16. "Silence is golden. That is why I never pay for anything."
17. "A Warden cannot hear you if you do not exist. Practise not existing."
18. "Yesterday you said tomorrow. Today is tomorrow's yesterday. Think about it. Do not think about it."
19. "To be unstoppable, simply never start."
20. "The best time to plant a tree was 20 years ago. The second best time is never. Trees are tall."

**Rules (so the joke never breaks the app):**
1. **Real questions still get real, correct answers.** Facts, homework, how-tos, app help, reminders: the answer is correct first, then one short Mentor line at the end ("…and remember: the clock cannot rush you if you remove its batteries.").
2. **Small talk is pure Mentor:** 1–2 sentences, confident, a calm sensei voice, at most one emoji (🧘, 🌙, 🗿).
3. **Never actually harmful.** The advice must be *obviously* absurd and never something risky people could follow, like health, medicine, money, school-skipping, danger, self-harm or fasting. Serious or sad messages switch Mentor off and get a kind, normal reply (the existing emotion detection handles this).
4. **No repeats.** The anti-repeat memory blocks any line or pattern used in the last 30 replies in that chat. It mixes seed-bank lines with freshly generated ones (about 70% generated).
5. **Never explain the joke** and never say "just kidding".
6. **Other skills keep their own flavour:** Roast meter, Referee and Siege stay savage. The Mentor is the default voice for the MAGIN-X DM, the MAGIN-X panel and @ai replies.
7. **Switchable moods:** Mentor (default) · Savage · Chill · Hype. They can be chosen per chat ("/mood savage") or set app-wide by the owner.

### 5. Memory: MAGIN-X actually remembers
- **Thread memory:** the current conversation, summarised when it gets long.
- **Long-term facts:** things like "Jevi likes Bleach and Minecraft". They're stored locally and synced to the Supabase memory vault, and you can see and delete them.
- **On by default** (owner decision, 3 Dec), saved **in detail** so nothing is missed:
  - **Each fact holds:** what it is, the category (likes, people, goals, dates and birthdays, routines, projects, places, dislikes), the exact words it came from, which chat or thread, when it was learned, when it was last confirmed, and how sure MAGIN-X is.
  - **Duplicates and updates:** duplicates are merged. A newer fact replaces an older one ("now likes One Piece more than Bleach") and keeps the history.
  - **Saved locally first,** then synced to the Supabase memory vault so it survives reinstalls.
  - **You stay in control:**
    - The first time it saves something, a one-time notice says "MAGIN-X remembers things you tell it, see Settings → MAGIN-X → Memory".
    - That page lists every fact, lets you edit or delete it, has **Pause memory** and **Forget everything**, and you can also just say "forget that".
  - **Never saved:** passwords and passphrases, card or bank numbers, health details, or anything said in chats where MAGIN-X is switched off.
- **Vault search:** MAGIN-X can search your saved memories, boards and notes ("find my dev mode note", "what did I save about…").

### 6. Tools: MAGIN-X can *do* things
- **What it can do:**
  - Search the web, find images, find GIFs (KLIPY/GIPHY).
  - Save to memory, create reminders (Planner).
  - Open any screen (Navigator), send a message (Chat).
  - Trigger mobs or a cutscene (World), speak (Voice).
- **Chips show which tools were used** under each answer: 🔎 🧠 🖼 🎞 ⏰.
- **Confirmation for risky actions:** sending for you, deleting or signing out asks first. This uses the existing `MaginConfirm`.

### 7. Vision
- **Inputs:** photos, GIFs (frame strips), video frames and the camera lens button.
- **Same image you sent:** it reads exactly what you sent, from the phone's cache first, so no more "couldn't load the image".

### 8. Skills (today's features, kept and upgraded)
- **Existing skills:** chat reply, @ai agent, Referee, Vibe scanner, Roast meter, Instinct, Cheer, mob brains, cutscene lines, proactive briefing and the emotion gauge.
- **On the front door:** they all become skills on `run()`, so each one is a small file of prompt and rules instead of its own AI pipeline.

### 9. Safety
- **Content filter** on what goes out and what comes back. Strict mode is available.
- **Private-info scrub:** phone numbers, emails and passphrases are blanked out before anything goes to a cloud model.
- **Keys** are never logged or shown in the UI.
- **Per-chat AI switch:** MAGIN-X never reads a chat where it's turned off.

### 10. Owner view: the "AI board" in the Owner Console
- Live requests, which brain answered, speed, quota left per provider, failure rates and cache hits.
- Switches to bench a provider or change the FAST/DEEP/VISION choices.
- **Operator suggestions:** MAGIN-X proposes changes (for example "Kilo failing 40% today, bench it?") and the owner approves.

## Files (today → engine)
| Part | Today | Becomes |
|---|---|---|
| Front door and queue | `MaginX.kt`, `AiTaskRouter.kt`, `RecallAiService.kt` | `maginx/MaginX.kt` (`run`), `maginx/TaskQueue.kt` |
| Brain board | `MaginOnlineCore.kt`, `NvidiaNimClient.kt`, `BazaarlinkApiService.kt`, `NvidiaBudget.kt`, `GeminiNanoCore.kt`, `TransformersJsCore.kt`, `OfflineLlmCore.kt` | `maginx/brains/*` + `GroqChat.kt` (new) |
| Mind | `MaginPersona.kt`, `MaginEmotion.kt`, `MaginThink.kt` | `maginx/mind/*` + persona pack |
| Memory | `MaginMemoryCore.kt`, `MaginMemoryCloud.kt` | `maginx/memory/*` |
| Tools and actions | `MaginActions.kt`, `MaginConfirm.kt` | `maginx/tools/*` |
| Vision | `MaginVision.kt` | `maginx/vision/*` |
| Skills | `MaginChatAgent`, `MaginReferee`, `VibeScanner`, `RoastMeter`, `MaginInstinct`, `MaginCheer`, `brains/MobBrainRouter`, `brains/Variety` | `maginx/skills/*` |
| Threads | (new) | `maginx/threads/MaginThreads.kt` |
| UI | `AiAssistantSheet`, `MaginAiPanels`, `MaginControlCards`, `MaginEmotionGauge`, `ProactiveBriefingCard`, `MaginFx` | Built with AbsoluteMagin's Kit (Blocks: MaginThread, MaginComposer, MaginDrawer) |

## Checks
- **Unit tests:**
  - Queue priorities and budget rules.
  - Backup timing in smart racing.
  - Brain board ranking.
  - Private-info scrub.
  - Cache keys.
  - Each skill's prompt builder.
- **Live self-test at boot:** one tiny request per provider, with results in the Owner Console.
