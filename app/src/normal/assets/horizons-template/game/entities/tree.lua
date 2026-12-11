-- game/entities/tree.lua — harvestable resource: gives wood.

local hz = require("lib.horizons")
local Node = hz.Node

local Tree = setmetatable({}, { __index = Node })
Tree.__index = Tree

function Tree.new(x, y, key)
	local self = Node.new("tree")
	setmetatable(self, Tree)
	self.x, self.y = x, y
	self.spawn_key = key
	self.harvestable = true
	self.harvest_time = 1.0
	self.yields = { id = "wood", count = 2 }
	self.variant = math.random(1, 3)
	return self
end

function Tree:harvest()
	self.dead = true
	local root = self.parent
	if root and root.spawn_drop then
		root:spawn_drop(self.x, self.y, self.yields.id, self.yields.count)
	end
	print("[game] +" .. self.yields.count .. " wood")
end

function Tree:draw()
	hz.render.draw_shadow(self.x, self.y + 8, 18)
	local sway = math.sin(love.timer.getTime() * 1.3 + (self.variant * 2.1)) * 1.5
	-- trunk
	love.graphics.setColor(110, 76, 48)
	love.graphics.rectangle("fill", self.x - 3, self.y - 6, 6, 14)
	-- canopy: three overlapping circles, slightly swaying
	local c = self.variant == 2 and { 60, 130, 60 } or { 74, 148, 68 }
	love.graphics.setColor(c[1], c[2], c[3])
	love.graphics.circle("fill", self.x - 8 + sway, self.y - 16, 10)
	love.graphics.circle("fill", self.x + 8 + sway, self.y - 16, 10)
	love.graphics.circle("fill", self.x + sway, self.y - 24, 11)
	love.graphics.setColor(255, 255, 255)
end

return Tree
