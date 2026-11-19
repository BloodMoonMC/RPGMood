package com.okereke.rpgmood;

import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
/** Stores each player's most recent adventure journal entries in SQLite. */
public class PlayerJournalService {

    private static final int MAX_ENTRIES_PER_PLAYER = 50;

    private final RPGMoodPlugin plugin;

    public PlayerJournalService(RPGMoodPlugin plugin) {
        this.plugin = plugin;
    }

    public void addEntry(Player player, String text) {
        if (player != null) addEntry(player.getUniqueId(), text);
    }

    /** Adds an entry and trims older rows in the same background transaction. */
    public void addEntry(UUID playerId, String text) {
        if (playerId == null || text == null || text.isBlank()) return;
        long timestamp = System.currentTimeMillis();
        plugin.getDatabase().write("player journal entry", connection -> {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO player_journal_entries(player_uuid, entry_time, text) VALUES (?, ?, ?)")) {
                insert.setString(1, playerId.toString());
                insert.setLong(2, timestamp);
                insert.setString(3, text);
                insert.executeUpdate();
            }
            try (PreparedStatement trim = connection.prepareStatement(
                    "DELETE FROM player_journal_entries WHERE player_uuid=? AND id NOT IN " +
                            "(SELECT id FROM player_journal_entries WHERE player_uuid=? ORDER BY id DESC LIMIT ?)")) {
                trim.setString(1, playerId.toString());
                trim.setString(2, playerId.toString());
                trim.setInt(3, MAX_ENTRIES_PER_PLAYER);
                trim.executeUpdate();
            }
            return null;
        });
    }

    /** Returns up to 50 entries, most recent first, without blocking the server thread. */
    public CompletableFuture<List<Entry>> getRecentEntries(UUID playerId) {
        return plugin.getDatabase().queryAsync(connection -> {
            List<Entry> entries = new ArrayList<>(MAX_ENTRIES_PER_PLAYER);
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT entry_time, text FROM player_journal_entries WHERE player_uuid=? ORDER BY id DESC LIMIT ?")) {
                statement.setString(1, playerId.toString());
                statement.setInt(2, MAX_ENTRIES_PER_PLAYER);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) entries.add(new Entry(rows.getLong("entry_time"), rows.getString("text")));
                }
            }
            return entries;
        });
    }

    public record Entry(long timeMillis, String text) {}
}
