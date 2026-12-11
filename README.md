# horizons-lite

**Lua & LÖVE development studio, in a single HTML file.**

horizons-lite takes [CodeLove](https://github.com/joa-no/CodeLove)'s philosophy — *a code-first, native Lua + LÖVE environment for phones, no build servers* — and makes it run anywhere a browser runs: Android, iOS, desktop, offline. It is **not a fork**; it is a new project that vendors the LÖVE 11.5 and CodeLove sources for study/reference and implements the studio experience on web standards:

- a real **Lua 5.3 VM** (Fengari) — not a toy interpreter,
- a **working preview** implementing the core LÖVE 2D API on a canvas,
- a **code editor** with LÖVE autocomplete, symbol keys for touch screens,
- a **virtual project filesystem** (`main.lua`, `conf.lua`, folders) with `.love` export,
- a **console + debug + inspect** dock,
- an **AI assistant** (BYOK — bring your own key) with Talk and Build modes, Gemini/GLM/OpenRouter/Groq/Ollama/LM Studio providers, and a "full access" agent mode that writes files and runs the game,
- a **full in-app guide** (F1) with a searchable LÖVE API reference — written for people who have never used LÖVE.

> The original CodeLove is a demo/prototype of what native Android Lua development could be. horizons-lite is the web-native realization of that idea.

## Quick start

Open `app/index.html` (in `download/` it is the standalone `horizons-lite/index.html`). That's it — everything is inline, no build, no install, works offline.

Write your game:

```lua
function love.load()   -- runs once
  x = 400
end

function love.update(dt)   -- runs every frame
  x = x + 200 * dt         -- dt = seconds since last frame
end

function love.draw()       -- draw here
  love.graphics.circle("fill", x, 300, 30)
end
```

Press **Run** (Ctrl+Enter). Press **F1** for the full guide.

## Repository layout

```
app/
  index.html          the single-file studio (assembled; also in download/)
  src/                the 9 source parts it is assembled from
  vendor/             fengari-web.js (MIT) — the Lua 5.3 runtime
vendor/
  love2d/            LÖVE 11.5 upstream source (reference; zlib license)
  codelove/          CodeLove upstream source (GPL-3.0; study reference)
docs/
  ENGINE_MANUAL.md    the full engine-level manual (also delivered as PDF)
  GETTING_STARTED.md
  AI_BYOK.md
  ARCHITECTURE.md
samples/              ready-to-run projects (pong, clicker, shooter, platformer)
tools/
  serve.sh           local static server for development
```

## What is implemented vs. real LÖVE

| Area | Status |
| --- | --- |
| `love.load/update/draw` | full |
| keyboard / mouse / touch / wheel callbacks | full (mouse+touch unified like Android) |
| `love.graphics` 2D shapes, text, transforms, canvas sizes | full (2D canvas backend) |
| `love.filesystem` | full — backed by the virtual project FS (localStorage) |
| images (`newImage`/`draw`) | full for uploaded assets (base64) |
| audio | `<audio>` playback for uploaded assets, stubbed otherwise |
| `love.math`, `love.timer`, `love.system`, `love.window`, `love.event.quit` | implemented |
| physics / threads / shaders / video | stubbed or omitted (documented) |
| `.love` export | yes (STORE zip; runs on desktop LÖVE 11.5) |

Everything the preview supports is also documented in the in-app API reference (F1 → API reference tab).

## AI BYOK

Providers: **Gemini** (free tier models), **Z.ai GLM** (glm-4-flash family), **OpenRouter** (`:free` models), **Groq** (free tier), **Ollama** + **LM Studio** (local, offline, free), and any custom OpenAI-compatible endpoint. Keys are stored **only in your browser's localStorage** and sent only to the provider you choose. See `docs/AI_BYOK.md`.

**Talk mode** answers questions with real LÖVE code. **Build mode** is an agent: it reads your project, emits `-- FILE:` blocks, and (with full-access enabled) writes the files and starts the game itself.

## Licenses & attribution

- horizons-lite studio code: **GPL-3.0** (same spirit as CodeLove, whose idea it continues).
- `app/vendor/fengari-web.js`: MIT © fengari.io.
- `vendor/love2d/`: LÖVE is © 2006–2026 LÖVE Devs, **zlib license** (vendored unmodified for reference).
- `vendor/codelove/`: CodeLove © joa-no, **GPL-3.0** (vendored unmodified for reference/attribu­tion).
- Defold (defold/defold) was used as a design reference for editor/runtime separation and asset handling; no Defold code is included (its license and scale do not fit a single-file app).
- Not affiliated with or endorsed by the LÖVE project, CodeLove, or Defold.

See `LICENSE`, `ATTRIBUTIONS.md`.

## Docs

- `docs/GETTING_STARTED.md` — from zero to a running game in 10 minutes.
- `docs/ENGINE_MANUAL.md` — the full engine-level manual (callbacks, modules, filesystem, math, patterns, debugging, porting notes). Also delivered as a PDF.
- `docs/AI_BYOK.md` — AI providers, modes, security notes.
- `docs/ARCHITECTURE.md` — how the single file is assembled and how the runtime maps LÖVE → canvas.
