-- lib/horizons/node.lua — Godot-style scene tree.
-- A Node has a parent, children, and lifecycle callbacks:
--   :init()          called once when the node enters the tree (children first)
--   :process(dt)     called every frame (self first, then children)
--   :draw()          called every frame (self first, then children)
--   :on_action(action)  input-map action fired (see lib/horizons/input.lua)
-- Games subclass with setmetatable(MyNode, {__index = Node}) — see
-- game/entities/*.lua in the template.

local Node = {}
Node.__index = Node

function Node.new(name)
	return setmetatable({
		name = name or "node",
		children = {},
		parent = nil,
		active = true,
		dead = false,       -- marked for removal at end of frame
		tree = nil,         -- set when added to a SceneRoot
	}, Node)
end

-- ------------------------------------------------------------ tree
function Node:add(child)
	assert(child and child.children, "Node:add expects a node")
	child.parent = self
	child.tree = self.tree
	self.children[#self.children + 1] = child
	if self.in_tree then
		child:_enter_tree()
	end
	return child
end

function Node:remove(child)
	for i, c in ipairs(self.children) do
		if c == child then
			table.remove(self.children, i)
			child.parent = nil
			if child.exit_tree then child:exit_tree() end
			return true
		end
	end
	return false
end

function Node:_enter_tree()
	self.in_tree = true
	if self.init then self:init() end
	for _, c in ipairs(self.children) do
		c:_enter_tree()
	end
end

-- Called by the scene when the whole tree is built and ready.
function Node:_ready()
	if self.ready then self:ready() end
	for _, c in ipairs(self.children) do
		c:_ready()
	end
end

function Node:find(name)
	for _, c in ipairs(self.children) do
		if c.name == name then return c end
	end
	return nil
end

function Node:kill()
	self.dead = true
end

-- ------------------------------------------------------------ lifecycle
function Node:_process(dt)
	if self.active and self.process then self:process(dt) end
	for _, c in ipairs(self.children) do
		c:_process(dt)
	end
	-- sweep dead children after the update pass
	for i = #self.children, 1, -1 do
		local c = self.children[i]
		if c.dead then
			table.remove(self.children, i)
			if c.exit_tree then c:exit_tree() end
		end
	end
end

function Node:_draw()
	if self.active and self.draw then self:draw() end
	for _, c in ipairs(self.children) do
		c:_draw()
	end
end

return Node
