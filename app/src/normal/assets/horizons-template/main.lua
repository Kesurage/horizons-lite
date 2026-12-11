-- main.lua — Horizons-Lite entry point
-- The engine (LÖVE) calls these hooks ~60x/second; everything else lives
-- in the scene tree. See lib/horizons/ for the framework.

local hz = require("lib.horizons")

function love.load()
	hz.boot({
		start = "game.scenes.world",  -- scene to enter at startup
		seed = 1337,                  -- world seed (change for a new world)
		title = "Horizons",
	})
end

function love.update(dt)
	hz.update(dt)
end

function love.draw()
	hz.draw()
end

-- input is translated through input/input_bindings.lua actions
function love.keypressed(key, scancode, isrepeat)
	hz.keypressed(key, scancode, isrepeat)
end

function love.keyreleased(key, scancode)
	hz.keyreleased(key, scancode)
end

function love.mousepressed(x, y, button, istouch, presses)
	hz.pointer_down(x, y, istouch)
end

function love.mousereleased(x, y, button, istouch, presses)
	hz.pointer_up(x, y, istouch)
end

function love.mousemoved(x, y, dx, dy, istouch)
	hz.pointer_move(x, y, dx, dy, istouch)
end

function love.touchpressed(id, x, y, dx, dy, pressure)
	hz.touch_down(id, x, y)
end

function love.touchreleased(id, x, y, dx, dy, pressure)
	hz.touch_up(id, x, y)
end

function love.touchmoved(id, x, y, dx, dy, pressure)
	hz.touch_move(id, x, y, dx, dy)
end

-- On a Lua error: print the full trace (shows in the Horizons console)
-- and show a readable message instead of crashing silently.
function love.errorhandler(message)
	print("=== ERROR ===")
	print(message)
	print(debug.traceback("", 2))
	return function()
		love.graphics.setColor(35, 30, 50)
		love.graphics.rectangle("fill", 0, 0,
			love.graphics.getWidth(), love.graphics.getHeight())
		love.graphics.setColor(240, 240, 255)
		love.graphics.print("Something went wrong — see the console panel.", 24, 24)
		love.graphics.print(tostring(message):gsub("%s+", " "):sub(1, 60), 24, 44)
		love.graphics.print("Press any key to continue.", 24, 64)
	end
end
