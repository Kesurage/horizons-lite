-- game/scenes/world.lua — the main gameplay scene.
-- Builds the scene tree (Godot-style): root holds world/camera/player/
-- inventory/HUD; resource entities stream in and out around the player.

local hz = require("lib.horizons")

hz.scenes.define("game.scenes.world", function()

	local Node = hz.Node
	local Player = require("game.entities.player")
	local Tree = require("game.entities.tree")
	local Rock = require("game.entities.rock")
	local Bush = require("game.entities.bush")
	local Drop = require("game.entities.item_drop")
	local Joystick = require("game.entities.joystick")
	local Hud = require("game.ui.hud")
	local save = hz.save

	local data = save.read()

	local root = Node.new("world_root")
	root.spawned_nodes = {}

	-- world (seed from save or boot options)
	local seed = (data and data.world and data.world.seed) or hz.opts.seed or 1337
	root.world = hz.make_world({ seed = seed })
	if data and data.world then
		root.world.overrides = data.world.overrides or {}
		root.world.day_time = data.world.day_time or 0.3
		root.world.day_count = data.world.day_count or 1
	end

	-- inventory
	root.inventory = hz.Inventory.deserialize(data and data.inventory, 8)

	-- entities
	local spawn_x, spawn_y = (hz.cfg.spawn_x or 16), (hz.cfg.spawn_y or 16)
	if data and data.player then
		spawn_x, spawn_y = data.player.x or spawn_x, data.player.y or spawn_y
	end
	root.player = Player.new(spawn_x, spawn_y)
	root.camera = hz.Camera.new("camera")
	root.camera:follow({ x = spawn_x, y = spawn_y }, 1, 100) -- snap instantly
	root.joy = Joystick.new()
	root.hud = Hud.new()

	-- world streaming callbacks
	root.world.on_spawn = function(spawn)
		local make = { tree = Tree, rock = Rock, bush = Bush }
		local cls = make[spawn.entity]
		if cls then
			local node = cls.new(spawn.x, spawn.y, spawn.key)
			node.spawn_key = spawn.key
			root:add(node)
			root.spawned_nodes[spawn.key] = node
		end
	end
	root.world.on_despawn = function(spawn)
		local node = root.spawned_nodes[spawn.key]
		if node then
			root:remove(node)
			root.spawned_nodes[spawn.key] = nil
		end
	end

	-- drops
	function root:spawn_drop(x, y, item_id, count)
		self:add(Drop.new(x + (math.random() * 20 - 10), y + 14 + math.random() * 8, item_id, count))
	end

	function root:snapshot()
		return {
			world = self.world:serialize(),
			inventory = self.inventory:serialize(),
			player = { x = math.floor(self.player.x), y = math.floor(self.player.y) },
		}
	end

	-- input routing
	function root:on_key(key, scancode, isrepeat)
		if key == "k" then
			save.write(self:snapshot())
			self.hud:say("saved")
		elseif key == "escape" then
			save.write(self:snapshot())
			love.event.quit()
		end
	end

	function root:on_pointer_down(sx, sy, istouch)
		self.joy:on_pointer_down(sx, sy, istouch)
		self.player:on_pointer_down(sx, sy, istouch)
	end

	function root:on_pointer_move(sx, sy, dx, dy, istouch)
		self.joy:on_pointer_move(sx, sy, dx, dy, istouch)
	end

	function root:on_pointer_up(sx, sy, istouch)
		self.joy:on_pointer_up(sx, sy, istouch)
	end

	-- draws the world inside the camera transform: cached chunk canvases,
	-- then resource entities, then the player
	local function draw_world(root)
		local world = root.world
		local ts, cs = world.tile_size, world.chunk_size
		local pcx = math.floor(root.player.x / (ts * cs))
		local pcy = math.floor(root.player.y / (ts * cs))
		local R = world.load_radius
		for dy = -R, R do
			for dx = -R, R do
				local chunk = world:get_chunk(pcx + dx, pcy + dy)
				-- paints tiles once per chunk into an offscreen canvas
				hz.render.draw_chunk(chunk, world, function(tile, px, py)
					local tx = chunk.cx * cs + math.floor(px / ts)
					local ty = chunk.cy * cs + math.floor(py / ts)
					hz.render.draw_tile(tile, px, py, ts, hz.util.hash01, tx, ty, world.seed)
				end)
			end
		end
		for _, child in ipairs(root.children) do
			if child.x and child.draw and child ~= root.player then
				child:_draw()
			end
		end
		root.player:_draw()
	end

	-- per-frame: world streaming + camera follow
	function root:process(dt)
		self.world:update(self.player.x, self.player.y)
		self.camera:follow(self.player, dt)
	end

	function root:draw()
		-- world layer under the camera transform
		self.camera:apply()
		draw_world(self)
		self.camera:unset()
		-- screen space: ambient tint, then UI on top
		local w, h = love.graphics.getWidth(), love.graphics.getHeight()
		hz.render.draw_ambient(self.world.day_time, w, h)
		self.joy:_draw()
		self.hud:_draw()
	end

	root:add(root.camera)
	root:add(root.joy)
	root:add(root.player)
	root:add(root.hud)

	return root
end)
