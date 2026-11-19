package com.okereke.rpgmood;

import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-wide leaderboard statistics backed by SQLite and cached for fast reads. */
public class PlayerStatsService {

    private final RPGMoodPlugin plugin;
    private final Map<UUID, MutableStats> stats = new HashMap<>();

    public PlayerStatsService(RPGMoodPlugin plugin) {
        this.plugin = plugin;
        plugin.getDatabase().query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT uuid, name, deaths, zone_changes, highest_mob_level FROM player_stats");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    UUID uuid = UUID.fromString(rows.getString("uuid"));
                    stats.put(uuid, new MutableStats(rows.getString("name"), rows.getInt("deaths"),
                            rows.getInt("zone_changes"), rows.getInt("highest_mob_level")));
                }
            }
            return null;
        });
    }

    public void recordDeath(Player player) {
        MutableStats entry = entry(player);
        entry.deaths++;
        persist(player.getUniqueId(), entry);
    }

    public void recordZoneChange(Player player) {
        MutableStats entry = entry(player);
        entry.zoneChanges++;
        persist(player.getUniqueId(), entry);
    }

    public void recordMobKill(Player player, int level) {
        MutableStats entry = entry(player);
        if (level > entry.highestMobLevel) {
            entry.highestMobLevel = level;
            persist(player.getUniqueId(), entry);
        }
    }

    public List<StatEntry> getTopDeaths(int limit) {
        return getTop(LeaderboardField.DEATHS, limit);
    }

    public List<StatEntry> getTopZoneChanges(int limit) {
        return getTop(LeaderboardField.ZONE_CHANGES, limit);
    }

    public List<StatEntry> getTopMobLevel(int limit) {
        return getTop(LeaderboardField.HIGHEST_MOB_LEVEL, limit);
    }

    private MutableStats entry(Player player) {
        UUID uuid = player.getUniqueId();
        MutableStats entry = stats.computeIfAbsent(uuid, ignored -> new MutableStats(player.getName(), 0, 0, 0));
        entry.name = player.getName();
        return entry;
    }

    private void persist(UUID uuid, MutableStats entry) {
        String name = entry.name;
        int deaths = entry.deaths;
        int zoneChanges = entry.zoneChanges;
        int highestMobLevel = entry.highestMobLevel;
        plugin.getDatabase().write("player stats", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO player_stats(uuid, name, deaths, zone_changes, highest_mob_level) VALUES (?, ?, ?, ?, ?) " +
                            "ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, deaths=excluded.deaths, " +
                            "zone_changes=excluded.zone_changes, highest_mob_level=excluded.highest_mob_level")) {
                statement.setString(1, uuid.toString());
                statement.setString(2, name);
                statement.setInt(3, deaths);
                statement.setInt(4, zoneChanges);
                statement.setInt(5, highestMobLevel);
                statement.executeUpdate();
            }
            return null;
        });
    }

    private List<StatEntry> getTop(LeaderboardField field, int limit) {
        List<StatEntry> entries = new ArrayList<>();
        for (MutableStats value : stats.values()) {
            int score = switch (field) {
                case DEATHS -> value.deaths;
                case ZONE_CHANGES -> value.zoneChanges;
                case HIGHEST_MOB_LEVEL -> value.highestMobLevel;
            };
            if (score > 0) entries.add(new StatEntry(value.name, score));
        }
        entries.sort(Comparator.comparingInt(StatEntry::value).reversed());
        return entries.size() > limit ? new ArrayList<>(entries.subList(0, limit)) : entries;
    }

    private enum LeaderboardField { DEATHS, ZONE_CHANGES, HIGHEST_MOB_LEVEL }

    private static final class MutableStats {
        private String name;
        private int deaths;
        private int zoneChanges;
        private int highestMobLevel;

        private MutableStats(String name, int deaths, int zoneChanges, int highestMobLevel) {
            this.name = name;
            this.deaths = deaths;
            this.zoneChanges = zoneChanges;
            this.highestMobLevel = highestMobLevel;
        }
    }

    public record StatEntry(String name, int value) {}
}
