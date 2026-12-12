-- lib/horizons/inventory.lua — stacked slots + hotbar selection.

local items = require("lib.horizons.items")

local inventory = {}
inventory.__index = inventory

function inventory.new(slot_count)
	local self = setmetatable({
		slots = {},        -- each: { id = "wood", count = 3 } or nil
		selected = 1,
		slot_count = slot_count or 8,
		listener = nil,    -- optional callback on change
	}, inventory)
	return self
end

function inventory:changed()
	if self.listener then self.listener(self) end
end

-- Add n of an item, respecting stack sizes. Returns the amount actually added.
function inventory:add(id, count)
	count = count or 1
	local def = items.get(id)
	assert(def, "unknown item: " .. tostring(id))
	local remaining = count

	-- top up existing stacks first
	for _, slot in ipairs(self.slots) do
		if slot and slot.id == id and slot.count < def.stack then
			local space = def.stack - slot.count
			local take = math.min(space, remaining)
			slot.count = slot.count + take
			remaining = remaining - take
			if remaining <= 0 then self:changed() return count end
		end
	end
	-- then fill empty slots
	for i = 1, self.slot_count do
		if not self.slots[i] then
			local take = math.min(def.stack, remaining)
			self.slots[i] = { id = id, count = take }
			remaining = remaining - take
			if remaining <= 0 then self:changed() return count end
		end
	end
	self:changed()
	return count - remaining
end

function inventory:count(id)
	local total = 0
	for _, slot in ipairs(self.slots) do
		if slot and slot.id == id then total = total + slot.count end
	end
	return total
end

-- Remove n from the selected slot (consume). Returns amount removed.
function inventory:consume_selected(count)
	count = count or 1
	local slot = self.slots[self.selected]
	if not slot or slot.count < count then return 0 end
	slot.count = slot.count - count
	if slot.count <= 0 then self.slots[self.selected] = nil end
	self:changed()
	return count
end

function inventory:selected_item()
	local slot = self.slots[self.selected]
	return slot and slot.id or nil
end

function inventory:select(slot_index)
	self.selected = ((slot_index - 1) % self.slot_count) + 1
	self:changed()
end

function inventory:serialize()
	local out = { selected = self.selected, slots = {} }
	for i, slot in pairs(self.slots) do
		out.slots[tostring(i)] = { id = slot.id, count = slot.count }
	end
	return out
end

function inventory.deserialize(data, slot_count)
	local inv = inventory.new(slot_count or 8)
	if not data then return inv end
	inv.selected = data.selected or 1
	for i, slot in pairs(data.slots or {}) do
		inv.slots[tonumber(i)] = { id = slot.id, count = slot.count }
	end
	return inv
end

return inventory
