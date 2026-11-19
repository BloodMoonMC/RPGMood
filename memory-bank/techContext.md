# Technical Context

- Build: Maven project, coordinates `com.okereke:rpgmood`; configured final JAR name is `RPGMood-BMC-1.15.1`.
- Language/runtime target: Java release 25 (`maven.compiler.release`).
- Server API: Paper API `26.3.build.242-stable`, provided scope; plugin descriptor uses API version `26.3`.
- Other declared dependencies: PlaceholderAPI 2.11.6 (provided), SquareMap API 1.3.6 (provided), SQLite JDBC 3.54.1.0, bStats Bukkit 3.0.2, and JUnit Jupiter 5.10.2 for tests.
- Maven Compiler, Surefire, and Shade plugins are configured. Shade relocates bStats; SQLite JDBC is packaged through the shaded build. No dependency/build settings were changed for this documentation task.
- Main source package: `com.okereke.rpgmood`. Feature subpackages include `api`, `farming`, `farming.animal`, `farming.animal.listener`, `farming.listener`, `menu`, `mob`, and `storage`.
- Bundled YAML resources: `config.yml`, `farming.yml`, `triggers.yml`, `subzones.yml`, and `plugin.yml`. Zones and death-message content/config are consumed through the runtime configuration system; consult the source resources and managers for authoritative key details.
- SQLite file is `rpgmood.db` under the plugin data folder. `SQLiteDatabase` owns one daemon worker and one JDBC connection, serializes queued operations, enables WAL/NORMAL synchronous mode, and creates schema on startup.
- `query` is synchronous to its caller; `queryAsync` returns a future; `write` queues a transaction without waiting. Journal reads use `queryAsync`; gameplay persistence generally uses queued writes.
- Config reload/merge entry points are `ConfigManager` and `ConfigMerge`; config defaults are merged into existing server files rather than relying only on first-run resource copying.
- Existing tests are JUnit tests under `src/test/java`; the project build command is Maven (`mvn test` or `mvn package`).
- The brief states a different advertised version; the current source of truth is `pom.xml` and `plugin.yml`, both `1.15.0-sqlite`, with Paper API 26.3 configured in Maven.