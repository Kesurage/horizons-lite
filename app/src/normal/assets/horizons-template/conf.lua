-- conf.lua — window & engine configuration (read before main.lua loads)
-- Defold has game.project; in LÖVE this file plays that role.

function love.conf(t)
	t.window.title = "Horizons"
	t.window.width = 1280
	t.window.height = 720
	t.window.resizable = true
	t.window.vsync = 1

	-- save data (world changes, inventory) lives under this identity
	t.identity = "horizons-save"
	t.console = false -- Horizons routes print() to the app console already
	t.accelerometerjoystick = false
	t.gammacorrect = false
end
