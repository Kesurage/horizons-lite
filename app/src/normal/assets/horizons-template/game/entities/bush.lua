-- game/entities/bush.lua — harvestable berry bush (renewable food source).

local hz = require("lib.horizons")
local Node = hz.Node

local Bush = setmetatable({}, { __index = Node })
Bush.__index = Bush

function Bush.new(x, y, key)
	local self = Node.new("bush")
	setmetatable(self, Bush)
	self.x, self.y = x, y
	self.spawn_key = key
	self.harvestable = true
	self.harvest_time = 0.7
	self.yields = { id = "berry", count = 3 }
	return self
end

function Bush:harvest()
	self.dead = true
	local root = self.parent
	if root and root.spawn_drop then
		root:spawn_drop(self.x, self.y, self.yields.id, self.yields.count)
	end
	print("[game] +3 berries")
end

function Bush:draw()
	hz.render.draw_shadow(self.x, self.y + 6, 13)
	local t = love.timer.getTime()
	love.graphics.setColor(58, 118, 58)
	love.graphics.circle("fill", self.x, self.y - 4, 11)
	love.graphics.setColor(72, 138, 68)
	love.graphics.circle("fill", self.x - 5, self.y - 7, 6)
	love.graphics.circle("fill", self.x + 6, self.y - 6, 6)
	-- berries
	love.graphics.setColor(200, 60, 80)
	love.graphics.circle("fill", self.x - 6 + math.sin(t * 2) * 0.4, self.y - 3, 2.2)
	love.graphics.circle("fill", self.x + 2, self.y - 9, 2.2)
	love.graphics.circle("fill", self.x + 7, self.y - 2, 2.2)
	love.graphics.setColor(255, 255, 255)
end

return Bush
