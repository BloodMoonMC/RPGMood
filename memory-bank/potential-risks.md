# Potential Risks

Observed in the current implementation; this file records findings only and does not propose or apply fixes.

- `SQLiteDatabase.query()` submits work to the database executor and waits with `Future.get()`. Several service constructors call it during startup, so initial database opening/loading/schema reads block the calling thread until complete.
- The single SQLite worker serializes all persistence. A large zone flood-fill or a burst of player/achievement writes can queue substantial database work behind other operations.
- `SQLiteDatabase.close()` waits up to 15 seconds for its worker to terminate. Since shutdown calls it from `onDisable`, queued or slow disk work can extend server shutdown.
- `MobScalingService` can call `World.locateNearestStructure` for configured structure keys on a spawn path. The lookup is cached on a 512-block grid and bounded by cache size, but the first lookup for a grid still occurs synchronously in gameplay processing; the elapsed-time check cannot interrupt an individual API lookup.
- `ZoneClusterService` performs bounded flood-fill and samples biome/surface information through Bukkit world/chunk APIs when a new uncovered area is visited. The configured cap is 576 chunks per cluster; cluster persistence includes a batch of per-chunk rows.
- `AnimalManager.findEntity()` scans every entity in every loaded world for a UUID. It is used from animal-management paths, including environmental/product checks, and may become costly as loaded entity counts grow.
- `AnimalProductTask`, `AnimalFeedTask`, `SeasonTask`, ambient effects, mob aura effects, and smart-aggro behavior run periodically. Their total per-tick cost can scale with tracked animals, players, and entities; `SeasonTask` is scheduled every tick.
- `MobDeathListener` keeps a transient set of mobs that have damaged players. Entries are evicted when those mobs die; entities that never die during the plugin lifetime can leave UUIDs in the set.
- `DeathMessageListener.lastTemplates` is per-player transient state and is removed on quit; it has no separate maximum-size policy for players who remain connected.
- Several stateful services load persisted datasets synchronously at startup into memory (including stats, levels, achievements, animal data, zone clusters, and discoveries). Startup time and memory use grow with database size.
- Build metadata is internally authoritative but may confuse release/version reporting: `pom.xml` and `plugin.yml` say `1.15.0-sqlite`, the configured output JAR is named `RPGMood-BMC-1.15.1`, and the brief mentions `26.1.1` while Maven and `plugin.yml` target Paper API 26.3.