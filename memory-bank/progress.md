# Progress

## Done
- Existing plugin systems are implemented and wired through `RPGMoodPlugin`; primary systems include scaling/combat, zones/exploration, narrative/journal, and farming/progression.
- SQLite persistence is implemented for player stats/levels, achievements, journal entries, animal state, zone clusters, and zone discoveries.
- JUnit test sources exist for achievement management, player levels, and mob scaling.
- Memory bank initialized from the codebase; implementation details and observed risks are recorded in the memory-bank documents.
- Added `square_map.enabled` (default `true`) to gate SquareMap startup; bundled config documents that changes require a restart. `mvn package` and local Purpur startup with the setting false succeeded.

## Remaining
- SquareMap layer suppression was not directly testable because SquareMap is not installed on the local test server.

## Known status
- Local test server was gracefully stopped; its pre-test config and plugin JAR were restored.
- Git status is available; `test-server/` is ignored by Git, so its report is local-only.