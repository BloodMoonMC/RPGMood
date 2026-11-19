# Active Context

- Current task: initialize project memory-bank documentation from the existing implementation; no source changes are part of this task.
- Core brief: `/mnt/2tb_hdd/NextCloud/Development/Minecraft/RPGMood/memory-bank/projectbrief.md`.
- Main lifecycle and feature wiring: `RPGMoodPlugin`; main package is `com.okereke.rpgmood`, with `mob`, `farming`, `farming.animal`, `menu`, `storage`, and `api` subpackages.
- Persistence is SQLite in `plugins/RPGMood/rpgmood.db`, accessed through `SQLiteDatabase`; gameplay state uses in-memory caches and queued database writes.
- Configuration defaults live in `src/main/resources/`; runtime config, triggers, and subzones are merged/reloaded by `ConfigManager`, while farming defaults are merged by the plugin entry point.
- The build declares Java release 25 and Paper API `26.3.build.242-stable`; `plugin.yml` declares API version `26.3`.
- Areas documented include mob scaling, death/journal flow, zone discovery/clusters, persistence relationships, optional integrations, and observed operational/performance risks.
- Working-tree/git status could not be checked because the project directory is not inside a Git repository.