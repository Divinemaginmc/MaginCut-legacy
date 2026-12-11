# Identity engine: accounts, profile, devices, keys, owner level (draft)

**Status: mostly a plan. Built so far: §3 unique @handle (v-2:4: `engine/identity/Handles.kt`, `HandlePicker.kt`, server `app_handles`).** The rest is not built yet.
Identity is engine 4 of 16 (`docs/ENGINES.md`). Today it is 8 files and about 3,200 lines: `auth/*` (Google sign-in, welcome, YouTube link), `AccountScreen`, `ProfileIdentitySheet` and `AccountProfileSheet`.

**Owner decisions (3 Dec):**
- **Everyone picks their own @username.** No auto-generated names. Existing users (including every `Shadow_01`) must choose one once, the next time they open the app. The app suggests nothing unless the chosen name is taken.
- **Who can message you: anyone, by default.** It can be changed in Privacy.
- **Owner two locks: OK.** The owner will name the owner's Google account privately when this is built.
- **Account deletion ships in v-2:2** (Google Play rule).

## What I found in the code
| Area | Today | Problem |
|---|---|---|
| **Sign-in** | Google sign-in (Credential Manager) → **Firebase Auth**. "Sign in later" gives Local Mode (guest). | Works. But **Supabase, the chosen backend, has no idea who the user is.** Every Supabase call uses only the public key. Per-user rules (memories, Storage Pool, the 500 MB limit) are therefore impossible today. |
| **Chat identity** | A random `abs_` + **8 characters** made on each install (`SettingsRepository.getOrCreateAbsUid`) | **Not linked to your Google account:** reinstall or a new phone gives you a **new chat identity**, so friends lose you and old chats don't recognise you. The id is short, and anyone can claim to be anyone on the chat network (the Chat spoofing finding). |
| **Handle** | `shinobiHandle`, default `Shadow_01` | **Not unique.** Many people can be "Shadow_01", and there's no @username to find people by. |
| **Profile photo** | A gallery pick is saved as a `content://` link | Works only on that phone (Storage finding). |
| **MAGIN-X memory lock** | The cloud copy is encrypted with a key **made from your uid + email** | Anyone who knows (or guesses) both could decrypt it. It needs a real random key. |
| **Account deletion** | **None** | ⚠ **Google Play requires** in-app account deletion (plus a web link) for apps that create accounts. Without it, Play can reject an update. |
| **Devices** | No list | You can't see which phones are signed in, or sign out a lost phone. |
| **Owner level** | Owner passphrase checked on the server (bcrypt + lockout) | Good. Anyone who learns the phrase becomes the owner on any phone. It should also be tied to the owner's account. |

## The design
```
Identity  (engine, managed by Absolution)
├─ Account     Google sign-in → Supabase Auth · guests get a real anonymous account (upgrade later, keep data)
├─ Link        one-time move from Firebase Auth / old abs_ id → new account (nothing lost)
├─ Profile     unique @handle · name · avatar (Storage Pool) · bio · status ring · rank
├─ Keys        per-device keys in Android Keystore → chat end-to-end encryption + signatures
├─ Devices     list of signed-in phones · sign out remotely · "new phone" restore
├─ Privacy     who can find/message me · block · hide online · account deletion (Play rule)
├─ Owner       owner = owner's account + passphrase (two locks) · Director / Owner Console
└─ Welcome     NeonInk welcome + manifesto + sign-in screen as AbsoluteMagin Blocks
```

### 1. Account: Supabase Auth (Firebase retired)
- **Same Google button,** new back end:
  - The Google ID token the app already receives is sent to **Supabase Auth** (`signInWithIdToken`), so Supabase knows exactly who you are.
  - **Free plan: 50,000 monthly users.**
- **Guests get a real anonymous account** (Supabase anonymous sign-in), not just Local Mode.
  - Guests can chat, sync and use the Storage Pool within their limit.
  - **Later, "Sign in with Google" upgrades the same account**, so nothing is lost.
- **Why not keep Firebase Auth?**
  - Supabase *can* trust Firebase logins (third-party auth). But that needs a custom "authenticated" role claim on every user, which means Firebase Cloud Functions or Identity Platform, and those need the paid Blaze plan.
  - Supabase Auth with the same Google token is free and simpler.
- **Session:** saved in Core's encrypted store and refreshed automatically. Sign-in survives app updates.

### 2. Link: move existing users without losing anything
- **On first launch after the update, while the old Firebase session still exists:**
  - The app sends the Firebase token to a small **Supabase Edge Function**. It verifies the token with Google's public keys and records `firebase_uid → new account`.
  - Existing Firestore memories are then copied once (Memory engine migration).
- **Old `abs_` chat id:** kept as an **alias** on your profile, so old chats and friends still find you. New chats use the new account id.
- **Firebase Auth is removed** after the migration period. That's one fewer SDK in the app.

### 3. Profile
- **Unique @handle** (like Instagram), checked live as you type ("@raven is taken, try @raven_512").
  - **Owner rule:** everyone chooses their own name. There are no auto names, and `Shadow_01` users must choose one on their next launch.
  - Display names can still repeat.
