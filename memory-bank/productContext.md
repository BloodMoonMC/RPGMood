# Product Context

- RPGMood is an ambient RPG progression plugin for Paper servers, adding exploration, combat, narrative, and farming systems around ordinary survival play.
- Its core experience includes biome/structure-sensitive hostile-mob difficulty, persistent personal zone discovery, a readable adventure diary, and contextual death messages.
- Supporting gameplay includes levels, achievements, leaderboards, seasons, crops, recipes, and owned animals.
- Feedback is delivered through configurable chat/action-bar messages, titles, sounds, particles, menus, and written books.
- Optional integrations extend presentation or loot interaction when PlaceholderAPI, SquareMap, or RPGLoot is present; the plugin descriptor declares PlaceholderAPI and SquareMap soft dependencies.
- Player movement and ordinary gameplay events drive exploration and progression. Most player-facing state is immediately cached in memory and persisted to SQLite.
- Configurations are merged with bundled defaults so new keys are introduced while server-owned values are retained.