-- lib/horizons/input.lua — action-based input over LÖVE events.
-- Keyboard polls the bindings; pointer/touch events are broadcast to the
-- scene root as :on_pointer_down/... so both phone and desktop work.

local input = {
	bindings = {},
	pressed_this_frame = {},
	released_this_frame = {},
}

function input.load()
	local chunk = love.filesystem.read("input/input_bindings.lua")
	assert(chunk, "missing input/input_bindings.lua")
	local fn = (loadstring or load)(chunk)
	assert(fn, "input bindings failed to compile")
	input.bindings = assert(fn())
end

function input.is_down(action)
	local b = input.bindings[action]
	if not b or not b.keys then return false end
	for _, key in ipairs(b.keys) do
		if love.keyboard.isDown(key) then return true end
	end
	return false
end

function input.pressed(action)
	return input.pressed_this_frame[action] == true
end

function input.released(action)
	return input.released_this_frame[action] == true
end

-- Called from hz.keypressed/released: record which actions this key belongs to.
function input._key(key, is_down)
	for action, b in pairs(input.bindings) do
		if b.keys then
			for _, k in ipairs(b.keys) do
				if k == key then
					input._flag(action, is_down)
				end
			end
		end
	end
end

function input._flag(action, is_down)
	if is_down then
		input.pressed_this_frame[action] = true
	else
		input.released_this_frame[action] = true
	end
end

-- end of frame bookkeeping
function input._end_frame()
	input.pressed_this_frame = {}
	input.released_this_frame = {}
end

-- Pointer/touch events (screen coordinates; camera conversion is the
-- receiver's job via camera:to_world).
function input._pointer_down(x, y, istouch, scene_root)
	if scene_root and scene_root.on_pointer_down then scene_root:on_pointer_down(x, y, istouch) end
end

function input._pointer_up(x, y, istouch, scene_root)
	if scene_root and scene_root.on_pointer_up then scene_root:on_pointer_up(x, y, istouch) end
end

function input._pointer_move(x, y, dx, dy, istouch, scene_root)
	if scene_root and scene_root.on_pointer_move then scene_root:on_pointer_move(x, y, dx, dy, istouch) end
end

return input
