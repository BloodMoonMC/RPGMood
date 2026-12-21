# System Patterns

## Startup and ownership
- `RPGMoodPlugin` is the JavaPlugin entry point and owns manager/service instances exposed through getters. It creates SQLite first, then config and gameplay services, registers commands/listeners, and starts repeating tasks.
- On disable it disables SquareMap integration, flushes achievement state, then closes the database.
- Bukkit event listeners and scheduled tasks coordinate features; Bukkit/world/entity interactions are performed through the plugin’s server-side event/task paths.

## Exploration and zones
- `ZoneListener` filters movement that stays within the same block, then delegates movement to `ZoneManager` and `SubzoneManager`.
- `ZoneManager` resolves configured curated zones and coordinates generated zone names, cooldown/dwell feedback, discovery records, and zone-change effects.
- `ZoneClusterService` provides permanent organic biome-group clusters for uncovered chunks. It flood-fills eligible already-loaded neighboring chunks within configured bounds, caches chunk-to-cluster mappings, and persists clusters/chunks to SQLite. It does not force chunk generation or later grow/merge clusters.
- `ZoneDiscoveryService` caches per-player first discoveries/favorites and persists them; discovery UI and zone commands consume these services. SquareMap is notified of clusters when available.

## Mob progression
- `MobSpawnListener` handles eligible creature spawns: spawn protection is checked first, then `MobScalingService` computes and applies level/stat scaling. Successful scaling feeds mob affixes and advanced AI, then optional announcements.
- Scaling combines configured entity base level with location/difficulty inputs including biome, structures, and nearby players; biome names are normalized. Structure-proximity lookups use a bounded in-memory cache.
- The resulting level is stored on the entity under the `rpgmood:level` persistent-data key for integrations and death processing. `MobDeathListener` uses it for scaled-kill stats, achievements, XP, and configured bonus experience.
- Affix, combat, aura, pack-assist, archery, and smart-aggro behavior is implemented in separate services/listeners/tasks wired by the plugin.

## Shared season and progression
- `farming.SeasonManager` and `SeasonTask` remain in their original package for compatibility. The clock drives seasonal mob behavior and survival day/season achievements; duration is configured by `seasons.days_per_season`.
- Player XP from scaled-mob kills and new zone discoveries remains. Legacy animal-cap perk methods and level-up notifications remain unchanged for compatibility, but `/rpgmood level` no longer displays a husbandry-specific bonus.
- Achievement categories are exploration, combat, survival, and loot. Crop/cooking/animal achievements were removed; RPGLoot and season/survival achievements remain.

## Player narrative and progression
- `DeathMessageListener` records death stats/achievement progress, determines cause, biome, killer, and location context, builds a configured narrative, and fires `PlayerDeathMessageEvent` before setting the server death message. Accepted messages are also appended to the player journal.
- `PlayerJournalService` stores a bounded recent history in SQLite. `/diary` is handled by `DiarioCommand`, which performs an asynchronous query and returns to the server scheduler before opening a written book.
- `PlayerStatsService` and `PlayerLevelService` maintain in-memory state and persist changes to SQLite; achievements cache progress and batch changed rows. Deaths, scaled kills, exploration, and other feature events feed these services.

## Configuration, integrations, and presentation
- `ConfigManager` merges/reloads `config.yml`, `triggers.yml`, and `subzones.yml`. Farming config/runtime behavior is removed; shared season duration is `seasons.days_per_season`.
- Commands are declared in `plugin.yml` and assigned executors by `RPGMoodPlugin`. Menus and listener classes provide GUI flows; `MessageService` centralizes ambient message delivery.
- PlaceholderAPI expansion and bStats metrics are conditionally initialized. SquareMap is optional and exposed through `SquareMapHook`; RPGLoot-related behavior is soft/integration-oriented rather than a declared hard dependency.
- Public Bukkit events under `api` expose scaling, death messages, and zone changes. `PlayerCropHarvestEvent` and `CropQuality` remain for compatibility but the event is no longer fired.