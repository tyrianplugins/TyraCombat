# TyraCombat

A combat log plugin for Paper and Purpur 1.21.11. Players who hit each other are in combat for 15 seconds. Whoever logs out before it ends dies and drops their items.

## Install

1. Put the jar in your `plugins/` folder and restart the server.
2. Change what you like in `plugins/TyraCombat/config.yml`, then run `/combat reload`.

Needs Java 21 or newer. PlaceholderAPI is optional.

On the Tyrian server core, leave `gameplay.combat-tag.enabled` off in `tyrian.yml`. Otherwise players see two timers.

## Commands and permissions

| Command | Permission | Default | What it does |
|---|---|---|---|
| `/combat` | `tyracombat.use` | everyone | See if you are in combat, with whom and for how long |
| `/combat list` | `tyracombat.admin` | op | Everyone in combat |
| `/combat tag <player> [seconds]` | `tyracombat.admin` | op | Put a player in combat |
| `/combat untag <player>` | `tyracombat.admin` | op | End a player's combat |
| `/combat wand` | `tyracombat.admin` | op | Get the wand to select an area |
| `/combat area create <name> [pvp\|safe] [exact]` | `tyracombat.admin` | op | Make an area from the selection |
| `/combat area delete <name>` | `tyracombat.admin` | op | Delete an area |
| `/combat area list` | `tyracombat.admin` | op | All areas |
| `/combat reload` | `tyracombat.admin` | op | Reload the config and messages |
| | `tyracombat.bypass` | nobody | Never in combat, and never puts others in combat |

Also works as `/tyracombat`, `/combatlog` and `/ct`.

## PvP and safe areas

1. `/combat wand`, then left click one corner and right click the other.
2. `/combat area create arena`

| Type | In combat | PvP inside |
|---|---|---|
| `pvp` (default) | Can't leave | Works |
| `safe` | Can't enter | Off, change it with `areas.no-pvp-in-safe-areas` |

Players in combat see a red wool wall when they get close to the edge. Only they see it, and nothing in the world changes. Pick another block with `areas.wall.block`.

An area reaches from the bottom to the top of the world. Add `exact` to use only the height you selected, for example when the spawn is above the arena: `/combat area create arena pvp exact`.

To allow PvP only inside PvP areas, turn on `areas.pvp-only-in-pvp-areas`.

## What happens when someone leaves in combat

| How they left | Punished by default | Setting |
|---|---|---|
| Disconnected or closed the game | yes | `logout.punish.disconnect` |
| Timed out | yes | `logout.punish.timeout` |
| Connection error | yes | `logout.punish.connection-error` |
| Kicked | no, the timer keeps running | `logout.punish.kick` |
| Server stop or restart | never | |

The server can't tell a crash or an internet outage from someone leaving on purpose. If that is a problem for your players, turn off `logout.kill` and use `logout.console-commands` for a milder punishment.

## Placeholders

| Placeholder | Value |
|---|---|
| `%tyracombat_in_combat%` | `yes` or `no` |
| `%tyracombat_seconds%` | Seconds left, or 0 |
| `%tyracombat_opponent%` | The latest opponent, or nothing |

## Building

`mvn package` creates `target/TyraCombat-<version>.jar`. GitHub Actions builds every push, and publishes a release when the version in `pom.xml` is new.
