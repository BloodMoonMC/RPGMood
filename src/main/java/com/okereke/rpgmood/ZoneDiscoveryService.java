package com.okereke.rpgmood;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Player zone discoveries backed by indexed SQLite rows and an in-memory per-player lookup. */
public class ZoneDiscoveryService {

    private final RPGMoodPlugin plugin;
    private final Map<UUID, LinkedHashMap<String, DiscoveredZone>> discoveries = new LinkedHashMap<>();

    public ZoneDiscoveryService(RPGMoodPlugin plugin) {
        this.plugin = plugin;
        plugin.getDatabase().query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT player_uuid, zone_key, display_name, first_seen, favorite " +
                            "FROM zone_discoveries ORDER BY first_seen");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    UUID playerId = UUID.fromString(rows.getString("player_uuid"));
                    DiscoveredZone zone = new DiscoveredZone(rows.getString("zone_key"),
                            rows.getString("display_name"), rows.getLong("first_seen"), rows.getInt("favorite") != 0);
                    discoveries.computeIfAbsent(playerId, ignored -> new LinkedHashMap<>()).put(zone.key(), zone);
                }
            }
            return null;
        });
    }

    /** Records first discovery of a zone for this player, if not already recorded. */
    public void recordDiscovery(Player player, String zoneKey, String displayName) {
        UUID playerId = player.getUniqueId();
        LinkedHashMap<String, DiscoveredZone> playerDiscoveries = discoveries.computeIfAbsent(playerId, ignored -> new LinkedHashMap<>());
        if (playerDiscoveries.containsKey(zoneKey)) return;

        DiscoveredZone zone = new DiscoveredZone(zoneKey, displayName, System.currentTimeMillis(), false);
        playerDiscoveries.put(zoneKey, zone);
        plugin.getDatabase().write("zone discovery", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT OR IGNORE INTO zone_discoveries(player_uuid, zone_key, display_name, first_seen, favorite) " +
                            "VALUES (?, ?, ?, ?, 0)")) {
                statement.setString(1, playerId.toString());
                statement.setString(2, zone.key());
                statement.setString(3, zone.display());
                statement.setLong(4, zone.firstSeenMillis());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public List<DiscoveredZone> getDiscoveries(Player player) {
        Map<String, DiscoveredZone> playerDiscoveries = discoveries.get(player.getUniqueId());
        return playerDiscoveries == null ? List.of() : new ArrayList<>(playerDiscoveries.values());
    }

    public boolean hasDiscovered(Player player, String zoneKey) {
        Map<String, DiscoveredZone> playerDiscoveries = discoveries.get(player.getUniqueId());
        return playerDiscoveries != null && playerDiscoveries.containsKey(zoneKey);
    }

    /** Toggles the favorite flag for a discovered zone by display name (case-insensitive). */
    public Boolean toggleFavorite(Player player, String displayName) {
        UUID playerId = player.getUniqueId();
        LinkedHashMap<String, DiscoveredZone> playerDiscoveries = discoveries.get(playerId);
        if (playerDiscoveries == null) return null;

        for (Map.Entry<String, DiscoveredZone> item : playerDiscoveries.entrySet()) {
            DiscoveredZone zone = item.getValue();
            if (displayName.equalsIgnoreCase(zone.display())) {
                DiscoveredZone updated = new DiscoveredZone(zone.key(), zone.display(), zone.firstSeenMillis(), !zone.favorite());
                item.setValue(updated);
                plugin.getDatabase().write("zone favorite", connection -> {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "UPDATE zone_discoveries SET favorite=? WHERE player_uuid=? AND zone_key=?")) {
                        statement.setInt(1, updated.favorite() ? 1 : 0);
                        statement.setString(2, playerId.toString());
                        statement.setString(3, updated.key());
                        statement.executeUpdate();
                    }
                    return null;
                });
                return updated.favorite();
            }
        }
        return null;
    }

    /** Biome group for a discovered zone key — read from ZoneClusterService, "—" for anything else. */
    public String biomeOf(String zoneKey) {
        if (zoneKey.startsWith(ZoneManager.CLUSTER_ZONE_PREFIX)) {
            return plugin.getZoneClusterService().getBiomeGroup(zoneKey);
        }
        return "—";
    }

    /** Current danger level for a discovered zone, or null if it can't be computed. */
    public Integer dangerLevelOf(Player player, String zoneKey) {
        Location location = approximateLocation(zoneKey);
        if (location == null) return null;
        int baseLevel = plugin.getMobScalingService().getBaseLevel(EntityType.ZOMBIE);
        return plugin.getMobScalingService().calculateLevelAt(location, baseLevel);
    }

    /** Distance to the nearest discovered zone with a reconstructable location, or null if none qualify. */
    public Double distanceToNearestDiscoveredZone(Player player) {
        double best = Double.MAX_VALUE;
        for (DiscoveredZone zone : getDiscoveries(player)) {
            Location location = approximateLocation(zone.key());
            if (location == null) continue;
            double distance = player.getLocation().distance(location);
            if (distance > 8.0 && distance < best) best = distance;
        }
        return best == Double.MAX_VALUE ? null : best;
    }

    private Location approximateLocation(String zoneKey) {
        if (!zoneKey.startsWith(ZoneManager.CLUSTER_ZONE_PREFIX)) return null;
        return plugin.getZoneClusterService().getRepresentativeLocation(zoneKey);
    }

    /** Legacy cleanup retained for the one-time pre-cluster upgrade path. */
    public void purgeLegacyDynamicZoneDiscoveries() {
        List<UUID> affectedPlayers = new ArrayList<>();
        for (Map.Entry<UUID, LinkedHashMap<String, DiscoveredZone>> playerEntry : discoveries.entrySet()) {
            boolean changed = playerEntry.getValue().entrySet().removeIf(entry -> entry.getKey().startsWith("DYNAMIC_ZONE"));
            if (changed) affectedPlayers.add(playerEntry.getKey());
        }
        if (affectedPlayers.isEmpty()) return;
        plugin.getDatabase().write("legacy zone discovery cleanup", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM zone_discoveries WHERE player_uuid=? AND zone_key LIKE 'DYNAMIC_ZONE%'")) {
                for (UUID playerId : affectedPlayers) {
                    statement.setString(1, playerId.toString());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    public record DiscoveredZone(String key, String display, long firstSeenMillis, boolean favorite) {}
}
