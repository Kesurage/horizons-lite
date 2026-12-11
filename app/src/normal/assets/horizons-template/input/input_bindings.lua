-- input/input_bindings.lua — Defold-style input map.
-- Actions are names your code checks; bindings map them to real input.
-- Add a binding here and every script can use input.down("move_up").

return {
	move_up    = { keys = { "w", "up" } },
	move_down  = { keys = { "s", "down" } },
	move_left  = { keys = { "a", "left" } },
	move_right = { keys = { "d", "right" } },

	-- harvest/eat/interact: keyboard + tap (touch uses pointer events)
	action     = { keys = { "space", "e", "return" } },
	eat        = { keys = { "f" } },
	run        = { keys = { "lshift" } },

	pause      = { keys = { "escape", "p" } },
	slot_1     = { keys = { "1" } },
	slot_2     = { keys = { "2" } },
	slot_3     = { keys = { "3" } },
	slot_4     = { keys = { "4" } },
	slot_5     = { keys = { "5" } },
	slot_6     = { keys = { "6" } },
	slot_7     = { keys = { "7" } },
	slot_8     = { keys = { "8" } },
}
