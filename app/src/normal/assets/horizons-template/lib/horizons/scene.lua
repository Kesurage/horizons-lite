-- lib/horizons/scene.lua — Defold-collection-style scene registry.
-- A "scene" is one screen (title, world, gameover...). Define scenes in
-- game/scenes/*.lua with hz.scenes.define("name", builder) and switch with
-- hz.scenes.goto("name"). The builder returns the root Node.

local Node = require("lib.horizons.node")

local scene = {
	registry = {},
	current = nil,   -- { name =, root = }
	switching = nil, -- { name =, args = } applied at next update
}

function scene.define(name, builder)
	assert(type(builder) == "function", "scene builder must be a function")
	scene.registry[name] = builder
end

-- Request a scene switch (applied between frames so a scene can switch
-- from inside its own update safely). Renamed from "goto" (5.2+ keyword).
function scene.switch_to(name, ...)
	assert(scene.registry[name], "unknown scene: " .. tostring(name))
	scene.switching = { name = name, args = { ... } }
end

function scene.current_name()
	return scene.current and scene.current.name or nil
end

-- Lua 5.1 (LuaJIT) has global unpack; 5.3 has table.unpack.
local function unpack_args(t)
	return (table.unpack or unpack)(t)
end

function scene.apply_switch()
	if not scene.switching then return end
	local request = scene.switching
	scene.switching = nil
	if scene.current and scene.current.root.exit_tree then
		scene.current.root:exit_tree()
	end
	scene.current = nil
	pcall(collectgarbage, "collect")  -- Fengari (web preview) lacks lua_gc; ignore if unsupported

	local builder = scene.registry[request.name]
	local node = builder(unpack_args(request.args))
	assert(getmetatable(node) ~= nil, "scene builder must return a Node")
	scene.current = { name = request.name, root = node }
	if node._enter_tree then node:_enter_tree() end
	if node._ready then node:_ready() end
	print("[horizons] scene -> " .. request.name)
end

-- wired by lib/horizons/init.lua each frame
function scene.update(dt)
	scene.apply_switch()
	if scene.current then
		scene.current.root:_process(dt)
	end
end

function scene.draw()
	if scene.current then
		scene.current.root:_draw()
	end
end

return scene
