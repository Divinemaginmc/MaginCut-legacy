# MAGIN X Cloudflare helper

A small **free** Cloudflare Worker that you run on your own Cloudflare account. MAGIN X connects to it as a plugin
(Plugins → **Cloudflare helper**). Free plan limits: 100,000 requests a day, which is far more than one person uses.

What it gives the AI:

| Tool | What it does |
|---|---|
| `fetch_page` | Reads a web page from Cloudflare's network (helps when a site blocks phones or MAGIN X's own fetch) |
| `http_request` | Any HTTP request with your own headers and body (webhooks, APIs) |
| `kv_get` / `kv_put` / `kv_list` / `kv_delete` | Notes that live in your Cloudflare KV storage |
| `telegram_send_file` / `telegram_get_file` | Free file storage in your own private Telegram channel (up to 50 MB a file) |
| `telegram_send_message` | Messages you on Telegram (reminders, "your build finished") |
| `schedule_ping` / `list_pings` | Visits addresses every 6 hours, e.g. to stop a free Supabase project from pausing |

It also has plain endpoints for the Storage Pool: `PUT /tg/files?name=…` and `GET /tg/files/<file_id>`.

## Set it up (about 3 minutes)

1. **Deploy.** Either:
   - Click **Deploy to Cloudflare**: `https://deploy.workers.cloudflare.com/?url=https://github.com/Divinemaginmc/Absolution-/tree/main/cloudflare-helper`
     (sign up for free if asked). The KV storage is created for you.
   - Or on a computer: `cd cloudflare-helper && npx wrangler deploy`.
2. **Set the key.** In the Cloudflare dashboard go to **Workers & Pages → maginx-helper → Settings → Variables and secrets → Add**.
   Choose type **Secret**, name `MX_KEY`, and a value of 20+ random characters. Save the value; you need it in step 4.
3. **Telegram (optional).**
   1. Create a bot with [@BotFather](https://t.me/BotFather) (`/newbot`) and copy its token.
   2. Make a **private channel** and add the bot as an admin.
   3. Post anything in the channel, then open `https://api.telegram.org/bot<TOKEN>/getUpdates` and copy the `chat.id`
      (it looks like `-1001234567890`).
   4. Add the secrets `TG_BOT_TOKEN` and `TG_CHAT_ID`.
4. **Connect MAGIN X.** Open Plugins → **Cloudflare helper** → Install.
   - Worker address: `https://maginx-helper.<your-subdomain>.workers.dev`
   - Helper key: your `MX_KEY`

Check it: opening the worker address in a browser shows `{"ok":true,…,"features":{…}}`, with each feature switched on
or off. It never shows your secrets.

## Safety

- Every request except the status page needs your key. If `MX_KEY` is missing or shorter than 20 characters, the
  worker refuses to run at all.
- `fetch_page` and `http_request` refuse private network addresses.
- Your files and notes stay in **your** Cloudflare and Telegram accounts. MAGIN X's owner never sees them.

## Test offline

`node tools/cloudflare_helper_test.mjs` runs every tool against fake Telegram, KV and web servers.
