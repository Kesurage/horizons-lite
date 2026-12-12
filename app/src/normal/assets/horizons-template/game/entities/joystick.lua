-- game/entities/joystick.lua — on-screen virtual joystick (right half).
-- Android-first movement: drag anywhere on the right side of the screen.

local hz = require("lib.horizons")
local Node = hz.Node

local Joystick = setmetatable({}, { __index = Node })
Joystick.__index = Joystick

function Joystick.new()
	local self = Node.new("joystick")
	setmetatable(self, Joystick)
	self.active = false
	self.dx, self.dy = 0, 0
	self.base_x, self.base_y = 0, 0
	self.knob_x, self.knob_y = 0, 0
	self.max_radius = 44
	return self
end

function Joystick:on_pointer_down(sx, sy, istouch)
	local w = love.graphics.getWidth()
	if sx > w * 0.55 then
		self.active = true
		self.base_x, self.base_y = sx, sy
		self.knob_x, self.knob_y = sx, sy
	end
end

function Joystick:on_pointer_move(sx, sy, dx, dy, istouch)
	if not self.active then return end
	self.knob_x, self.knob_y = sx, sy
	local ox, oy = sx - self.base_x, sy - self.base_y
	local d = math.sqrt(ox * ox + oy * oy)
	if d > self.max_radius then
		ox, oy = ox / d * self.max_radius, oy / d * self.max_radius
		self.knob_x = self.base_x + ox
		self.knob_y = self.base_y + oy
	end
	self.dx = ox / self.max_radius
	self.dy = oy / self.max_radius
end

function Joystick:on_pointer_up(sx, sy, istouch)
	self.active = false
	self.dx, self.dy = 0, 0
end

function Joystick:draw()
	if not self.active then return end
	love.graphics.setColor(255, 255, 255, 0.12)
	love.graphics.circle("fill", self.base_x, self.base_y, self.max_radius)
	love.graphics.setColor(255, 255, 255, 0.3)
	love.graphics.circle("fill", self.knob_x, self.knob_y, 18)
	love.graphics.setColor(255, 255, 255)
end

return Joystick
