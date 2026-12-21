# RPGMood

An ambient RPG plugin for Spigot/Paper servers. Scales hostile mobs by distance, biome, and nearby structures, gives players a personal adventure journal, and turns deaths into flavorful, biome-aware narrative messages.

## Features

- **Mob scaling** — hostile mobs gain levels (health, damage, armor, speed) based on distance from spawn, biome, and nearby structures; grants bonus XP on kill, broadcasts an announcement for dangerously high-level spawns, and shows level-tiered particle auras.
- **Adventure journal** — `/diary` opens a personal log of the player's journey.
- **Achievements** — `/rpgmood achievements` tracks exploration, combat, survival, and (if RPGLoot is installed) loot achievements.
- **Leaderboard** — `/rpgmood leaderboard` for top deaths, zone changes, or highest mob level killed.
- **Narrative death messages** — biome-, killer-, and PvP-aware flavor text instead of vanilla death messages.
- **Zones & ambience** — configurable zones with titles, sounds, and particles; ambient time/weather events delivered via action bar or chat.
- **Public API** — `PlayerZoneChangeEvent`, `MobScaleEvent`, and `PlayerDeathMessageEvent` for other plugins to hook into. `PlayerCropHarvestEvent` remains as a compatibility type but is no longer fired.
- Soft-integrates with **PlaceholderAPI** and **WorldGuard**; exposes each mob's level via `PersistentDataContainer` for other plugins to read.

## Installation

1. Place `rpgmood.jar` in your server's `plugins/` folder
2. Restart the server

**Requires:** Paper 26.3 · Java 25+

Dynamic zone clusters, player levels, player statistics, zone discoveries, player journal entries, and achievement progress are stored in `plugins/RPGMood/rpgmood.db` (SQLite). Existing animal rows, if present from older versions, are left untouched. Configuration and other plugin data remain in YAML. The plugin's sidebar scoreboard feature and its `/rpgmood toggle scoreboard` option have been removed.

## Documentation

→ **[Wiki](../../wiki)**

## Configuration

See `config.yml`, `triggers.yml`, and `subzones.yml` in `src/main/resources` for mob scaling, death message, zone, season, and other plugin settings.
