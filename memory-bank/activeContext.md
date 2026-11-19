# Active Context

- Current task: remove farming and animal-husbandry gameplay while preserving all mob behavior, seasonal mob behavior, RPGLoot integration, zones, and unrelated progression.
- Core brief: `/mnt/2tb_hdd/NextCloud/Development/Minecraft/RPGMood/memory-bank/projectbrief.md`.
- Main lifecycle and feature wiring: `RPGMoodPlugin`; main package is `com.okereke.rpgmood`, with `mob`, `farming` (season cycle and legacy public API type), `menu`, `storage`, and `api` subpackages.
- Persistence is SQLite in `plugins/RPGMood/rpgmood.db`, accessed through `SQLiteDatabase`; gameplay state uses in-memory caches and queued database writes.
- Configuration defaults live in `src/main/resources/`; runtime config, triggers, and subzones are merged/reloaded by `ConfigManager`. Season duration is `seasons.days_per_season`.
- The build declares Java release 25 and Paper API `26.3.build.242-stable`; `plugin.yml` declares API version `26.3`.
- Farming/animal handlers, tasks, commands, menus, achievements, bundled config, and husbandry-only `/rpgmood level` display are removed. Legacy animal/farming-achievement rows remain dormant; obsolete IDs do not inflate displayed totals. The legacy animal-cap API and level-up notification remain unchanged.
- Mob scaling, affixes, AI/combat, spawn protection, announcements/rewards, RPGLoot integration, seasonal mob effects, zone discovery, death messages, and unrelated progression remain wired.
- The latest clean build passed with 29 tests. Confirm the test-server JAR checksum matches the final build before recording runtime validation in `test-server/report.md`.