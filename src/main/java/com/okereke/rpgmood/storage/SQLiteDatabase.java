package com.okereke.rpgmood.storage;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** SQLite access serialized on one worker so Bukkit callbacks never perform disk I/O. */
public final class SQLiteDatabase {
    @FunctionalInterface
    public interface SqlWork<T> { T run(Connection connection) throws Exception; }

    private final JavaPlugin plugin;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "RPGMood-SQLite");
        thread.setDaemon(true);
        return thread;
    });
    private Connection connection;

    public SQLiteDatabase(JavaPlugin plugin) {
        this.plugin = plugin;
        File file = new File(plugin.getDataFolder(), "rpgmood.db");
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs())
            throw new IllegalStateException("Could not create RPGMood data directory: " + parent);
        query(conn -> {
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            configure(connection);
            createSchema(connection);
            return null;
        });
    }

    private void configure(Connection conn) throws SQLException {
        try (Statement s = conn.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA synchronous=NORMAL");
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("PRAGMA busy_timeout=5000");
        }
    }

    private void createSchema(Connection conn) throws SQLException {
        try (Statement s = conn.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS animals (id TEXT PRIMARY KEY, type TEXT NOT NULL, owner_id TEXT NOT NULL, name TEXT NOT NULL, affection REAL NOT NULL, health REAL NOT NULL, hunger REAL NOT NULL, last_fed_day INTEGER NOT NULL, last_product_day INTEGER NOT NULL, last_interaction_day INTEGER NOT NULL, sick INTEGER NOT NULL, inside INTEGER NOT NULL)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_animals_owner ON animals(owner_id)");
            s.execute("CREATE TABLE IF NOT EXISTS zone_clusters (id TEXT PRIMARY KEY, world TEXT NOT NULL, biome_group TEXT NOT NULL, flavor_group TEXT NOT NULL, display_name TEXT NOT NULL, center_x REAL NOT NULL, center_y REAL NOT NULL, center_z REAL NOT NULL, min_chunk_x INTEGER NOT NULL, max_chunk_x INTEGER NOT NULL, min_chunk_z INTEGER NOT NULL, max_chunk_z INTEGER NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS zone_chunks (world TEXT NOT NULL, chunk_x INTEGER NOT NULL, chunk_z INTEGER NOT NULL, cluster_id TEXT NOT NULL, PRIMARY KEY(world, chunk_x, chunk_z), FOREIGN KEY(cluster_id) REFERENCES zone_clusters(id) ON DELETE CASCADE)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_zone_chunks_cluster ON zone_chunks(cluster_id)");
            s.execute("CREATE TABLE IF NOT EXISTS rpgmood_metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
            s.execute("INSERT OR IGNORE INTO rpgmood_metadata(key, value) VALUES ('next_cluster_id', '1')");
            s.execute("CREATE TABLE IF NOT EXISTS player_levels (uuid TEXT PRIMARY KEY, xp INTEGER NOT NULL, level INTEGER NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS player_stats (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, deaths INTEGER NOT NULL DEFAULT 0, zone_changes INTEGER NOT NULL DEFAULT 0, highest_mob_level INTEGER NOT NULL DEFAULT 0)");
            s.execute("CREATE TABLE IF NOT EXISTS zone_discoveries (player_uuid TEXT NOT NULL, zone_key TEXT NOT NULL, display_name TEXT NOT NULL, first_seen INTEGER NOT NULL, favorite INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(player_uuid, zone_key))");
            s.execute("CREATE INDEX IF NOT EXISTS idx_zone_discoveries_player ON zone_discoveries(player_uuid)");
            s.execute("CREATE TABLE IF NOT EXISTS player_journal_entries (id INTEGER PRIMARY KEY AUTOINCREMENT, player_uuid TEXT NOT NULL, entry_time INTEGER NOT NULL, text TEXT NOT NULL)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_journal_player_id ON player_journal_entries(player_uuid, id DESC)");
            s.execute("CREATE TABLE IF NOT EXISTS player_achievements (player_uuid TEXT NOT NULL, achievement_id TEXT NOT NULL, unlocked_at INTEGER NOT NULL, PRIMARY KEY(player_uuid, achievement_id))");
            s.execute("CREATE TABLE IF NOT EXISTS achievement_counters (player_uuid TEXT NOT NULL, progress_key TEXT NOT NULL, value INTEGER NOT NULL, PRIMARY KEY(player_uuid, progress_key))");
            s.execute("CREATE TABLE IF NOT EXISTS achievement_progress_sets (player_uuid TEXT NOT NULL, progress_key TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(player_uuid, progress_key, value))");
        }
    }

    /** Startup reads are serialized with pending writes and return their result to the caller. */
    public <T> T query(SqlWork<T> work) {
        try {
            return executor.submit(() -> work.run(connection)).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while accessing RPGMood SQLite database", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Could not access RPGMood SQLite database", e.getCause());
        }
    }

    /** Runs a read on the serialized database worker without blocking the caller. */
    public <T> CompletableFuture<T> queryAsync(SqlWork<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return work.run(connection);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    /** Enqueues a write transaction; callers do not wait for SQLite or disk. */
    public void write(String description, SqlWork<Void> work) {
        executor.execute(() -> {
            try {
                connection.setAutoCommit(false);
                work.run(connection);
                connection.commit();
            } catch (Exception e) {
                try { connection.rollback(); } catch (SQLException rollbackError) { e.addSuppressed(rollbackError); }
                plugin.getLogger().severe("Could not save " + description + " to rpgmood.db: " + e.getMessage());
            } finally {
                try { connection.setAutoCommit(true); }
                catch (SQLException e) { plugin.getLogger().severe("Could not reset SQLite transaction: " + e.getMessage()); }
            }
        });
    }

    /** Stops accepting writes, drains queued transactions, then closes the connection. */
    public void close() {
        executor.execute(() -> {
            try { if (connection != null) connection.close(); }
            catch (SQLException e) { plugin.getLogger().severe("Could not close RPGMood SQLite database: " + e.getMessage()); }
        });
        executor.shutdown();
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS))
                plugin.getLogger().severe("Timed out waiting for RPGMood SQLite writes to finish");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            plugin.getLogger().severe("Interrupted while closing RPGMood SQLite database");
        }
    }
}
