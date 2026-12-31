## 1.2.1

**Fixed: players in combat could get out of a PvP area**

- Areas made with `exact` could be left by jumping, because a jump went above the selected height. Existing areas are fixed too, there is nothing to redo
- Getting out of a boat or off a horse next to the edge no longer puts a player outside
- Short teleports by other plugins, such as a dash, can't cross the edge in combat either (`restrictions.teleport.block`)
- Whoever was in the PvP area during a fight stays tied to it until the combat ends, also in mid-air

The red wool wall is one block taller. Jumping, high spots and knockback are now part of the test on the real server.

## 1.2.0

**Fixed**

- 1.1.0 did not load ("Invalid plugin.yml"). If you have it, replace it with this version

**New**

- **Loot protection:** for 10 seconds, only the killer can pick up the drops, hoppers can't either (`loot.only-killer-seconds`)
- **Fight summary** after a kill: damage, hits and the hearts the winner had left
- **Discord:** post combat logs to a channel (`logout.discord-webhook`)
- **Cooldowns in combat** for ender pearls and golden apples, shown on the item (`restrictions.cooldowns`, off by default)
- A text above the hotbar when you walk into or out of a PvP or safe area
- `/combat area redefine <name>` moves an area to your new selection
- Sounds when combat starts and ends

**Faster**

- The timer text is only made again when it changes, not four times a second
- The wall isn't worked out again while the player stands still
- Areas are looked up by world
- The log file is written in the background, so the server never waits for the disk
- No more file lookups for the names of offline opponents

**Safer**

- Every version is now tested with real players on a real Purpur 1.21.11 server before it is released

New settings and messages are added to your existing files automatically.

## 1.1.0

- **PvP areas:** `/combat wand`, select two corners, then `/combat area create <name>`. Players in combat can't leave it
- **Safe areas:** `/combat area create <name> safe`. Players in combat can't enter it, and nobody can be hurt there
- **Red wool wall:** players in combat see it when they get close to the edge. Only they see it, and the world doesn't change
- Ender pearls, chorus fruit, portals, boats and horses can't get through the edge either
- Holding the wand shows the selection and the areas nearby
- Optional: PvP only inside PvP areas (`areas.pvp-only-in-pvp-areas`)

## 1.0.0

First release.

- Hitting a player puts both of you in combat for 15 seconds, and every new hit restarts the timer
- Counts melee, arrows, tridents, TNT, end crystals, beds, respawn anchors, harmful splash potions and pets
- Logging out in combat kills the player, and the opponent gets the kill
- Kicks and server restarts are not punished by default
- The winner is free as soon as every opponent is dead or gone
- Boss bar or action bar with the opponent and the time left
- Blocks commands, elytra, flight and long teleports in combat; Riptide, ender pearls and chorus fruit are optional
- English and Hungarian: every player sees their own Minecraft language
- `/combat` with `list`, `tag`, `untag` and `reload`
- PlaceholderAPI placeholders: `in_combat`, `seconds`, `opponent`

**Requires:** Paper or Purpur 1.21.11, Java 21+
