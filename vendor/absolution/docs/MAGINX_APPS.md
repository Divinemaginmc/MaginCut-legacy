# MAGIN X × the ChatGPT "Developer Tools" apps

The owner sent screenshots of about 170 apps from ChatGPT's Developer Tools store (4 Dec 2026). Each one is a
third-party server run by its own company and plugged into ChatGPT through OpenAI's app platform. MAGIN X can't use
those servers directly, because most need an account with that company, many are paid, and many only work with
Codex or on a Mac. What MAGIN X *can* do is build its own free version wherever a free public data source exists. All the
plugins below are keyless and need no sign-up. They switch on by themselves when a message needs them, and each
can be turned off in **Plugins**.

## ✅ Built (build 176)

| ChatGPT app(s) | MAGIN X version | Free source | Try |
|---|---|---|---|
| QueryHost | Minecraft servers | mcsrvstat.us | "Is mc.hypixel.net online?" |
| Not Just You | Is it down? (17 services) | Official status pages | "Is Discord down?" |
| aso.best, Sonar ASO, Review Times (partly) | App Store lookup | Apple iTunes Search | "Rating of the Duolingo app" |
| doDomain (lookup part) | Domain lookup | RDAP registries | "Is maginx.ai available?" |
| Web Performance Insights, Accessibility Repair, LovableSEO | Website audit | Google PageSpeed + on-phone check | "Audit absolution-app.vercel.app" |
| GitDiagram (+ repo questions for code reviewers) | GitHub repos | GitHub API | "Explain github.com/facebook/react with a diagram" |
| URLMe.link | Short links | is.gd | "Shorten https://…" |
| Fluenticons, Echo UI (icons) | Icon finder | Iconify | "Fluent settings icon" |
| SportsAPIs.dev | Sports | TheSportsDB | "Arsenal next match" |
| Hopper | Trending AI models | Hugging Face Hub | "Trending AI models" |
| nowyourlink Docs, Tailor docs, any docs reader | Page reader | Direct fetch + Jina Reader | "Summarize https://…" |
| Website Builder, Meeem, Youmake, Beste, UiChemy, Ronda, Coder, Coder: Websites/Apps, CodeAgent Mobile, EW AI Coding | **▶ Preview** on HTML code blocks: websites and web games run inside the chat | On-device WebView | "Make a snake game website" |
| invinoveritas | 🧐 Second opinion (quick action ✨) | The AI itself | Under any answer |
| ToTickets | 🎫 Split into tasks (quick action ✨) | The AI itself | Under any answer |

## ✅ Already in MAGIN X

| ChatGPT app | MAGIN X |
|---|---|
| loudkit (offline speech) | Read aloud + voice presets |
| saymd (voice → text) | Voice input |
| Pipecat (voice agents) | Voice mode |
| Search1API | Web search (DuckDuckGo + Wikipedia) |
| Samva, Knock, MailChannels, AgentiSend, Bird (email/WhatsApp) | Share button → WhatsApp / Email / SMS through the phone (nothing is sent automatically) |
| louisschprs (reusable workflows) | Projects + custom instructions |

## 🧠 No app needed: the AI does it from a pasted question or code

Prompt Engineer, Swagger (API design), Nexo YAML Iron, ShardX Proxy Advisor, Go: Fintech, Go: Distributed Systems,
Duende Skills, AWS CDK Project Init, Ethereum (ethskills), TokenOS Tokenomics / dApp Builder / Token Launch Planner
(planning only), Agentic Atlas, RAG & GenAI Copilot, Modelica Projects, Legacy JRXML, KnowzCode, Interactive xAPI
Designer, CliDeck Network Knowledge.

## ❌ Can't (and why)

| Reason | Apps |
|---|---|
| Needs an account or subscription with that company (their servers, their billing) | Tavus, LiveAvatar (HeyGen), VoiceLab, Runway Dev, Ship24, Antom, LaunchDarkly, CrowdStrike Falcon Fusion, Harness, Mergify, Zilliz, LanceDB, Qdrant Advisor, Pixeltable, Contrast, Baseten ×2, Fastly, ShareThis, ApyHub, Uniform, CubePath, Seam, Tuist, Expo, Coval, PromptBrake, CARBON Lite, Rill, Autonom, Knock (as a service), Bird (as a service) |
| Hosting/deploy services (they host on their own servers) | Impreza Host, Embarko, Pethost, juudd, keelson, Swigs Cloud, Tốc Biến, camelRun |
| Only work on a computer, a Mac or inside Codex | Mac Sign, Drive Commander for Mac, Harbormaster, Waggle Installer, AI Hooter, OneGate, Portable Resume, AgentDust, Atlas Scout, Apprentice, CompText Guard / Benchmark / Evidence, MiniDroid |
| Shellway (remote control of a PC) | Too risky for a phone chat app |
| Hardware / engineering niche | PCBKit, Embedr, EasyGerber, EW EDC Protocol Mapper, EW AI Power Digital Twin, MOOS-IvP Skills, Vibe Catalysis, Mojulo, Thrixel |
| Enterprise compliance and agent infrastructure | ECZ-ID (MCP Verifier, SBOM & CRA, DORA, Agent Trust, MCP Trust, API Trust), heyGRC, The 5th Ledger, VEDA Demo Analyst, FlightDeck, ProdVerity, Promotion Check, SSOT Check, Servotab, QAMap, Loupe, Video Code Reviewer, Trylle, Triage, Runzumi, BranchDeploy, MCP Boundary, Protogrid, Pluno WebMCP, Agent Relay, AgentWorld Explorer, 1F916, SCVD x402, CRIADOR / Reef, EvalDossier, Pod, Componecat, Altifigence, dotenc, castform, Adaption, TokenLab, Uptimely (needs a 24/7 server) |
| Face recognition | deepface.dev: biometric data and privacy law, so no |
| Money risk if wrong | TokenOS Contract Audit, Gas Tracker, Wallet Inspector (prices already work through the Crypto plugin) |
| Free access is blocked | Openhandle (Reddit and X close free access; Bluesky possible later) |

The CI probe (`tools/maginx_probe.py`) checks every free source on each build, so a dead one shows up in the build summary.
