package com.okereke.rpgmood;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Organic, permanently-persisted zone clusters — the Phase 2 replacement for the old fixed
 * 256x256-block dynamic-zone grid. The first time a player reaches a chunk that isn't covered
 * by any curated zones.yml entry or existing cluster, a bounded flood-fill claims every
 * already-loaded neighboring chunk that shares its biome group, assigns it a permanent name
 * (reusing ZoneManager's adjective/noun generator), and persists it in SQLite.
 * Clusters never grow or merge once created, and the flood-fill never forces chunk generation —
 * both deliberate scope simplifications, see the RPGMood Phase 2 design notes.
 */
public class ZoneClusterService {

    /**
     * Public view of a dynamic zone cluster — safe for other packages to read.
     * Every field is an accessor method on the corresponding private {@code Cluster} record field.
     */
    public record ClusterData(String id, String world, String biomeGroup, String displayName,
                              double centerX, double centerY, double centerZ,
                              int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {}

    private final RPGMoodPlugin plugin;

    private int nextId;
    private final Map<String, String> chunkToClusterId = new HashMap<>();   // "world|cx|cz" -> id
    private final Map<String, Cluster> clustersById = new HashMap<>();      // id -> Cluster
    private final Set<String> usedNames = new HashSet<>();                  // never evicted — names are permanent
    private final Map<UUID, Long> lastClusterCreatedAt = new HashMap<>();   // per-player creation throttle

    public ZoneClusterService(RPGMoodPlugin plugin) {
        this.plugin = plugin;
        this.nextId = plugin.getDatabase().query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT value FROM rpgmood_metadata WHERE key='next_cluster_id'");
                 ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Integer.parseInt(rows.getString(1)) : 1;
            }
        });
        loadClusters();
    }

    private void loadClusters() {
        plugin.getDatabase().query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT id, world, biome_group, flavor_group, display_name, center_x, center_y, center_z, " +
                            "min_chunk_x, max_chunk_x, min_chunk_z, max_chunk_z FROM zone_clusters");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    Cluster cluster = new Cluster(rows.getString("id"), rows.getString("world"),
                            rows.getString("biome_group"), rows.getString("flavor_group"), rows.getString("display_name"),
                            rows.getDouble("center_x"), rows.getDouble("center_y"), rows.getDouble("center_z"),
                            rows.getInt("min_chunk_x"), rows.getInt("max_chunk_x"),
                            rows.getInt("min_chunk_z"), rows.getInt("max_chunk_z"));
                    clustersById.put(cluster.id(), cluster);
                    usedNames.add(cluster.displayName());
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT world, chunk_x, chunk_z, cluster_id FROM zone_chunks");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    chunkToClusterId.put(rows.getString("world") + "|" + rows.getInt("chunk_x") + "|" +
                            rows.getInt("chunk_z"), rows.getString("cluster_id"));
                }
            }
            return null;
        });
    }

    /**
     * O(1) on the common "already-known chunk" path. Returns the resolved CLUSTER_ZONE key, or
     * null if the player's current chunk is unknown AND the per-player creation throttle hasn't
     * elapsed yet — callers must treat null as "not resolved this tick," not "no zone."
     */
    public String resolveClusterZone(Player player) {
        Chunk chunk = player.getLocation().getChunk();
        String world = player.getWorld().getName();
        String chunkKey = world + "|" + chunk.getX() + "|" + chunk.getZ();

        String existingId = chunkToClusterId.get(chunkKey);
        if (existingId != null) {
            return ZoneManager.CLUSTER_ZONE_PREFIX + "|" + world + "|" + existingId;
        }

        UUID playerId = player.getUniqueId();
        long now = System.currentTimeMillis();
        long throttleMillis = plugin.getConfigManager().getConfigValues().getLong("dynamic_zones.creation_throttle_ms", 750L);
        Long last = lastClusterCreatedAt.get(playerId);
        if (last != null && now - last < throttleMillis) {
            return null;
        }

        String id = createCluster(player);
        lastClusterCreatedAt.put(playerId, now);
        return ZoneManager.CLUSTER_ZONE_PREFIX + "|" + world + "|" + id;
    }

    public String getDisplayName(String clusterZoneKey) {
        Cluster cluster = clusterFor(clusterZoneKey);
        return cluster != null ? cluster.displayName() : "Unknown Territory";
    }

    public String getBiomeGroup(String clusterZoneKey) {
        Cluster cluster = clusterFor(clusterZoneKey);
        return cluster != null ? cluster.biomeGroup() : "PLAINS";
    }

    /** The (possibly borrowed, via ZoneManager.resolveNamingBiomeGroup) pool this cluster's name/subtitle were drawn from — for display purposes use getBiomeGroup instead, which is always the real biome. */
    public String getFlavorGroup(String clusterZoneKey) {
        Cluster cluster = clusterFor(clusterZoneKey);
        return cluster != null ? cluster.flavorGroup() : "PLAINS";
    }

    /** Representative point for a cluster (its seed chunk's center, at surface height) — used by ZoneDiscoveryService for distance/danger lookups. Null if the cluster's world isn't loaded. */
    public Location getRepresentativeLocation(String clusterZoneKey) {
        Cluster cluster = clusterFor(clusterZoneKey);
        if (cluster == null) {
            return null;
        }
        World world = Bukkit.getWorld(cluster.world());
        if (world == null) {
            return null;
        }
        return new Location(world, cluster.centerX(), cluster.centerY(), cluster.centerZ());
    }

    /** Releases per-player tracking state; call on PlayerQuitEvent to avoid unbounded growth. */
    public void handlePlayerQuit(Player player) {
        lastClusterCreatedAt.remove(player.getUniqueId());
    }

    // ─────────────────────────────────────────────────────────────────
    //  Public read access for SquareMapHook (and other consumers)
    // ─────────────────────────────────────────────────────────────────

    /**
     * Returns an immutable snapshot of every persisted cluster.
     * SquareMapHook iterates this list to register initial markers.
     */
    public java.util.Collection<ClusterData> getAllClusters() {
        java.util.ArrayList<ClusterData> result = new java.util.ArrayList<>(clustersById.size());
        for (Cluster c : clustersById.values()) {
            result.add(toClusterData(c));
        }
        return java.util.Collections.unmodifiableList(result);
    }

    /**
     * Returns a single cluster by its numeric id string, or null if unknown.
     */
    public ClusterData getCluster(String id) {
        Cluster c = clustersById.get(id);
        return c != null ? toClusterData(c) : null;
    }

    private static ClusterData toClusterData(Cluster c) {
        return new ClusterData(c.id(), c.world(), c.biomeGroup(), c.displayName(),
                c.centerX(), c.centerY(), c.centerZ(),
                c.minChunkX(), c.maxChunkX(), c.minChunkZ(), c.maxChunkZ());
    }

    private Cluster clusterFor(String clusterZoneKey) {
        String[] parts = clusterZoneKey.split("\\|");
        if (parts.length != 3 || !parts[0].equals(ZoneManager.CLUSTER_ZONE_PREFIX)) {
            return null;
        }
        return clustersById.get(parts[2]);
    }

    /** Bounded, synchronous, 4-connected flood-fill using only already-loaded chunks — never forces world generation. */
    private String createCluster(Player player) {
        World world = player.getWorld();
        String worldName = world.getName();
        Chunk seed = player.getLocation().getChunk();
        int seedCx = seed.getX();
        int seedCz = seed.getZ();
        // Sampled from the seed chunk's own center, never the player's exact block — guarantees
        // the seed chunk always matches its own membership test (seeding from the player's exact
        // biome could disagree with the chunk's center sample near an internal biome border,
        // permanently stranding that chunk from ever joining a cluster).
        String seedBiomeGroup = sampleChunkBiomeGroup(world, seedCx, seedCz);

        int maxChunks = plugin.getConfigManager().getConfigValues().getInt("dynamic_zones.max_cluster_chunks", 576);

        Set<String> visited = new HashSet<>();
        Deque<int[]> queue = new ArrayDeque<>();
        List<int[]> accepted = new ArrayList<>();
        visited.add(seedCx + "," + seedCz);
        queue.add(new int[]{seedCx, seedCz});

        int minCx = seedCx, maxCx = seedCx, minCz = seedCz, maxCz = seedCz;

        while (!queue.isEmpty() && accepted.size() < maxChunks) {
            int[] cur = queue.poll();
            int cx = cur[0];
            int cz = cur[1];
            if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }
            // Each chunk belongs to at most one persisted cluster. Treat an existing cluster as
            // a flood-fill boundary so a later cluster cannot claim overlapping chunk rows.
            if (chunkToClusterId.containsKey(worldName + "|" + cx + "|" + cz)) {
                continue;
            }
            if (!sampleChunkBiomeGroup(world, cx, cz).equals(seedBiomeGroup)) {
                continue;
            }

            accepted.add(cur);
            minCx = Math.min(minCx, cx);
            maxCx = Math.max(maxCx, cx);
            minCz = Math.min(minCz, cz);
            maxCz = Math.max(maxCz, cz);

            int[][] neighbors = {{cx + 1, cz}, {cx - 1, cz}, {cx, cz + 1}, {cx, cz - 1}};
            for (int[] n : neighbors) {
                if (visited.add(n[0] + "," + n[1])) {
                    queue.add(n);
                }
            }
        }
        // accepted is always non-empty: the seed chunk is tested against a biome group sampled
        // from itself, so it always passes its own membership check.

        String id = String.valueOf(nextId++);
        double centerX = seedCx * 16.0 + 8.0;
        double centerZ = seedCz * 16.0 + 8.0;
        double centerY = world.getHighestBlockYAt((int) centerX, (int) centerZ);

        // Which existing pool to borrow the name/subtitle from — the real biomeGroup above stays
        // the source of truth for flood-fill membership and for anything displaying "what biome
        // is this" (e.g. /rpgmood zones); this is purely a naming-flavor choice, computed once
        // here and persisted so it never needs re-sampling on every future title render.
        String seedRawBiome = world.getBiome((int) centerX, (int) centerY, (int) centerZ).name().toUpperCase(Locale.ROOT);
        String flavorGroup = ZoneManager.resolveNamingBiomeGroup(seedRawBiome,
                world.getTemperature((int) centerX, (int) centerY, (int) centerZ),
                world.getHumidity((int) centerX, (int) centerY, (int) centerZ));

        String seedKeyForNaming = ZoneManager.CLUSTER_ZONE_PREFIX + "|" + worldName + "|" + id;
        String displayName = plugin.getZoneManager().createUniqueZoneName(flavorGroup, seedKeyForNaming, usedNames::contains);
        usedNames.add(displayName);

        Cluster cluster = new Cluster(id, worldName, seedBiomeGroup, flavorGroup, displayName,
                centerX, centerY, centerZ, minCx, maxCx, minCz, maxCz);
        clustersById.put(id, cluster);

        List<String> chunkStrings = new ArrayList<>(accepted.size());
        for (int[] coord : accepted) {
            chunkToClusterId.put(worldName + "|" + coord[0] + "|" + coord[1], id);
            chunkStrings.add(coord[0] + "," + coord[1]);
        }

        persistCluster(id, cluster, chunkStrings);
        if (plugin.getSquareMapHook() != null) {
            plugin.getSquareMapHook().onClusterCreated(toClusterData(cluster));
        }
        return id;
    }

    /** Samples a chunk's biome group at its own center, at its own surface height — never a Y borrowed from another chunk, so hilly terrain near the seed doesn't corrupt membership. */
    private String sampleChunkBiomeGroup(World world, int chunkX, int chunkZ) {
        int x = chunkX * 16 + 8;
        int z = chunkZ * 16 + 8;
        int y = world.getHighestBlockYAt(x, z);
        return ZoneManager.normalizeBiomeGroup(world.getBiome(x, y, z).name().toUpperCase(Locale.ROOT));
    }

    private void persistCluster(String id, Cluster cluster, List<String> chunkStrings) {
        plugin.getDatabase().write("dynamic zone cluster", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO zone_clusters(id,world,biome_group,flavor_group,display_name,center_x,center_y,center_z,min_chunk_x,max_chunk_x,min_chunk_z,max_chunk_z) " +
                            "VALUES(?,?,?,?,?,?,?,?,?,?,?,?)")) {
                statement.setString(1, id); statement.setString(2, cluster.world());
                statement.setString(3, cluster.biomeGroup()); statement.setString(4, cluster.flavorGroup());
                statement.setString(5, cluster.displayName()); statement.setDouble(6, cluster.centerX());
                statement.setDouble(7, cluster.centerY()); statement.setDouble(8, cluster.centerZ());
                statement.setInt(9, cluster.minChunkX()); statement.setInt(10, cluster.maxChunkX());
                statement.setInt(11, cluster.minChunkZ()); statement.setInt(12, cluster.maxChunkZ());
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO zone_chunks(world,chunk_x,chunk_z,cluster_id) VALUES(?,?,?,?)")) {
                for (String coords : chunkStrings) {
                    String[] xz = coords.split(",");
                    statement.setString(1, cluster.world()); statement.setInt(2, Integer.parseInt(xz[0]));
                    statement.setInt(3, Integer.parseInt(xz[1])); statement.setString(4, id);
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE rpgmood_metadata SET value=? WHERE key='next_cluster_id'")) {
                statement.setString(1, String.valueOf(nextId));
                statement.executeUpdate();
            }
            return null;
        });
    }

    private record Cluster(String id, String world, String biomeGroup, String flavorGroup, String displayName,
                            double centerX, double centerY, double centerZ,
                            int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {}
}
