-- lib/horizons/items.lua — item registry (Defold-like data-driven defs).
-- Item definitions live in data/items/*.lua and return a table:
--   return { id = "wood", name = "Wood", stack = 20, color = {139,90,43}, icon = "plank" }
-- They are auto-loaded at boot and looked up by id everywhere else.

local items = {
	by_id = {},
	list = {},
}

function items.register(def)
	assert(type(def) == "table" and def.id, "item def needs an id")
	assert(not items.by_id[def.id], "duplicate item id: " .. tostring(def.id))
	def.name = def.name or def.id
	def.stack = def.stack or 20
	def.color = def.color or { 200, 200, 200 }
	items.by_id[def.id] = def
	items.list[#items.list + 1] = def
	return def
end

function items.get(id)
	return items.by_id[id]
end

function items.all()
	return items.list
end

-- Auto-load every definition in data/items/ (sorted for stable order).
function items.load_all()
	local names = love.filesystem.getDirectoryItems("data/items")
	table.sort(names)
	for _, name in ipairs(names) do
		if name:sub(-4) == ".lua" then
			local path = "data/items/" .. name
			local source = love.filesystem.read(path)
			if not source then
				print("[horizons] could not read " .. path)
			else
				local fn, err = (loadstring or load)(source, "@" .. path)
				if not fn then
					print("[horizons] item def error in " .. path .. ": " .. tostring(err))
				else
					local ok, def = pcall(fn)
					if ok and type(def) == "table" then
						items.register(def)
					else
						print("[horizons] item def failed: " .. path .. " — " .. tostring(def))
					end
				end
			end
		end
	end
	print("[horizons] items registered: " .. #items.list)
end

return items
