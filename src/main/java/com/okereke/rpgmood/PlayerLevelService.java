package com.okereke.rpgmood;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Player progression backed by SQLite and cached in memory for immediate gameplay reads. */
public class PlayerLevelService {

    private static final int ANIMAL_CAP_PER_LEVELS = 5;

    private final RPGMoodPlugin plugin;
    private final Map<UUID, LevelState> levels = new HashMap<>();

    public PlayerLevelService(RPGMoodPlugin plugin) {
        this.plugin = plugin;
        plugin.getDatabase().query(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT uuid, xp, level FROM player_levels");
                 ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    levels.put(UUID.fromString(rows.getString("uuid")),
                            new LevelState(rows.getLong("xp"), rows.getInt("level")));
                }
            }
            return null;
        });
    }

    public int getLevel(UUID uuid) {
        LevelState state = levels.get(uuid);
        return state == null ? 1 : state.level();
    }

    public int getLevel(Player player) {
        return getLevel(player.getUniqueId());
    }

    public long getXp(Player player) {
        LevelState state = levels.get(player.getUniqueId());
        return state == null ? 0 : state.xp();
    }

    /** Total XP required to reach this level from zero — a mild curve so early levels come quickly and later ones take longer. */
    public static long xpForLevel(int level) {
        return Math.round(100 * Math.pow(level, 1.5));
    }

    /** Passive perk: +1 to the animal ownership cap per 5 levels. Works for offline players too. */
    public int getAnimalCapBonus(UUID uuid) {
        return getLevel(uuid) / ANIMAL_CAP_PER_LEVELS;
    }

    public int getAnimalCapBonus(Player player) {
        return getAnimalCapBonus(player.getUniqueId());
    }

    /** Adds XP and applies any level-ups (possibly several at once), notifying the player if any occurred. */
    public void addXp(Player player, long amount) {
        if (amount <= 0) return;

        UUID uuid = player.getUniqueId();
        LevelState old = levels.getOrDefault(uuid, new LevelState(0, 1));
        long xp = old.xp() + amount;
        int level = old.level();
        int levelsGained = 0;
        while (xp >= xpForLevel(level + 1)) {
            level++;
            levelsGained++;
        }

        LevelState updated = new LevelState(xp, level);
        levels.put(uuid, updated);
        plugin.getDatabase().write("player level", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO player_levels(uuid, xp, level) VALUES (?, ?, ?) " +
                            "ON CONFLICT(uuid) DO UPDATE SET xp=excluded.xp, level=excluded.level")) {
                statement.setString(1, uuid.toString());
                statement.setLong(2, updated.xp());
                statement.setInt(3, updated.level());
                statement.executeUpdate();
            }
            return null;
        });

        if (levelsGained > 0) onLevelUp(player, level, levelsGained);
    }

    private void onLevelUp(Player player, int newLevel, int levelsGained) {
        plugin.getMessageService().send(player, "&6&l✦ Level up! You are now level " + newLevel + ".");
        player.playSound(player.getLocation(), "entity.player.levelup", 1.0f, 1.0f);

        int oldLevel = newLevel - levelsGained;
        if (newLevel / ANIMAL_CAP_PER_LEVELS > oldLevel / ANIMAL_CAP_PER_LEVELS) {
            plugin.getMessageService().send(player, Component.text()
                    .append(Component.text("🐾 Your animal cap grew to ", NamedTextColor.GREEN))
                    .append(Component.text(plugin.getConfig().getInt("farming.animals.max_per_player", 20) + getAnimalCapBonus(player), NamedTextColor.WHITE))
                    .append(Component.text("!", NamedTextColor.GREEN))
                    .build());
        }
    }

    private record LevelState(long xp, int level) {}
}
