package com.okereke.rpgmood;

import com.okereke.rpgmood.farming.CropQuality;
import com.okereke.rpgmood.farming.SeasonManager;
import com.okereke.rpgmood.farming.animal.AnimalType;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks and persists player achievements related to exploration, combat, farming, survival,
 * and (softly) RPGLoot loot. Hot progress checks use an in-memory cache; only changed achievement
 * rows are batched to SQLite, avoiding disk work in combat, movement, and farming callbacks.
 */
public class AchievementManager {

    public enum Category { EXPLORATION, COMBAT, SURVIVAL, FARMING, LOOT }

    public record Achievement(String id, String name, String description, String icon, Category category) {}

    /** Ordered (not a Set) so display order is stable rather than JVM-dependent. */
    public static final List<Achievement> ALL_ACHIEVEMENTS = List.of(
            // -- Exploration --
            new Achievement("first_steps", "First Steps", "Enter your first zone", "🚶", Category.EXPLORATION),
            new Achievement("world_explorer", "World Explorer", "Discover 10 different zones", "🗺️", Category.EXPLORATION),
            new Achievement("seasoned_traveler", "Seasoned Traveler", "Discover 25 different zones", "🌍", Category.EXPLORATION),
            new Achievement("void_walker", "Void Walker", "Survive the End", "🌌", Category.EXPLORATION),
            // -- Combat --
            new Achievement("slayer_initiate", "Slayer Initiate", "Kill 10 scaled mobs", "⚔️", Category.COMBAT),
            new Achievement("slayer_veteran", "Slayer Veteran", "Kill 100 scaled mobs", "🗡️", Category.COMBAT),
            new Achievement("slayer_legend", "Slayer Legend", "Kill 500 scaled mobs", "👑", Category.COMBAT),
            new Achievement("danger_seeker", "Danger Seeker", "Kill a level 30+ mob", "🔥", Category.COMBAT),
            new Achievement("untouchable", "Untouchable", "Kill a level 20+ mob without taking damage from it", "🥷", Category.COMBAT),
            new Achievement("godslayer", "Godslayer", "Kill the Warden, Wither, Elder Guardian, and Ender Dragon", "🏆", Category.COMBAT),
            new Achievement("overkill", "Overkill", "Kill a level 30+ mob that drops a Legendary item", "🎯", Category.COMBAT),
            // -- Survival --
            new Achievement("immortal", "Immortal", "Survive 24 MC days without dying", "⭐", Category.SURVIVAL),
            new Achievement("night_owl", "Night Owl", "Survive 30 nights", "🦉", Category.SURVIVAL),
            new Achievement("storm_chaser", "Storm Chaser", "Get struck by lightning and survive", "🌪️", Category.SURVIVAL),
            new Achievement("death_tourist", "Death Tourist", "Die in 8 different biomes", "💀", Category.SURVIVAL),
            // -- Farming --
            new Achievement("farmer", "Farmer", "Harvest 50 crops", "🌾", Category.FARMING),
            new Achievement("master_farmer", "Master Farmer", "Harvest a Gold-quality crop", "🌟", Category.FARMING),
            new Achievement("chef", "Chef", "Cook 10 recipes", "🍳", Category.FARMING),
            new Achievement("gourmet", "Gourmet", "Cook all recipes", "👨‍🍳", Category.FARMING),
            new Achievement("seasons_first", "First of the Season", "Witness a season change", "🌸", Category.FARMING),
            new Achievement("four_seasons", "Four Seasons", "Witness all 4 seasons change", "🌈", Category.FARMING),
            new Achievement("noahs_ark", "Noah's Ark", "Own one of every animal type", "🐄", Category.FARMING),
            new Achievement("beloved", "Beloved", "Get any animal to max affection", "💕", Category.FARMING),
            new Achievement("green_thumb", "Green Thumb", "Harvest a Gold-quality crop of every crop type", "🏵️", Category.FARMING),
            // -- Loot (RPGLoot integration — unreachable if RPGLoot isn't installed) --
            new Achievement("legendary_hunter", "Legendary Hunter", "Obtain your first Legendary-rarity item", "💎", Category.LOOT),
            new Achievement("relic_bearer", "Relic Bearer", "Obtain your first Artifact", "🗝️", Category.LOOT),
            new Achievement("godslayers_arsenal", "Godslayer's Arsenal", "Obtain all 4 Artifacts", "🔱", Category.LOOT),
            new Achievement("matching_set", "Matching Set", "Have a full 5-piece set active", "🎽", Category.LOOT),
            new Achievement("head_to_toe", "Head to Toe", "Have a full 5-piece Legendary set active", "💫", Category.LOOT),
            new Achievement("dressed_to_kill", "Dressed to Kill", "Have Legendary gear in all 5 equipment slots", "🛡️", Category.LOOT)
    );

