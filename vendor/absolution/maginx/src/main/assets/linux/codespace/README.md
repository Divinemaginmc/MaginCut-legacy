# MAGIN X Linux

This private repository was created by the MAGIN X app. It holds the setup for **your own** GitHub Codespace, a small
Linux computer in the cloud that MAGIN X uses to run commands, `npx` / `pip` tools and app previews for you.

- It runs on **your** GitHub account's free Codespaces hours (120 core hours a month = about 60 hours on this 2-core
  machine). Without a payment method GitHub simply stops it when the hours are used up; you are never charged.
- MAGIN X starts it when needed and stops it when you tap Stop (GitHub also stops it after 30 idle minutes).
- Files the AI makes live in `work/` (not committed).
- `.maginx/config.json` holds the private key MAGIN X uses to talk to the bridge. Keep this repository **private**.

To remove everything: delete the codespace at https://github.com/codespaces and then delete this repository.
