# Active Context

- Current state: project/plugin release metadata is `1.16.1`; the verified Maven artifact is `target/RPGMood-BMC-1.16.1.jar`.
- The active Git branch is `remove-farming`; its current source has farming and animal-husbandry gameplay removed.
- Main lifecycle and feature wiring: `RPGMoodPlugin`; packages include `mob`, `farming` (shared season cycle and compatibility type), `menu`, `storage`, and `api`.
- Persistence uses SQLite through `SQLiteDatabase`; configuration defaults and reloads are managed by `ConfigManager` and `ConfigMerge`.
- Build target remains Java 25 and Paper API `26.3.build.242-stable`; the project/plugin version and output JAR name were updated without changing build dependencies or compiler settings.
- Animal-husbandry listeners, tasks, commands, menus, and runtime tracking are absent on this branch. Legacy animal rows remain dormant in existing databases.
- `mvn clean package` passed all 29 tests. Local Purpur 26.3 startup loaded RPGMood 1.16.1 and RPGLoot 0.9.6, reached `Done`, and shut down gracefully. Original test-server plugin JAR/configs were restored; see `test-server/report.md` for hashes and details.