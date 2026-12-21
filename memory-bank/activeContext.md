# Active Context

- Current state: on `master`, release metadata is `1.16.2`; the verified artifact is `target/RPGMood-BMC-1.16.2.jar`.
- The active Git branch is `master`; farming and animal-husbandry gameplay is absent in the merged source.
- Main lifecycle and feature wiring: `RPGMoodPlugin`; packages include `mob`, `farming` (shared season cycle and compatibility type), `menu`, `storage`, and `api`.
- Persistence uses SQLite through `SQLiteDatabase`; configuration defaults and reloads are managed by `ConfigManager` and `ConfigMerge`.
- Build target remains Java 25 and Paper API `26.3.build.242-stable`; only project/plugin release version and output JAR name are changing.
- Animal-husbandry listeners, tasks, commands, menus, and runtime tracking are absent on this branch. Legacy animal rows remain dormant in existing databases.
- `mvn clean package` passed all 29 tests. RPGMood 1.16.2 and RPGLoot 0.9.6 loaded on local Purpur 26.3, reached `Done`, and shut down gracefully. Original test-server plugin JAR/configs were restored; details are in `test-server/report.md`.