- **Avatar:** uploaded to the `avatars` bucket (Storage Pool), so everyone and your next phone see it. Google photo by default.
- **Bio, status ring** (online, busy, in battle, ghost) and **rank badge** (from Arcade & Social, e.g. 🥷 SHINOBI).
- **One profile card** used everywhere (chat, Lounge, Discover, MAGIN-X), built from the AbsoluteMagin Kit.

### 4. Keys: the base of chat privacy
- **Each phone makes its own key pair** inside the **Android Keystore** (hardware-protected where available). The private key never leaves the phone.
- **The public key is published on your profile.** Chat uses it for **end-to-end encryption and signatures**, so nobody can read your DMs or pretend to be you (the Chat privacy fix).
- **New phone:** your chats are re-shared to the new phone's key by your other phone, or restored from your encrypted backup.
- **Safety number:** an optional "verify" screen where two people compare a code, like Signal.
- **MAGIN-X memory key:**
  - A **random key** replaces the uid + email one.
  - It's stored in your **Google Drive app folder** (your own Drive) and in the Keystore.
  - Supabase only holds the encrypted memory, so **nobody except you has both halves.**

### 5. Devices
- **Settings → Account → Devices:** every signed-in phone, with model, last active time and city-level location (optional).
- **Sign out a lost phone** remotely. Its session and chat key are revoked.
- **"New phone" flow:** sign in, then your profile, memories (Storage Pool), settings (Android backup) and MAGIN-X memory come back automatically.

### 6. Privacy
- **Who can find me** (everyone, people with my @handle, nobody) · **who can message me** (**everyone by default**, contacts, nobody).
- **Block and report;** blocked users can't see your status or message you.
- **Hide online status / last seen.**
- **Delete my account (Google Play rule):**
  - **In the app** (Settings → Account → Delete account), with a 7-day undo window, plus a simple **web page** for people who uninstalled.
  - It removes the profile, memories, storage files (every Pool provider), chat keys and MAGIN-X memory.
- **Download my data:** one file with everything, using the Storage backup format.

### 7. Owner level: two locks
- **Owner = the owner's account** (stored in `admin_private`) **+ the passphrase.**
  - The passphrase alone on someone else's account no longer unlocks the Director or Owner Console.
- **Existing safeguards kept:** bcrypt and lockout.
- **"Owner devices" list:** owner powers can be revoked from a lost phone.

### 8. Welcome
- **Kept:** the NeonInk welcome, the manifesto and the sign-in screen, rebuilt as AbsoluteMagin Blocks so the owner can restyle them in the Director.
- **Sign-in screen:**
  - Big **Continue with Google** and **Try as guest** buttons, plus a one-line promise ("Your chats are end-to-end encrypted").
  - A YouTube connection is offered after sign-in. It's the modern Google page (owner ask); Google blocks sign-in inside embedded WebViews, so it uses the native consent screen.

## Files
| Part | Today | Becomes |
|---|---|---|
| Sign-in | `auth/AuthManager.kt` (Firebase Auth + screens) | `identity/account/*` (Supabase Auth, anonymous guests, session) + Blocks for the screens |
| Link/migration | — | `identity/link/*` + Supabase Edge Function `link-firebase` |
| Chat id | `SettingsRepository.getOrCreateAbsUid` | Account id + `abs_` alias on the profile |
| Profile | `ProfileIdentitySheet.kt`, `AccountProfileSheet.kt`, `AccountScreen.kt`, `shinobiHandle` | `identity/profile/*` (unique handle, avatar via Storage) + Kit profile card |
| Keys | — (Gun mesh has its own keys) | `identity/keys/*` (Keystore key pairs, public keys on profile, safety numbers) |
| MAGIN-X memory key | `ai/magin/MaginMemoryCloud.kt` (uid + email key) | Random key in Keystore + Drive app folder |
| Devices / privacy / delete | — | `identity/devices/*`, `identity/privacy/*`, Edge Function `delete-account` + web page |
| Owner | `admin_private.check_key`, Owner Console | Account + passphrase check, owner devices |
| YouTube | `auth/YouTube*.kt` | Kept and moved under Identity (linked accounts) |

## Order
1. **Supabase Auth sign-in + anonymous guests + Firebase link.** Everything per-user (memories, the Storage Pool, the 500 MB limit, chat keys) depends on this.
2. **Unique @handle + uploaded avatars** + the `abs_` alias.
3. **Device keys + public keys on profile.** This goes with the Chat privacy fix, which can use them.
4. **Account deletion + download my data** (Play rule).
5. **Devices list + remote sign-out + owner two locks.**
6. **New random MAGIN-X memory key** (re-encrypt once).

## Checks
- **Unit tests:**
  - Handle rules (allowed characters, taken, reserved names like @owner/@maginx).
  - The alias lookup finds old `abs_` ids; guest → Google upgrade keeps the same account id.
  - Key generation/serialisation; owner check needs both the account and the passphrase.
- **Live tests:**
  - Reinstall → sign in → same chat identity, friends still see you, avatar shows.
  - A guest makes memories → signs in with Google → memories still there.
  - Delete account → profile, files and memories gone; sign in again → fresh account.
  - Sign out a phone from another phone → it's logged out within a minute.
