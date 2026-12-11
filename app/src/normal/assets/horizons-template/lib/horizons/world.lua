-- lib/horizons/world.lua — chunked infinite world (Don't-Starve-style).
-- The world is a grid of chunks (chunk_size x chunk_size tiles). Chunks are
-- generated deterministically from (seed, coordinates) so the world is
-- effectively endless without storing everything: only tiles/objects the
-- player CHANGES are kept as overrides and saved.

local util = require("lib.horizons.util")

local world = {}

world.__index = world

function world.new(opts)
	opts = opts or {}
	local self = setmetatable({
		seed = opts.seed or 1337,
		tile_size = opts.tile_size or 32,
		chunk_size = opts.chunk_size or 16,
		load_radius = opts.load_radius or 2,
		day_length = opts.day_length or 240,      -- seconds per full day
		day_time = 0.3,                           -- 0..1 (0.25 = morning)
		day_count = 1,
		chunks = {},                              -- ["cx,cy"] = chunk
		spawned = {},                             -- ["key"] = node (live entities)
		overrides = {},                           -- ["h:key"] = true (harvested etc.)
		biomes = nil,                             -- rules from game/world/biomes.lua
		on_spawn = nil,                           -- function(spawn) set by the scene
		on_despawn = nil,                         -- function(spawn)
		px, py = 0, 0,                            -- last anchor (player) position
	}, world)
	-- load biome rules
	local src = love.filesystem.read("game/world/biomes.lua")
	assert(src, "missing game/world/biomes.lua")
	local fn = assert((loadstring or load)(src, "@game/world/biomes.lua"))
	self.biomes = assert(fn())
	return self
end

-- ------------------------------------------------------------ chunks
function world:chunk_key(cx, cy)
	return cx .. "," .. cy
end

function world:pick_biome(tx, ty)
	-- large-scale noise zones; tune in game/world/biomes.lua weights
	local n = util.noise01(tx / 220, ty / 220, self.seed)
	local names = {}
	for name in pairs(self.biomes) do names[#names + 1] = name end
	table.sort(names)
	local index = util.clamp(math.floor(n * #names) + 1, 1, #names)
	return self.biomes[names[index]], names[index]
end

function world:generate_chunk(cx, cy)
	local cs = self.chunk_size
	local chunk = { cx = cx, cy = cy, tiles = {}, spawns = {} }
	local occupied = {}

	for iy = 0, cs - 1 do
		chunk.tiles[iy] = {}
		for ix = 0, cs - 1 do
			local tx = cx * cs + ix
			local ty = cy * cs + iy
			local biome = self:pick_biome(tx, ty)
			-- tile: water where terrain noise dips low (only in meadow zones)
			local terrain = util.noise01(tx / 90, ty / 90, self.seed + 7)
			local tile
			if terrain < 0.10 then
				tile = "water"
			elseif terrain < 0.13 then
				tile = "sand"
			else
				tile = self:weighted_tile(biome, tx, ty)
			end
			chunk.tiles[iy][ix] = tile

			-- scatter entities (never on water/sand)
			if tile ~= "water" and tile ~= "sand" and biome.scatter then
				local spawn = self:scatter(biome, tx, ty, occupied)
				if spawn then
					spawn.key = tx .. ":" .. ty
					chunk.spawns[#chunk.spawns + 1] = spawn
					occupied[spawn.x .. ":" .. spawn.y] = true
				end
			end
		end
	end
	return chunk
end

function world:weighted_tile(biome, tx, ty)
	if not biome.tiles then return "grass" end
	local r = util.hash01(tx * 3 + 11, ty * 7 + 5, self.seed + 99)
	local total = 0
	for _, t in ipairs(biome.tiles) do total = total + (t.weight or 1) end
	local pick = r * total
	for _, t in ipairs(biome.tiles) do
		pick = pick - (t.weight or 1)
		if pick <= 0 then return t.id end
	end
	return biome.tiles[1].id
end

function world:scatter(biome, tx, ty, occupied)
	for _, rule in ipairs(biome.scatter or {}) do
		if util.hash01(tx * 13 + 1, ty * 17 + 3, self.seed + 31) < (rule.chance or 0) then
			local key = tx .. ":" .. ty
			if not occupied[key] and not self.overrides["h:" .. key] then
				local x = tx * self.tile_size + self.tile_size / 2
				local y = ty * self.tile_size + self.tile_size / 2
				return { entity = rule.entity, x = x, y = y, key = key }
			end
		end
	end
	return nil
end

function world:get_chunk(cx, cy)
	local key = self:chunk_key(cx, cy)
	local chunk = self.chunks[key]
	if not chunk then
		chunk = self:generate_chunk(cx, cy)
		self.chunks[key] = chunk
	end
	return chunk
end

-- ------------------------------------------------------------ streaming
-- Call every frame with the player position; loads/unloads chunks and
-- fires on_spawn/on_despawn callbacks for resource entities.
function world:update(px, py)
	self.px, self.py = px, py
	local cs = self.chunk_size
	local pcx, pcy = math.floor(px / (cs * self.tile_size)), math.floor(py / (cs * self.tile_size))
	local R = self.load_radius

	local wanted = {}
	for dy = -R, R do
		for dx = -R, R do
			local cx, cy = pcx + dx, pcy + dy
			local key = self:chunk_key(cx, cy)
			wanted[key] = true
			local chunk = self:get_chunk(cx, cy)
			for _, spawn in ipairs(chunk.spawns) do
				if not self.spawned[spawn.key] then
					self.spawned[spawn.key] = spawn
					if self.on_spawn then self.on_spawn(spawn) end
				end
			end
		end
	end

	for key, spawn in pairs(self.spawned) do
		if not wanted[key] then
			if self.on_despawn then self.on_despawn(spawn) end
			self.spawned[key] = nil
		end
	end

	-- world clock
	local prev = self.day_time
	self.day_time = (self.day_time + 1 / self.day_length) % 1
	if self.day_time < prev then
		self.day_count = self.day_count + 1
		print("[horizons] day " .. self.day_count .. " begins")
	end
end

function world:mark_harvested(key)
	self.overrides["h:" .. key] = true
end

function world:is_harvested(key)
	return self.overrides["h:" .. key] == true
end

-- ------------------------------------------------------------ tiles
function world:tile_at(wx, wy)
	local cs = self.chunk_size
	local tx = math.floor(wx / self.tile_size)
	local ty = math.floor(wy / self.tile_size)
	local cx, cy = math.floor(tx / cs), math.floor(ty / cs)
	local chunk = self:get_chunk(cx, cy)
	local ix = tx - cx * cs
	local iy = ty - cy * cs
	return chunk.tiles[iy] and chunk.tiles[iy][ix] or "grass"
end

function world:is_blocked(wx, wy)
	local tile = self:tile_at(wx, wy)
	return tile == "water"
end

function world:serialize()
	return {
		seed = self.seed,
		day_time = self.day_time,
		day_count = self.day_count,
		overrides = self.overrides,
	}
end

function world.apply_save(self_or_opts, data)
	-- applied by the scene after construction (world is created per session)
	if not data then return end
end

return world
