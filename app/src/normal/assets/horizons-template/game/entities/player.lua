-- game/entities/player.lua — the character node.
-- Movement via input actions (WASD/arrows) + on-screen joystick (touch),
-- harvest action, tile collision (water blocks).

local hz = require("lib.horizons")
local Node = hz.Node
local util = hz.util

local Player = setmetatable({}, { __index = Node })
Player.__index = Player

function Player.new(x, y)
	local self = Node.new("player")
	setmetatable(self, Player)
	self.x, self.y = x, y
	self.speed = hz.cfg.player_speed or 170          -- px per second
	self.radius = 11                                  -- collision + harvest range base
	self.harvest_range = 46
	self.harvest_target = nil                         -- { node, key, progress, needed }
	self.facing = "down"
	self.walk_t = 0
	self.health = 100
	return self
end

function Player:process(dt)
	-- direction input
	local dx, dy = 0, 0
	if hz.input.is_down("move_left") then dx = dx - 1 end
	if hz.input.is_down("move_right") then dx = dx + 1 end
	if hz.input.is_down("move_up") then dy = dy - 1 end
	if hz.input.is_down("move_down") then dy = dy + 1 end

	-- on-screen joystick (mobile): right half drag
	local joy = self.parent and self.parent.joy
	if joy and joy.active then
		local jx, jy = joy.dx, joy.dy
		if math.abs(jx) > 0.2 then dx = dx + jx end
		if math.abs(jy) > 0.2 then dy = dy + jy end
	end

	local len = math.sqrt(dx * dx + dy * dy)
	if len > 1 then dx, dy = dx / len, dy / len end
	local mult = hz.input.is_down("run") and 1.65 or 1

	if len > 0.01 then
		local nx, ny = self.x + dx * self.speed * mult * dt, self.y + dy * self.speed * mult * dt
		-- axis-separated collision so sliding along water works
		if not self:blocked(nx, self.y) then self.x = nx end
		if not self:blocked(self.x, ny) then self.y = ny end
		self.walk_t = self.walk_t + dt * (mult > 1 and 14 or 9)
		if math.abs(dx) > math.abs(dy) then
			self.facing = dx > 0 and "right" or "left"
		else
			self.facing = dy > 0 and "down" or "up"
		end
	end

	-- harvest action
	if hz.input.pressed("action") then
		self:try_harvest()
	end
	if self.harvest_target then
		self.harvest_target.progress = self.harvest_target.progress + dt
		local target = self.harvest_target
		if target.node.dead or util.distance(self.x, self.y, target.node.x, target.node.y) > self.harvest_range * 1.4 then
			self.harvest_target = nil
		elseif target.progress >= target.needed then
			target.node:harvest()
			self:mark_world(target.node)
			self.harvest_target = nil
		end
	end

	-- eat the selected item if it is food
	if hz.input.pressed("eat") then
		local id = self.parent.inventory:selected_item()
		local def = id and hz.items.get(id)
		if def and def.food then
			if self.parent.inventory:consume_selected(1) > 0 then
				self.health = util.clamp(self.health + def.food, 0, 100)
				print("[game] ate " .. def.name .. " (+" .. def.food .. " hp)")
				if self.parent.hud then self.parent.hud:say("+" .. def.food .. " hp") end
			end
		end
	end

	-- pick up drops by walking over them
	for _, sibling in ipairs(self.parent.children) do
		if sibling.is_drop and not sibling.dead then
			if util.distance(self.x, self.y, sibling.x, sibling.y) < self.radius + 14 then
				sibling:collect()
			end
		end
	end
end

-- record the world override so a harvested resource stays gone after reload
function Player:mark_world(node)
	local root = self.parent
	if root and root.world then
		root.world:mark_harvested(node.spawn_key)
	end
end

function Player:blocked(x, y)
	local world = self.parent and self.parent.world
	if not world then return false end
	local r = self.radius
	return world:is_blocked(x - r, y) or world:is_blocked(x + r, y)
		or world:is_blocked(x, y - r) or world:is_blocked(x, y + r)
end

function Player:try_harvest()
	if self.harvest_target then return end
	local best, best_d = nil, math.huge
	for _, sibling in ipairs(self.parent.children) do
		if sibling.harvestable and not sibling.dead then
			local d = util.distance(self.x, self.y, sibling.x, sibling.y)
			if d < self.harvest_range and d < best_d then
				best, best_d = sibling, d
			end
		end
	end
	if best then
		self.harvest_target = {
			node = best,
			key = best.spawn_key,
			progress = 0,
			needed = best.harvest_time or 0.8,
		}
		print("[game] harvesting " .. (best.name or "resource"))
	end
end

function Player:on_pointer_down(sx, sy, istouch)
	-- tap near a resource = harvest too (mobile-friendly)
	local cam = self.parent and self.parent.camera
	if not cam then return end
	local wx, wy = cam:to_world(sx, sy)
	local best, best_d = nil, math.huge
	for _, sibling in ipairs(self.parent.children) do
		if sibling.harvestable and not sibling.dead then
			local d = util.distance(wx, wy, sibling.x, sibling.y)
			if d < 26 and d < best_d then best, best_d = sibling, d end
		end
	end
	if best and util.distance(self.x, self.y, best.x, best.y) <= self.harvest_range then
		best:harvest()
		self:mark_world(best)
	end
end

function Player:draw()
	hz.render.draw_shadow(self.x, self.y + 10, 16)
	-- body
	local bob = math.sin(self.walk_t) * 1.5
	love.graphics.setColor(70, 90, 200)
	love.graphics.circle("fill", self.x, self.y + bob, self.radius)
	-- head
	love.graphics.setColor(235, 195, 150)
	love.graphics.circle("fill", self.x, self.y - 12 + bob, 8)
	-- facing eye dot
	love.graphics.setColor(40, 40, 60)
	local ex = self.facing == "left" and -4 or (self.facing == "right" and 4 or 0)
	love.graphics.circle("fill", self.x + ex, self.y - 12 + bob, 1.6)
	-- harvest progress ring
	if self.harvest_target then
		local t = self.harvest_target
		local p = util.clamp(t.progress / t.needed, 0, 1)
		love.graphics.setColor(255, 255, 255, 0.5)
		love.graphics.arc("line", t.node.x, t.node.y - 22, 12, -math.pi / 2, -math.pi / 2 + p * math.pi * 2)
		love.graphics.setColor(255, 255, 255)
	end
end

return Player
