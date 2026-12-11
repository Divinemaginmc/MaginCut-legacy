# Magin Cut

**Magin Cut** is an open-source, vertical-first video editor built for **9:16** edits on Android—especially modest phones with **4 GB of RAM**. Most mobile editors either lock basic exports behind subscriptions, stamp watermarks on finished clips, or bury simple cuts under cluttered menus. Most desktop editors assume a keyboard, a mouse, and gigabytes of spare memory. Magin Cut aims for the gap in between: thumb-friendly controls, predictable exports, and zero paywalls.

Instead of inventing a media engine from scratch, Magin Cut builds on proven parts. Timeline handling, effects, transitions, and title presets are organized around a clean asset pack rather than scattered across interface files. Every new project starts at **1080×1920** so framing, safe zones, and pacing make sense from frame one instead of feeling like a cropped widescreen sequence.

## What Makes It Different

- **Built for tight memory:** Heavy optional models stay out of the base app so trimming, layering effects, and exporting do not choke a 4 GB device.
- **Structured edits over lock-in:** Reusable presets expose clean parameters, making it easy to drive cuts, effect IDs, and text timing from a plain JSON edit plan.
- **No API keys required:** Automation hooks work with pasted plans rather than forcing paid keys or background accounts into the app.
- **Cloud-compiled APKs:** Builds run through GitHub Actions so changes can be tested on a real phone without compiling locally.

## How the Repo Is Organized

Magin Cut keeps active app code separate from reference material. Incoming pieces from `Absolution-` and `Concat` live in isolated staging folders until their presets, shaders, or schemas are verified. Unused code gets pruned early so the project stays readable for both humans and coding agents.

## Project Status

Magin Cut is in active early setup: locking down a reliable Android APK build first, then trimming defaults, harvesting assets, and shaping the mobile timeline.

## License & Attribution

Magin Cut incorporates components from **Concat** and follows **AGPL-3.0** requirements. Copyright notices, license text, and source availability stay intact as the project grows.
