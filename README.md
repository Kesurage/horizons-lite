# horizons-lite

**A native Lua & LÖVE game studio for Android — CodeLove's next chapter, built for one open-world game.**

horizons-lite takes the CodeLove 1.3.0 source (which we co-created) as its foundation and grows it into the engine we need: the same code-first Android studio you know — editor, runtime, console, exporter — plus a **game framework** (Defold-style project layout, Godot-style nodes) and a **BYOK AI assistant** (DeepSeek / Gemini / GLM / OpenRouter / Ollama) that can build files for you.

> Base: CodeLove by joa-no (GPL-3.0), used with permission as a continuation of our own work.
> Runs LÖVE 11.5 (zlib) via the love-android native runtime. Not affiliated with the LÖVE project or Defold.

## What horizons-lite adds on top of CodeLove

| Feature | What it does |
| --- | --- |
| **Horizons game framework** (`lib/horizons`) | Godot-style node tree, Defold-style scenes + project layout, chunked infinite world, camera, items, inventory, input map, save system — Lua on LÖVE |
| **Starter open-world game** | Don't-Starve-like top-down: harvest trees/rocks/bushes, item drops, hotbar inventory, eating, day/night, autosave — ready to extend |
| **Typed file creation** | + → "New game file (choose type)" → Entity / Scene / World layer / Item / UI / Config / Script — lands in the right folder with runnable boilerplate |
| **New Horizons game project** | + → one tap writes the whole structured template into your project folder |
| **AI assistant (BYOK)** | Talk mode (LÖVE/framework expert) and Build mode (agent that writes `-- FILE:` blocks and applies them into your project; "full access" applies + opens automatically) |
| **Local model support** | Ollama / LM Studio endpoints (cleartext enabled for localhost) — AI offline, free |

Everything CodeLove had stays: Lua syntax editor (Sora), SAF project folders, in-game console, `.love` import/export, offline per-game APK/AAB export, themes, languages (EN/PT/ES).

## Repository layout

```
app/                     the Android app (CodeLove base + horizons additions)
  src/normal/java/…/     editor: Workspace, HorizonsTemplates, HorizonsAi, …
  src/main/cpp/          LÖVE native runtime (love + megasource submodules)
  src/normal/assets/horizons-template/   the game template (framework + starter game)
docs/
  HORIZONS_FRAMEWORK.md  the framework API guide (what the AI also knows)
  ENGINE_MANUAL.md       LÖVE-from-zero manual (+ PDF)
  codelove-upstream/     archived upstream docs
webapp/                  companion single-file web IDE (browser testing of Lua code)
tools/                   build & validation scripts (from upstream, extended)
signing/                 release keystore (personal project key — see docs/RELEASE.md)
vendor/love2d/           reference source snapshot (LÖVE 11.5 tag)
submodules               love + megasource at the CodeLove 1.3.0 pins
```

## Building the APK

CI builds it on every push to `main` (GitHub Actions → artifact `horizons-lite-apk`) and attaches signed APKs to `v*` tag releases. Locally:

```bash
git clone --recurse-submodules https://github.com/Kesurage/horizons-lite
cd horizons-lite
export CODELOVE_RELEASE_STORE_FILE=$PWD/signing/horizons-release.jks
export CODELOVE_RELEASE_STORE_PASSWORD=horizonslite2026
export CODELOVE_RELEASE_KEY_ALIAS=horizons
export CODELOVE_RELEASE_KEY_PASSWORD=horizonslite2026
bash ./gradlew assembleNormalRecordRelease
# → app/build/outputs/apk/normalRecord/release/app-normal-record-release.apk
```

Requirements: JDK 17, Android SDK platform 37, NDK 27.3.13750724, CMake + Ninja. See `docs/codelove-upstream/rebuild-and-relink.md` for the native runtime details.

## The game this engine is built for

Open-world top-down (galaxy-scale ambitions, chunked streaming), Minecraft-ish survival loop, world items, Don't Starve Together vibe. The template in `app/src/normal/assets/horizons-template/` is the starting skeleton: chunk generation rules in `game/world/biomes.lua`, entities as nodes in `game/entities/`, items as data in `data/items/`, balance in `data/config/balance.lua`. Extend it — or open the AI assistant, switch to Build, and describe what you want.

## License

GPL-3.0 (see LICENSE) — inherited from CodeLove. Third-party: LÖVE (zlib), Sora Editor (LGPL, upstream AAR), Fengari (MIT, webapp only), BouncyCastle/apksig (their licenses), full notices in-app. See ATTRIBUTIONS.md and LICENSE.codelove.
