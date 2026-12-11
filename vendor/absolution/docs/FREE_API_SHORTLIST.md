# Free API shortlist (researched 3 Dec 2026)

**Sources:**
- free-llm.com/free-api (49 free LLM APIs)
- freeapihub.com
- laozhang.ai and freellmapi.co (image limits)

**Rules:**
- Only free tiers that **refill**, with no card, unless noted otherwise.
- Limits change often, so re-check each one when wiring it in.
- All keys go through the gateway, never inside the APK.

## A. Chat / reasoning (for MAGIN X lanes)
| # | Provider | Free models | Free limit | Need | Status |
|---|---|---|---|---|---|
| 1 | **Google AI Studio** | Gemini 3.8 Flash, 3.6 Flash, 3.5/3.1 Flash-Lite, Gemini 4 Hydrogen, Gemma 4 | 5–30 RPM per model (shown in AI Studio); OpenAI-compatible | Google account key | **get key** |
| 2 | **OpenRouter** `:free` | Gemma 4 31B, Nemotron 3 Ultra +11 (rotating) | 20 RPM, 50/day (1,000/day after a one-time $10) | key | **get key** |
| 3 | **Groq** | GPT-OSS 120B/20B, Qwen3.8 27B, Whisper v3 | 30 RPM / 1,000 per day per the listing; our note says 10 RPM / 100 per day from 14 Dec, so verify | have | have |
| 4 | **Cloudflare Workers AI** | GPT-OSS 120B, Qwen3.8 27B, Gemma 4, Llama 3.3 70B, Nemotron 3 Super + Whisper + **FLUX** | 10,000 neurons/day shared (≈170 FLUX images or lots of chat) | account ID + API token | **get key** |
| 5 | **Runcrate** | DeepSeek V4.1 Flash, GLM 5.3, gpt-oss 120B, Qwen3.8 Flash (1M ctx) | weekly allowance | have | have |
| 6 | **Z.AI (GLM)** | GLM-4.7-Flash, GLM-4.5-Flash, **GLM-4.6V-Flash (vision)** | about 1 request/second | account | **get key** |
| 7 | **Kilo Gateway** | Nemotron 3.5 Lightning, Nemotron 3 Ultra… | 200/hour per IP, keyless | none | in use |
| 8 | **OVH AI Endpoints** (EU) | GPT-OSS 120B, Whisper v3 Turbo, image +23 | 2 RPM anonymous / 400 RPM with an account | account | optional |
| 9 | **Requesty** | Gemma 4 31B, Nemotron 3 Nano Omni… | 200/day | key | optional |
| 10 | **Inferbase** | GPT-OSS, DeepSeek V4 Flash, Qwen3.6, Kimi K2.7 Code | 100 managed/day | key | optional |
| 11 | **CheapLLM** | DeepSeek V4.1 Flash (tools, JSON, vision) | free during beta, 1 at a time | account | optional |
| 12 | **Cohere** (trial) | Command A, A Vision, A Reasoning, Aya | 20 RPM, 1,000/month, non-commercial | key | optional |
| 13 | **Plugsky** | micro, lite | 100/day | have | have |
| 14 | Pollinations, LLM7 | various | small | have | in use |

**Skip:**
- Hetzner (free experiment ends 8 Dec)
- ModelScope, SiliconFlow, Zhipu CN, Moark, iFlytek (need a Chinese phone number or real-name ID)
- Nous Portal (needs a card)

## B. Images
| Provider | Free limit | Notes |
|---|---|---|
| **Cloudflare Workers AI FLUX.1 schnell / FLUX.2 klein, dev** | ≈104–173 images/day (1024², 4–8 steps) from the shared 10k neurons | best refilling option; returns base64 |
| Pollinations | small key balance | have |
| NVIDIA build (FLUX.1 dev) | trial terms, no fixed quota | non-commercial; we already have an NVIDIA key |

## C. Voice
| Provider | Free limit | Use |
|---|---|---|
| Groq Whisper / Cloudflare Whisper | inside their free limits | speech → text |
| **Unreal Speech** | 250,000 characters (≈6 h audio) on the free plan | text → speech backup |
| ElevenLabs | small free plan | best quality TTS, owner only |
| Groq Orpheus, Edge TTS | have | current voices |
| Deepgram | $200 one-time credit (trial) | optional |

## D. Video
- **JSON2Video:** we have the key; 600 one-time credits, owner only.
- **HunyuanVideo, LTX-Video, Mochi, MAGI-1, FramePack:** open-source *weights*, not free APIs. They need a GPU, or a paid host (fal, Replicate).
  - Free route: a Hugging Face Space or a Colab notebook. These are slow and not reliable for an app.
- Agnes AI (text/image/video, about 2 video RPM): third-party listing only, so verify before using.
- PixVerse, Kling, Hailuo, Runway: daily credits in their apps; their APIs are paid.

## D2. Kie.ai (key saved 3 Dec): paid, NOT free
- **Model:** pay-as-you-go credits (1 credit ≈ $0.005). **80 one-time free credits ≈ $0.40.** Credits never expire, and failed tasks aren't charged.
- **API:** `POST https://api.kie.ai/api/v1/jobs/createTask` with a Bearer key. Results via task polling. Limit: 20 requests per 10 s.
- **What 80 credits buy:**
  - ≈50 FLUX 3 Klein images (1.6 credits each)
  - or 2 Veo 3.1 Lite 8-s 720p videos with audio (30 credits each)
  - or a handful of Suno songs
- **Use:** an owner-only "Premium studio" in MAGIN X (Veo video, Suno music, FLUX 3). Never for normal users unless the owner tops up.

## E. For Absolution itself (Watch tab and others)
- **TMDB:** movie/TV info, trailers, posters; free key. Use for Watch tab cards.
- **Pixabay:** 4M+ royalty-free images and videos; free key, about 100 requests/min. Use for wallpapers, backdrops, Director assets.
- **Last.fm, Spotify Web API:** music metadata for mood music.
- **Kitsu:** anime database, free.
- **Open Food Facts:** barcode to nutrition, no key.
