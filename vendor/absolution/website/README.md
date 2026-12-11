# ABSOLUTE MAGIN — Landing Website

The official marketing site for **Absolute Magin**, built from the `Manux` repository.

## What it is

A single-page, dependency-free static site (plain HTML/CSS/JS — no build step) that
presents the whole Absolute Magin collection:

- **Hero** — neon-anime branding with the owner's anime artwork and the ABSOLUTE MAGIN logo.
- **Features** — memory vault, Arcade (16,000+ HTML5 games), cinema trailer, Magin AI,
  mini player & PiP, lounge & mesh chat.
- **Apps** — every app in the repository: the flagship Android app, the Arcade, the
  Cinema Trailer, the Web App (`public/`), and the Owner Dashboard (`dashboard/`).
- **Videos & Trailer** — the real-time Three.js anime battle trailer (`app/src/main/assets/trailer`,
  copied to `website/trailer` with its `three.min.js` / `voxkit.js` deps) played in an
  iframe. It loads on first click so Web Audio is unlocked by the user gesture.
- **Screenshots** — owner-provided captures with a lightbox.
- **More Ideas** — roadmap ideas for the project.
- **Download** — deep links to the GitHub Releases page for the auto-built APK.

## Structure

```
website/
├── index.html          # the landing page
├── css/styles.css      # dark neon-anime theme (Nexus palette from the app)
├── js/main.js          # nav, scroll reveals, count-up, trailer, lightbox
├── assets/
│   ├── hero.jpg        # owner's anime picture
│   └── shots/          # owner-provided screenshots
├── trailer/            # the app's real-time anime trailer (iframe source)
├── mobs3d/three.min.js # trailer dependency
├── shared/voxkit.js    # trailer dependency
└── vercel.json         # deploy config (static)
```

## Run locally

```bash
cd website
python3 -m http.server 8080
# open http://localhost:8080
```

## Deploy

Static — deploy the `website/` directory to any static host (Vercel, Netlify, GitHub
Pages). `vercel.json` is included for Vercel out of the box.

## Notes

- The logo is a pure inline SVG (hexagon + "M" crest) so it scales crisply everywhere.
- All content links back to the repository (`jevibeapexer/Manux`) and its releases.
