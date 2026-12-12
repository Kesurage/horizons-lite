-- game/entities/rock.lua — harvestable resource: gives stone.

local hz = require("lib.horizons")
local Node = hz.Node

local Rock = setmetatable({}, { __index = Node })
Rock.__index = Rock

function Rock.new(x, y, key)
	local self = Node.new("rock")
	setmetatable(self, Rock)
	self.x, self.y = x, y
	self.spawn_key = key
	self.harvestable = true
	self.harvest_time = 1.6
	self.yields = { id = "stone", count = 1 }
	self.variant = math.random(1, 3)
	return self
end

function Rock:harvest()
	self.dead = true
	local root = self.parent
	if root and root.spawn_drop then
		root:spawn_drop(self.x, self.y, self.yields.id, self.yields.count)
	end
	print("[game] +1 stone")
end

function Rock:draw()
	hz.render.draw_shadow(self.x, self.y + 6, 14)
	love.graphics.setColor(128, 128, 136)
	love.graphics.polygon("fill",
		self.x - 11, self.y + 6,
		self.x - 6, self.y - 7,
		self.x + 4, self.y - 10,
		self.x + 11, self.y - 2,
		self.x + 9, self.y + 6)
	love.graphics.setColor(158, 158, 166)
	love.graphics.polygon("fill",
		self.x - 6, self.y - 7,
		self.x + 4, self.y - 10,
		self.x + 6, self.y - 4,
		self.x - 3, self.y - 2)
	love.graphics.setColor(255, 255, 255)
end

return Rock
