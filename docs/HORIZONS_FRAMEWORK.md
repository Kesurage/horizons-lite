# The horizons framework — API guide

The framework lives in your project at `lib/horizons/` and gives LÖVE a
Godot-style scene tree with a Defold-style project layout. This is the same
reference the built-in AI assistant knows.

## Project layout (created by "+ → New Horizons game project")

```
main.lua                  entry: calls hz.boot / hz.update / hz.draw / input hooks
conf.lua                  window + save identity (Defold's game.project role in LÖVE)
game.project              human-readable manifest
game/
  scenes/                 one file per screen (world, menu, …)
  entities/               world objects — Godot-style nodes (player, tree, rock…)
  world/biomes.lua        chunk generation rules per biome
  ui/                     HUD / menus (screen-space nodes)
data/
  items/*.lua             item definitions, auto-registered at boot
  config/balance.lua      all tunable numbers
lib/horizons/             THE FRAMEWORK (do not edit to extend — compose instead)
input/input_bindings.lua  action → keys map
```

## Node (Godot-style) — `hz.Node`

```lua
local E = setmetatable({}, { __index = hz.Node })
E.__index = E
function E.new(x, y)
  local self = hz.Node.new("myentity")
  setmetatable(self, E)
  self.x, self.y = x, y
  return self
end
function E:init()  end            -- entering the tree (children first)
function E:process(dt)  end       -- every frame, before draw
function E:draw()  end            -- every frame
function E:on_key(key)  end       -- raw key (root usually)
function E:on_pointer_down(x, y, istouch)  end
node:add(child)  node:remove(child)  node:kill()  node:find("name")
```

The root node returned by a scene builder owns everything; the world scene
also keeps `world`, `camera`, `player`, `inventory`, `joy`, `hud` on it.

## Scenes — Defold-collection style

```lua
-- game/scenes/menu.lua
local hz = require("lib.horizons")
hz.scenes.define("game.scenes.menu", function()
  local root = hz.Node.new("menu_root")
  function root:on_key(key)
    if key == "space" then hz.scenes.switch_to("game.scenes.world") end
  end
  function root:draw() love.graphics.print("menu", 20, 20) end
  return root
end)
```
Register in the file, switch with `hz.scenes.switch_to(name)` (applied between
frames; safe from inside process).

## World — chunked, endless, deterministic

```lua
world = hz.make_world{ seed = 1337 }
world:update(player.x, player.y)   -- streams chunks; fires on_spawn/on_despawn
world:tile_at(wx, wy)              -- "grass" | "water" | …
world:is_blocked(wx, wy)           -- water blocks movement
world:mark_harvested(key)          -- persists in overrides (and saves)
world.day_time / world.day_count
```
Biomes (`game/world/biomes.lua`) pick tiles by weight and scatter entities:

```lua
forest = {
  tiles = { { id = "grass_dark", weight = 8 }, { id = "grass", weight = 4 } },
  scatter = { { entity = "tree", chance = 0.11 } },
}
```
A biome is chosen per region by large-scale noise — add a table, get a biome.
Tiles available: `grass, grass_dark, flowers, dirt, sand, water` (colors in
`lib/horizons/render.lua`).

## Entities & streaming

The scene maps `spawn.entity` → class and adds it to the tree. Your entity
receives `spawn_key` — call `world:mark_harvested(key)` when consumed, so it
stays gone after reload. Dropped items: `root:spawn_drop(x, y, item_id, n)`
creates a pickup that flies to the inventory when walked over.

## Items & inventory

```lua
-- data/items/gem.lua
return { id = "gem", name = "Gem", stack = 20, color = {190,120,200}, food = 10 }
```
`hz.items.get(id)` · inventory: `add(id,n)` (respects stacks, returns added),
`consume_selected(n)`, `selected_item()`, `select(i)`, hotbar keys `1–8`.

## Input (Defold-style action map)

Bind in `input/input_bindings.lua` (`move_up`, `action`, `eat`, `run`,
`slot_1..8`, or your own), then: `hz.input.is_down("move_left")` (held) and
`hz.input.pressed("action")` (this frame). Touch arrives through
`on_pointer_*` — the template's joystick handles the right half of the screen.

## Camera, rendering, save

```lua
camera:follow(target, dt)   camera:apply() … camera:unset()   camera:to_world(sx, sy)
camera:shake(power, time)
hz.render.draw_tile / draw_chunk(chunk, world, painter) / draw_ambient(t,w,h) / draw_shadow(x,y,r)
hz.save.write{ world=…, inventory=…, player=… } / hz.save.read() / hz.save.clear()
```
Autosave runs every `autosave_every` seconds (balance.lua) when the root has
`:snapshot()`.

## Utility — `hz.util`

`hash01(x,y,seed)` deterministic scatter hash · `noise01(x,y,seed)` smooth
value noise · `clamp/lerp/distance/move_toward` · `serialize/deserialize`
safe table text (used by saves).

## Style rules (keep the game portable)

- Lua 5.1-compatible (LuaJIT): no `goto`, no `//`, no `bit32`.
- Colors 0–255; alpha as 0–1 float when set.
- Angles radians. Multiply movement by `dt`.
- Draw only in `draw()`, mutate state only in `process()`.
- Images/audio only via uploaded assets; physics is a stub.
