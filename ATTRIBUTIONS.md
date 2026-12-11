# Attribution & Licenses

horizons-lite is a new project (not a fork) that continues the idea of CodeLove and vendors upstream sources for reference.

| Component | Author | License | Where |
| --- | --- | --- | --- |
| horizons-lite studio code | horizons-lite contributors | GPL-3.0 (this repo's `LICENSE`) | `app/src/*` |
| Fengari (Lua 5.3 VM in JS) | fengari.io | MIT | `app/vendor/fengari-web.js` |
| LÖVE (love2d) 11.5 source | LÖVE Devs (love2d.org) | zlib | `vendor/love2d/` |
| CodeLove source | joa-no (github.com/joa-no/CodeLove) | GPL-3.0 (editor/tooling) | `vendor/codelove/` |
| Defold | Defold Foundation (defold.com) | (reference only — no code included) | — |

Notes:

- `vendor/love2d` and `vendor/codelove` are vendored **unmodified** from their upstream repositories (love2d 11.5 tag; CodeLove `main` at commit 610587b, "Document published 1.3.0 release and final build provenance"). Their own license files are retained in place.
- horizons-lite's own code is GPL-3.0 to match CodeLove's spirit and licensing: the studio code and the vendored GPL work can be distributed together.
- horizons-lite is not affiliated with or endorsed by the LÖVE project, CodeLove, or the Defold Foundation.
