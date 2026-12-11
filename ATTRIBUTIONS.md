# Attribution & Licenses

horizons-lite is a continuation of CodeLove (same authors' permission, GPL-3.0), built on the love-android runtime.

| Component | Author | License | Where |
| --- | --- | --- | --- |
| horizons-lite studio + horizons framework | Kesurage & CodeLove authors | GPL-3.0 (this repo's `LICENSE`) | `app/` |
| CodeLove 1.3.0 base | joa-no (github.com/joa-no/CodeLove) | GPL-3.0 (editor/tooling) | the whole `app/` tree derives from it; upstream docs in `docs/codelove-upstream/` |
| LÖVE runtime | LÖVE Devs (love2d.org) | zlib | submodule `app/src/main/cpp/love` @ 792690b |
| megasource (SDL & co) | love2d Devs | zlib/IJG etc. | submodule `app/src/main/cpp/megasource` @ 5118c13 |
| Sora Editor | rosemoe | LGPL-2.1 | Maven `io.github.rosemoe:editor:0.24.7` |
| BouncyCastle | Bouncy Castle | MIT-style | Maven, export signing |
| apksig | Android/AOSP | Apache-2.0 | Maven, export signing |
| Fengari (Lua 5.3 in JS) | fengari.io | MIT | `webapp/vendor/fengari-web.js` (companion web IDE only) |
| love2d 11.5 snapshot | LÖVE Devs | zlib | `vendor/love2d/` (reference) |
| Defold | Defold Foundation | its own license | reference only — no code included |

Notes:

- CodeLove's own license files ship at the repo root: `LICENSE.codelove`, `LICENSE-runtime.txt`, `license.txt`, `LICENSING.md`, `TERMS.md`.
- The runtime source notice (`META-INF/CODELOVE-SOURCE.txt`) written by `tools/write_source_revision.py` intentionally keeps pointing at the upstream CodeLove commit — provenance stays honest.
- horizons-lite is not affiliated with or endorsed by the LÖVE project, CodeLove, or the Defold Foundation. Defold is used as a design reference (project layout, editor/runtime separation); no Defold code is included.
