-- lib/horizons/init.lua — framework entry point (require("lib.horizons")).
-- boot() wires LÖVE callbacks to the scene tree, loads items/input/config,
-- and enters the start scene. See docs or the AI assistant for the API map.

local util = require("lib.horizons.util")
local Node = require("lib.horizons.node")
local scene = require("lib.horizons.scene")
local camera_mod = require("lib.horizons.camera")
local input = require("lib.horizons.input")
local items = require("lib.horizons.items")
local inventory = require("lib.horizons.inventory")
local world_mod = require("lib.horizons.world")
local render = require("lib.horizons.render")
local save = require("lib.horizons.save")

local hz = {
	util = util,
	Node = Node,
	scenes = scene,
	Camera = camera_mod,
	input = input,
	items = items,
	Inventory = inventory,
	world = nil,      -- set by boot(): the active world instance
	render = render,
	save = save,
	cfg = {},         -- data/config/balance.lua values
	opts = {},
	_version = "0.1.0",
}

-- ---------------------------------------------------------------- boot
function hz.boot(opts)
	hz.opts = opts or {}

	-- balance/config (data/config/balance.lua)
	local cfg_src = love.filesystem.read("data/config/balance.lua")
	if cfg_src then
		local cfg_fn = assert((loadstring or load)(cfg_src, "@data/config/balance.lua"))
		hz.cfg = cfg_fn() or {}
	end

	items.load_all()
	input.load()

	-- load every scene module so they can register themselves
	local names = love.filesystem.getDirectoryItems("game/scenes")
	table.sort(names)
	for _, name in ipairs(names) do
		if name:sub(-4) == ".lua" then
			local path = "game/scenes/" .. name
			local src = love.filesystem.read(path)
			local fn, err = (loadstring or load)(src, "@" .. path)
			if fn then
				local ok, result = pcall(fn, hz)
				if not ok then
					print("[horizons] scene failed: " .. path .. " — " .. tostring(result))
				end
			else
				print("[horizons] scene compile error: " .. path .. " — " .. tostring(err))
			end
		end
	end

	local start = hz.opts.start or "game.scenes.world"
	print("[horizons] v" .. hz._version .. " — boot, seed " .. tostring(hz.opts.seed))
	scene.switch_to(start)

	if hz.opts.autosave == nil then hz.opts.autosave = true end
	hz._autosave_t = 0
end

-- ---------------------------------------------------------------- frame
function hz.update(dt)
	scene.update(dt)
	if hz.opts.autosave and scene.current_name() ~= nil then
		hz._autosave_t = hz._autosave_t + dt
		local interval = hz.cfg.autosave_every or 20
		if hz._autosave_t >= interval then
			hz._autosave_t = 0
			local root = scene.current and scene.current.root
			if root and root.snapshot then
				save.write(root:snapshot())
			end
		end
	end
	input._end_frame()
end

function hz.draw()
	scene.draw()
end

-- ---------------------------------------------------------------- input routing
function hz.keypressed(key, scancode, isrepeat)
	input._key(key, true)
	local root = scene.current and scene.current.root
	if root and root.on_key then root:on_key(key, scancode, isrepeat) end
end

function hz.keyreleased(key, scancode)
	input._key(key, false)
	local root = scene.current and scene.current.root
	if root and root.on_key_up then root:on_key_up(key, scancode) end
end

function hz.pointer_down(x, y, istouch)
	local root = scene.current and scene.current.root
	input._pointer_down(x, y, istouch, root)
end

function hz.pointer_up(x, y, istouch)
	local root = scene.current and scene.current.root
	input._pointer_up(x, y, istouch, root)
end

function hz.pointer_move(x, y, dx, dy, istouch)
	local root = scene.current and scene.current.root
	input._pointer_move(x, y, dx, dy, istouch, root)
end

-- touch events are folded into the same pointer pipeline (Android-first)
function hz.touch_down(id, x, y) hz.pointer_down(x, y, true) end
function hz.touch_up(id, x, y) hz.pointer_up(x, y, true) end
function hz.touch_move(id, x, y, dx, dy) hz.pointer_move(x, y, dx, dy, true) end

-- ---------------------------------------------------------------- helpers
function hz.make_world(opts)
	opts = opts or {}
	return world_mod.new({
		seed = opts.seed or hz.opts.seed or 1337,
		tile_size = opts.tile_size or (hz.cfg.tile_size or 32),
		chunk_size = opts.chunk_size or (hz.cfg.chunk_size or 16),
		load_radius = opts.load_radius or (hz.cfg.load_radius or 2),
		day_length = opts.day_length or (hz.cfg.day_length or 240),
	})
end

return hz
