-- game/ui/hud.lua — hotbar, health, day clock, hints (Godot-CanvasLayer role).

local hz = require("lib.horizons")
local Node = hz.Node
local util = hz.util

local Hud = setmetatable({}, { __index = Node })
Hud.__index = Hud

function Hud.new()
	local self = Node.new("hud")
	setmetatable(self, Hud)
	self.flash_t = 0
	self.message = ""
	self.message_t = 0
	return self
end

function Hud:ready()
	local root = self.parent
	if root and root.inventory then
		root.inventory.listener = function()
			self.flash_t = 0.35
		end
	end
end

function Hud:say(text)
	self.message = text
	self.message_t = 2.5
end

function Hud:process(dt)
	if self.flash_t > 0 then self.flash_t = self.flash_t - dt end
	if self.message_t > 0 then self.message_t = self.message_t - dt end
	local root = self.parent
	if not root then return end
	-- hotbar slot hotkeys
	for i = 1, 8 do
		if hz.input.pressed("slot_" .. i) then
			root.inventory:select(i)
		end
	end
end

function Hud:draw()
	local w, h = love.graphics.getWidth(), love.graphics.getHeight()
	local root = self.parent

	-- day clock + coordinates (top-left)
	love.graphics.setColor(10, 12, 20, 0.55)
	love.graphics.rectangle("fill", 12, 12, 178, 52, 8)
	love.graphics.setColor(255, 255, 255)
	if root and root.world then
		love.graphics.print(("day %d  %s"):format(root.world.day_count, util.format_clock(root.world.day_time)), 22, 18)
		love.graphics.print(("x %d  y %d"):format(root.world.px and 0 or 0, 0), 22, 36)
	end

	-- health (top-right)
	if root and root.player then
		local hp = root.player.health
		love.graphics.setColor(10, 12, 20, 0.55)
		love.graphics.rectangle("fill", w - 132, 12, 120, 20, 8)
		love.graphics.setColor(200, 60, 70)
		love.graphics.rectangle("fill", w - 128, 15, 112 * util.clamp(hp / 100, 0, 1), 14, 4)
		love.graphics.setColor(255, 255, 255)
	end

	-- hotbar (bottom center)
	if root and root.inventory then
		local slots = root.inventory.slot_count
		local cell = 52
		local total = slots * cell
		local x0 = w / 2 - total / 2
		local y0 = h - cell - 12
		for i = 1, slots do
			local x = x0 + (i - 1) * cell
			local sel = root.inventory.selected == i
			love.graphics.setColor(10, 12, 20, sel and 0.85 or 0.55)
			love.graphics.rectangle("fill", x, y0, cell - 4, cell - 4, 8)
			if sel then
				love.graphics.setColor(240, 200, 90)
				love.graphics.setLineWidth(2)
				love.graphics.rectangle("line", x + 1, y0 + 1, cell - 6, cell - 6, 8)
				love.graphics.setLineWidth(1)
			end
			local slot = root.inventory.slots[i]
			if slot then
				local def = hz.items.get(slot.id)
				local c = def and def.color or { 200, 200, 200 }
				love.graphics.setColor(c[1], c[2], c[3])
				love.graphics.circle("fill", x + cell / 2 - 2, y0 + cell / 2 - 8, 10)
				love.graphics.setColor(255, 255, 255)
				love.graphics.print(tostring(slot.count), x + 6, y0 + cell - 24)
			end
			love.graphics.setColor(160, 160, 170)
			love.graphics.print(tostring(i), x + 3, y0 + 2)
			love.graphics.setColor(255, 255, 255)
		end
		-- selected item name
		local sel_id = root.inventory:selected_item()
		if sel_id then
			local def = hz.items.get(sel_id)
			love.graphics.print(def and def.name or sel_id, w / 2 - 20, y0 - 20)
		end
		-- pickup flash
		if self.flash_t > 0 then
			love.graphics.setColor(255, 230, 120, self.flash_t / 0.35)
			love.graphics.rectangle("fill", w / 2 - total / 2, y0 - 3, total, 2)
			love.graphics.setColor(255, 255, 255)
		end
	end

	-- transient message
	if self.message_t > 0 then
		love.graphics.setColor(255, 255, 255, math.min(1, self.message_t))
		love.graphics.print(self.message, w / 2 - #self.message * 3, h * 0.3)
		love.graphics.setColor(255, 255, 255)
	end

	-- hints
	love.graphics.setColor(200, 200, 210)
	love.graphics.print("wasd move · space/tap harvest · 1-8 hotbar · walk over items to pick up", 14, h - 22)
	love.graphics.setColor(255, 255, 255)
end

return Hud
