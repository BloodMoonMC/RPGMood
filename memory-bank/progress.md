# Progress

## Done
- Farming/cooking/animal gameplay, commands, menus, listeners/tasks, feature achievements, and bundled configuration removed; requested unrelated systems remain wired.
- SQLite persistence remains for stats/levels, achievements, journal entries, zone clusters, and discoveries. Legacy animal rows remain dormant and are not loaded by this version.
- Final `mvn clean package` passed (29 tests). Test-server validation details, including deployed-JAR checksum, are in `test-server/report.md`.
- Release metadata updated to `1.16.1`; `mvn clean package` passed 29 tests, the JAR was verified and loaded on the local Purpur test server, and original test-server plugin files were restored.
- Memory bank updated to document the post-removal state and remaining risks.

## Remaining
- No requested implementation work remains.