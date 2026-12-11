-- game/world/biomes.lua — chunk generation rules.
-- Biomes are selected by large-scale noise; each defines its ground tiles
-- (weighted) and which resource entities scatter where.

return {
	meadow = {
		name = "Meadow",
		tiles = {
			{ id = "grass", weight = 10 },
			{ id = "grass_dark", weight = 3 },
			{ id = "flowers", weight = 1 },
		},
		scatter = {
			{ entity = "tree", chance = 0.030 },
			{ entity = "rock", chance = 0.015 },
			{ entity = "bush", chance = 0.010 },
		},
	},
	forest = {
		name = "Forest",
		tiles = {
			{ id = "grass_dark", weight = 8 },
			{ id = "grass", weight = 4 },
			{ id = "flowers", weight = 1 },
		},
		scatter = {
			{ entity = "tree", chance = 0.110 },
			{ entity = "rock", chance = 0.008 },
			{ entity = "bush", chance = 0.020 },
		},
	},
	rockland = {
		name = "Rockland",
		tiles = {
			{ id = "dirt", weight = 6 },
			{ id = "grass", weight = 3 },
		},
		scatter = {
			{ entity = "rock", chance = 0.090 },
			{ entity = "tree", chance = 0.012 },
		},
	},
}
