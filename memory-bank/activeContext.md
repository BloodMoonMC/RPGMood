# Active Context

- Current task: added a restart-required SquareMap integration toggle, defaulting to enabled to preserve existing behavior.
- `square_map.enabled` is read during `RPGMoodPlugin.onEnable()` before creating `SquareMapHook`; disabled mode leaves the hook null while zone clustering and persistence continue.
- The bundled `config.yml` documents that changing the toggle requires a server restart. Existing config files gain the key through the existing `ConfigManager` merge path.
- Build: `mvn package` succeeded. Local Purpur startup succeeded with the toggle false; SquareMap is not installed in the test server, so layer suppression could not be directly observed.
- Test server was gracefully stopped after testing, and its original plugin JAR and config were restored.
- Core brief: `/home/christian/Development/Minecraft/Plugins/RPGMood/memory-bank/projectbrief.md`.
- Main lifecycle is `RPGMoodPlugin`; persistence uses SQLite via `SQLiteDatabase`; config defaults are bundled under `src/main/resources/` and merged at startup.
- Git status is available; this task's tracked changes are the config, startup gate, and memory-bank files.