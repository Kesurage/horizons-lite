# AI BYOK — bring your own key

horizons-lite's AI is **BYOK**: you paste your own API key, it is stored **only in your browser's localStorage**, and requests go directly from your browser to the provider — nothing passes through any horizons-lite server (there is none).

## Providers

| Provider | Free? | Models (suggestions) | Where to get a key |
| --- | --- | --- | --- |
| Google Gemini | free tier, rate-limited | `gemini-2.0-flash`, `gemini-2.0-flash-lite`, `gemini-1.5-flash(-8b)` | aistudio.google.com → Get API key |
| Z.ai GLM | free-ish tiers | `glm-4.5-flash`, `glm-4-flash`, `glm-4-flashx`, `glm-4.5-air` | BigModel open platform (api.z.ai) |
| OpenRouter | `:free` models cost nothing | `meta-llama/llama-3.3-70b-instruct:free`, `deepseek/deepseek-chat-v3.1:free`, `qwen/qwen-2.5-72b-instruct:free`, `google/gemini-2.0-flash-exp:free` | openrouter.ai |
| Groq | generous free tier | `llama-3.3-70b-versatile`, `llama-3.1-8b-instant` | console.groq.com |
| Ollama | free, **offline** | any local model (`qwen2.5:7b`, `llama3.2:3b`, …) | run Ollama locally (Termux works on Android) |
| LM Studio | free, **offline** | server model | LM Studio local server on port 1234 |
| Custom | — | any OpenAI-compatible `/chat/completions` | you set base URL |

**Multi-model:** switch provider/model per conversation, or type any custom model id in the Model box. The **online/offline dot** (top right) tells you whether remote providers can be reached — offline, the local Ollama/LM Studio providers still work.

## Modes

- **Talk** — Q&A about LÖVE/Lua/your project. It sees your `main.lua` when your question mentions it. Answers use real LÖVE API code.
- **Build** — the agent. It receives your current project state and a system prompt that restricts it to the preview-supported API, and replies with `-- FILE: path` code blocks. You review them, then either:
  - press **Apply patch** — files are written into the project and the game Runs, or
  - enable **Full access** ("lethal mode") — patches are applied and the game runs automatically, no confirmation. The agent can then create/overwrite project files freely while you chat. Only enable this when you're okay with the project being rewritten.

## Security notes

- Keys are stored in `localStorage` on your device only; "Wipe all local data" (Settings → Storage) removes them.
- Requests are sent from the page directly to the provider over HTTPS; the page has no analytics, no server component.
- Full access lets an AI modify your project. It cannot touch anything outside the browser sandbox (no disk, no OS). Still: export your project before big Build sessions.
- Never paste keys into a browser profile you don't control.

## Why not a built-in key?

Cost, privacy, and honesty: your key, your limits, your logs. The app works 100% without AI — it's an editor, runtime, and manual first.
