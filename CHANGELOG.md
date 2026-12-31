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