    private static final Set<String> BOSS_TYPES = Set.of("WARDEN", "WITHER", "ELDER_GUARDIAN", "ENDER_DRAGON");
    private static final long SAVE_DELAY_TICKS = 100L; // ~5 seconds debounce

    private final RPGMoodPlugin plugin;
    private final Map<UUID, PlayerProgress> progressByPlayer = new HashMap<>();
    private final Set<UUID> dirtyPlayers = new LinkedHashSet<>();
    private boolean saveScheduled = false;

    public AchievementManager(RPGMoodPlugin plugin) {
        this.plugin = plugin;
        loadAll();
    }

    /** Flushes pending changes, then reloads the cached state from SQLite. */
    public void reload() {
        flush();
        loadAll();
    }

    private void loadAll() {
        progressByPlayer.clear();
        plugin.getDatabase().query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT player_uuid, achievement_id, unlocked_at FROM player_achievements ORDER BY unlocked_at, achievement_id");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    PlayerProgress progress = progressFor(UUID.fromString(rows.getString("player_uuid")));
                    progress.unlocked.put(rows.getString("achievement_id"), rows.getLong("unlocked_at"));
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT player_uuid, progress_key, value FROM achievement_counters");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    PlayerProgress progress = progressFor(UUID.fromString(rows.getString("player_uuid")));
                    progress.counters.put(rows.getString("progress_key"), rows.getInt("value"));
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT player_uuid, progress_key, value FROM achievement_progress_sets ORDER BY rowid");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    PlayerProgress progress = progressFor(UUID.fromString(rows.getString("player_uuid")));
                    progress.sets.computeIfAbsent(rows.getString("progress_key"), ignored -> new LinkedHashSet<>())
                            .add(rows.getString("value"));
                }
            }
            return null;
        });
        dirtyPlayers.clear();
        saveScheduled = false;
    }

    // -- Unlocking --

    /** Unlocks an achievement for a player if they haven't already earned it. Returns true if newly unlocked. */
    public boolean unlock(Player player, String achievementId) {
        PlayerProgress progress = progressFor(player);
        if (progress.unlocked.containsKey(achievementId)) return false;
        long unlockedAt = System.currentTimeMillis();
        progress.unlocked.put(achievementId, unlockedAt);
        progress.dirtyUnlocks.put(achievementId, unlockedAt);
        markDirty(player.getUniqueId());

        Achievement ach = ALL_ACHIEVEMENTS.stream()
                .filter(a -> a.id().equals(achievementId))
                .findFirst().orElse(null);

        if (ach != null) {
            plugin.getMessageService().sendChat(player, "§6✨ Achievement Unlocked! §e" + ach.icon() + " " + ach.name());
            plugin.getMessageService().sendChat(player, "§7  " + ach.description());
            plugin.getPlayerJournalService().addEntry(player, "Achievement: " + ach.icon() + " " + ach.name());
        }

        return true;
    }

    public boolean hasUnlocked(Player player, String achievementId) {
        return progressFor(player).unlocked.containsKey(achievementId);
    }

    /** Returns a map of unlocked achievement id -> unlock timestamp for the player. */
    public Map<String, Long> getPlayerAchievements(Player player) {
        return new LinkedHashMap<>(progressFor(player).unlocked);
    }

    public int getUnlockedCount(Player player) {
        return getPlayerAchievements(player).size();
    }

    // -- Progress events --

    /** Called on every scaled-mob kill. Tracks cumulative kills for the slayer tiers and checks danger_seeker directly. */
    public void onScaledMobKill(Player killer, int level) {
        int count = incrementProgress(killer, "scaled_kills");
        for (String id : achievementsForCount(count, new int[]{10, 100, 500},
                new String[]{"slayer_initiate", "slayer_veteran", "slayer_legend"})) {
            unlock(killer, id);
        }
        if (level >= 30) {
            unlock(killer, "danger_seeker");
        }
    }

    /** Called when a level 30+ scaled mob's drops are finalized. Unlocks overkill if a Legendary RPGLoot item is among them. */
    public void onScaledMobKillWithDrops(Player killer, int level, List<ItemStack> drops) {
        if (level < 30 || drops == null) return;
        for (ItemStack drop : drops) {
            if ("LEGENDARY".equals(RPGLootIntegration.getRarity(drop))) {
                unlock(killer, "overkill");
                return;
            }
        }
    }

    /** Called when a level 20+ scaled mob is killed without ever having damaged its killer. */
    public void onUndamagedKill(Player killer, int level) {
        if (level >= 20) {
            unlock(killer, "untouchable");
        }
    }

    /** Called on any kill of one of the four major bosses, scaled or not. Tracks distinct bosses for godslayer. */
    public void onBossKilled(Player killer, EntityType type) {
        if (!BOSS_TYPES.contains(type.name())) return;
        List<String> bossesKilled = addToProgressSet(killer, "bosses_killed", type.name());
        if (bossesKilled.size() >= BOSS_TYPES.size()) {
            unlock(killer, "godslayer");
        }
    }

    /** Called on every confirmed zone change. Tracks distinct zones for first_steps/world_explorer/seasoned_traveler and checks void_walker. */
    public void onZoneVisited(Player player, String zoneKey) {
        List<String> visited = addToProgressSet(player, "zones_visited", zoneKey);

        for (String id : achievementsForCount(visited.size(), new int[]{1, 10, 25},
                new String[]{"first_steps", "world_explorer", "seasoned_traveler"})) {
            unlock(player, id);
        }

        if (player.getWorld().getEnvironment() == World.Environment.THE_END) {
            unlock(player, "void_walker");
        }
    }

    /** Called on every crop harvest. Tracks cumulative harvests for farmer, and distinct Gold-quality crop types for green_thumb. */
    public void onCropHarvested(Player player, String cropType, CropQuality quality) {
        int count = incrementProgress(player, "crop_harvests");
        for (String id : achievementsForCount(count, new int[]{50}, new String[]{"farmer"})) {
            unlock(player, id);
        }
        if (quality == CropQuality.GOLD) {
            unlock(player, "master_farmer");
            List<String> goldTypes = addToProgressSet(player, "gold_crop_types", cropType);
            int totalCropTypes = plugin.getCropManager().getCropDefinitions().size();
            if (totalCropTypes > 0 && goldTypes.size() >= totalCropTypes) {
                unlock(player, "green_thumb");
            }
        }
    }

    /** Called after a player newly discovers a recipe. Compares against the total recipe count for chef/gourmet. */
    public void onRecipeDiscovered(Player player, int discoveredCount, int totalRecipes) {
        for (String id : achievementsForCount(discoveredCount, new int[]{10}, new String[]{"chef"})) {
            unlock(player, id);
        }
        if (totalRecipes > 0 && discoveredCount >= totalRecipes) {
            unlock(player, "gourmet");
        }
    }

    /** Called when a player claims (befriends or breeds) an animal. Tracks distinct animal types owned for noahs_ark. */
    public void onAnimalClaimed(Player player, AnimalType type) {
        List<String> owned = addToProgressSet(player, "animal_types_owned", type.name());
        if (owned.size() >= AnimalType.values().length) {
            unlock(player, "noahs_ark");
        }
    }

    /** Called whenever an animal's affection changes. Unlocks beloved if it reached max (5 hearts). */
    public void onAnimalMaxAffection(Player player) {
        unlock(player, "beloved");
    }

    /** Called once per season change from SeasonManager.advanceDay(). Unlocks seasons_first and tracks distinct seasons for four_seasons. */
    public void onSeasonChanged(SeasonManager.Season season) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            unlock(player, "seasons_first");
            List<String> seasons = addToProgressSet(player, "seasons_witnessed", season.name());
            if (seasons.size() >= SeasonManager.Season.values().length) {
                unlock(player, "four_seasons");
            }
        }
    }

    /** Called after a lightning strike damages a player who survives it. */
    public void onLightningSurvived(Player player) {
        unlock(player, "storm_chaser");
    }

    /** Called on player death. Tracks distinct death biomes for death_tourist. */
    public void onPlayerDeathInBiome(Player player, String biomeKey) {
        List<String> biomes = addToProgressSet(player, "death_biomes", biomeKey);
        if (biomes.size() >= 8) {
            unlock(player, "death_tourist");
        }
    }

    /** Called once per in-game day (24000 ticks) from SeasonManager.advanceDay(). Ticks night/survival counters for all online players. */
    public void onGlobalDayPassed() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            int nights = incrementProgress(player, "nights_survived");
            for (String id : achievementsForCount(nights, new int[]{30}, new String[]{"night_owl"})) {
                unlock(player, id);
            }

            int daysSinceDeath = incrementProgress(player, "days_since_death");
            for (String id : achievementsForCount(daysSinceDeath, new int[]{24}, new String[]{"immortal"})) {
                unlock(player, id);
            }
        }
    }

    /** Resets the immortal-streak counter for a player. Called on death. */
    public void resetDeathStreak(Player player) {
        PlayerProgress progress = progressFor(player);
        progress.counters.put("days_since_death", 0);
        progress.dirtyCounters.put("days_since_death", 0);
        markDirty(player.getUniqueId());
    }

    // -- RPGLoot integration (soft — no-ops harmlessly if RPGLoot isn't installed) --

    /** Called when a player picks up or equips an item; reads RPGLoot's PDC tags if present. */
    public void onRPGLootItemFound(Player player, ItemStack item) {
        if (item == null) return;

        if ("LEGENDARY".equals(RPGLootIntegration.getRarity(item))) {
            unlock(player, "legendary_hunter");
        }

        String artifactId = RPGLootIntegration.getArtifactId(item);
        if (artifactId != null) {
            unlock(player, "relic_bearer");
            List<String> found = addToProgressSet(player, "artifacts_found", artifactId);
            if (found.size() >= 4) {
                unlock(player, "godslayers_arsenal");
            }
        }
    }

    /** Called on armor/held-item changes. Checks RPGLoot's active-set state and a full-Legendary loadout. */
    public void onEquipmentChanged(Player player) {
        String activeSetRarity = RPGLootIntegration.getActiveSetRarity(player);
        if (activeSetRarity != null) {
            unlock(player, "matching_set");
            if ("LEGENDARY".equals(activeSetRarity)) {
                unlock(player, "head_to_toe");
            }
        }

        PlayerInventory inv = player.getInventory();
        ItemStack[] slots = {inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots(), inv.getItemInMainHand()};
        boolean allLegendary = true;
        for (ItemStack item : slots) {
            if (!"LEGENDARY".equals(RPGLootIntegration.getRarity(item))) {
                allLegendary = false;
                break;
            }
        }
        if (allLegendary) {
            unlock(player, "dressed_to_kill");
        }
    }

    /** Removes legacy "DYNAMIC_ZONE|..." entries (from the pre-Phase-2 grid system) out of every recorded player's zones_visited progress. Does NOT revoke already-unlocked achievements — unlock state lives at the separate players.&lt;uuid&gt;.unlocked.* path, untouched here; only future threshold crossings are affected. Called once by ZoneClusterMigration. */
    public void purgeLegacyDynamicZoneProgress() {
        for (Map.Entry<UUID, PlayerProgress> entry : progressByPlayer.entrySet()) {
            PlayerProgress progress = entry.getValue();
            Set<String> visited = progress.sets.get("zones_visited");
            if (visited == null) continue;
            for (String key : new ArrayList<>(visited)) {
                if (key.startsWith("DYNAMIC_ZONE")) {
                    visited.remove(key);
                    LinkedHashSet<String> pendingAdds = progress.dirtySetAdds.get("zones_visited");
                    if (pendingAdds != null) pendingAdds.remove(key);
                    progress.dirtySetDeletes.computeIfAbsent("zones_visited", ignored -> new LinkedHashSet<>()).add(key);
                    markDirty(entry.getKey());
                }
            }
        }
    }

    // -- Helpers --

    private int incrementProgress(Player player, String key) {
        PlayerProgress progress = progressFor(player);
        int value = progress.counters.getOrDefault(key, 0) + 1;
        progress.counters.put(key, value);
        progress.dirtyCounters.put(key, value);
        markDirty(player.getUniqueId());
        return value;
    }

    /** Adds a value to a persisted per-player string set if not already present. Returns the resulting set (a copy). */
    private List<String> addToProgressSet(Player player, String key, String value) {
        PlayerProgress progress = progressFor(player);
        LinkedHashSet<String> set = progress.sets.computeIfAbsent(key, ignored -> new LinkedHashSet<>());
        if (set.add(value)) {
            LinkedHashSet<String> pendingDeletes = progress.dirtySetDeletes.get(key);
            if (pendingDeletes != null) pendingDeletes.remove(value);
            progress.dirtySetAdds.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(value);
            markDirty(player.getUniqueId());
        }
        return new ArrayList<>(set);
    }

    /** Pure helper: returns the ids whose threshold {@code count} has reached or passed. Public+static for unit testing without Bukkit. */
    static List<String> achievementsForCount(int count, int[] thresholds, String[] ids) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < thresholds.length; i++) {
            if (count >= thresholds[i]) {
                result.add(ids[i]);
            }
        }
        return result;
    }

    private PlayerProgress progressFor(Player player) {
        return progressFor(player.getUniqueId());
    }

    private PlayerProgress progressFor(UUID uuid) {
        return progressByPlayer.computeIfAbsent(uuid, ignored -> new PlayerProgress());
    }

    private void markDirty(UUID uuid) {
        dirtyPlayers.add(uuid);
        if (saveScheduled) {
            return;
        }
        saveScheduled = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            saveScheduled = false;
            flush();
        }, SAVE_DELAY_TICKS);
    }

    /** Enqueues only changed rows as one transaction on the serialized SQLite worker. */
    public void flush() {
        saveScheduled = false;
        if (dirtyPlayers.isEmpty()) return;
        List<ProgressChanges> changes = new ArrayList<>();
        for (UUID uuid : new ArrayList<>(dirtyPlayers)) {
            PlayerProgress progress = progressByPlayer.get(uuid);
            if (progress == null) continue;
            Map<String, Long> unlocks = new LinkedHashMap<>(progress.dirtyUnlocks);
            Map<String, Integer> counters = new HashMap<>(progress.dirtyCounters);
            Map<String, List<String>> additions = copySets(progress.dirtySetAdds);
            Map<String, List<String>> deletions = copySets(progress.dirtySetDeletes);
            progress.dirtyUnlocks.clear();
            progress.dirtyCounters.clear();
            progress.dirtySetAdds.clear();
            progress.dirtySetDeletes.clear();
            dirtyPlayers.remove(uuid);
            if (!unlocks.isEmpty() || !counters.isEmpty() || !additions.isEmpty() || !deletions.isEmpty())
                changes.add(new ProgressChanges(uuid.toString(), unlocks, counters, additions, deletions));
        }
        if (changes.isEmpty()) return;
        plugin.getDatabase().write("achievement progress", connection -> {
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO player_achievements(player_uuid, achievement_id, unlocked_at) VALUES (?, ?, ?) ON CONFLICT(player_uuid, achievement_id) DO UPDATE SET unlocked_at=excluded.unlocked_at")) {
                for (ProgressChanges change : changes) for (Map.Entry<String, Long> e : change.unlocks.entrySet()) {
                    statement.setString(1, change.playerUuid); statement.setString(2, e.getKey()); statement.setLong(3, e.getValue()); statement.addBatch();
                }
                statement.executeBatch();
            }
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO achievement_counters(player_uuid, progress_key, value) VALUES (?, ?, ?) ON CONFLICT(player_uuid, progress_key) DO UPDATE SET value=excluded.value")) {
                for (ProgressChanges change : changes) for (Map.Entry<String, Integer> e : change.counters.entrySet()) {
                    statement.setString(1, change.playerUuid); statement.setString(2, e.getKey()); statement.setInt(3, e.getValue()); statement.addBatch();
                }
                statement.executeBatch();
            }
            try (PreparedStatement statement = connection.prepareStatement("INSERT OR IGNORE INTO achievement_progress_sets(player_uuid, progress_key, value) VALUES (?, ?, ?)")) {
                for (ProgressChanges change : changes) for (Map.Entry<String, List<String>> e : change.setAdds.entrySet()) for (String value : e.getValue()) {
                    statement.setString(1, change.playerUuid); statement.setString(2, e.getKey()); statement.setString(3, value); statement.addBatch();
                }
                statement.executeBatch();
            }
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM achievement_progress_sets WHERE player_uuid=? AND progress_key=? AND value=?")) {
                for (ProgressChanges change : changes) for (Map.Entry<String, List<String>> e : change.setDeletes.entrySet()) for (String value : e.getValue()) {
                    statement.setString(1, change.playerUuid); statement.setString(2, e.getKey()); statement.setString(3, value); statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }

    private Map<String, List<String>> copySets(Map<String, LinkedHashSet<String>> source) {
        Map<String, List<String>> copy = new HashMap<>();
        source.forEach((key, values) -> copy.put(key, new ArrayList<>(values)));
        return copy;
    }

    private static final class PlayerProgress {
        final Map<String, Long> unlocked = new LinkedHashMap<>();
        final Map<String, Integer> counters = new HashMap<>();
        final Map<String, LinkedHashSet<String>> sets = new HashMap<>();
        final Map<String, Long> dirtyUnlocks = new LinkedHashMap<>();
        final Map<String, Integer> dirtyCounters = new HashMap<>();
        final Map<String, LinkedHashSet<String>> dirtySetAdds = new HashMap<>();
        final Map<String, LinkedHashSet<String>> dirtySetDeletes = new HashMap<>();
    }

    private record ProgressChanges(String playerUuid, Map<String, Long> unlocks,
                                   Map<String, Integer> counters, Map<String, List<String>> setAdds,
                                   Map<String, List<String>> setDeletes) {}
}
