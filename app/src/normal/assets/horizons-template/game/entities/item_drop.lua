-- game/entities/item_drop.lua — an item lying on the ground; walk over it.

local hz = require("lib.horizons")
local Node = hz.Node

local Drop = setmetatable({}, { __index = Node })
Drop.__index = Drop

function Drop.new(x, y, item_id, count)
	local self = Node.new("drop")
	setmetatable(self, Drop)
	self.x, self.y = x, y
	self.item_id = item_id
	self.count = count or 1
	self.is_drop = true
	self.t = 0
	self.vx = (math.random() * 2 - 1) * 40   -- little pop-out velocity
	self.vy = (math.random() * 2 - 1) * 40
	return self
end

function Drop:process(dt)
	self.t = self.t + dt
	-- slide out then settle
	self.x = self.x + self.vx * dt
	self.y = self.y + self.vy * dt
	self.vx = self.vx * (1 - 6 * dt)
	self.vy = self.vy * (1 - 6 * dt)
	if math.abs(self.vx) < 1 then self.vx = 0 end
	if math.abs(self.vy) < 1 then self.vy = 0 end
end

function Drop:collect()
	local root = self.parent
	if root and root.inventory then
		local added = root.inventory:add(self.item_id, self.count)
		if added > 0 then
			print("[game] picked up " .. added .. " " .. self.item_id)
			self.dead = true
		end
	end
end

function Drop:draw()
	local def = hz.items.get(self.item_id)
	local bob = math.sin(self.t * 4) * 2
	local c = def and def.color or { 200, 200, 200 }
	-- glow ring so drops read at a glance
	love.graphics.setColor(255, 240, 160, 0.35 + math.sin(self.t * 5) * 0.12)
	love.graphics.circle("fill", self.x, self.y + bob, 9)
	love.graphics.setColor(c[1], c[2], c[3])
	love.graphics.circle("fill", self.x, self.y + bob, 4.5)
	love.graphics.setColor(255, 255, 255)
end

return Drop
