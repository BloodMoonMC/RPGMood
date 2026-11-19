package com.okereke.rpgmood.farming;

import com.okereke.rpgmood.RPGMoodPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

/** Shared four-season cycle used by seasonal mob behavior and survival progression. */
public class SeasonManager {

    public enum Season {
        SPRING("🌸", "Spring", "A time of renewal."),
        SUMMER("☀️", "Summer", "Long, sunlit days stretch ahead."),
        AUTUMN("🍂", "Autumn", "The world turns toward a quieter season."),
        WINTER("❄️", "Winter", "The cold settles over the world.");

        private final String icon;
        private final String displayName;
        private final String description;

        Season(String icon, String displayName, String description) {
            this.icon = icon;
            this.displayName = displayName;
            this.description = description;
        }

        public String getIcon() { return icon; }
        public String getDisplayName() { return displayName; }
        public String getDescription() { return description; }

        public Season next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private static final String SEASON_PATH = "season.current";
    private static final String DAY_PATH = "season.day";

    private final RPGMoodPlugin plugin;
    private final File dataFile;
    private final FileConfiguration data;
    private Season currentSeason;
    private int dayInSeason;

    public SeasonManager(RPGMoodPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "season.yml");
        this.data = YamlConfiguration.loadConfiguration(dataFile);

        String savedSeason = data.getString(SEASON_PATH, "SPRING");
        this.currentSeason = Season.valueOf(savedSeason.toUpperCase());
        this.dayInSeason = data.getInt(DAY_PATH, 0);
    }

    /** Advances the season by one Minecraft day. Called periodically from a task. */
    public void advanceDay() {
        int seasonLength = plugin.getConfig().getInt("seasons.days_per_season", 30);
        dayInSeason++;

        if (dayInSeason >= seasonLength) {
            dayInSeason = 0;
            currentSeason = currentSeason.next();
            plugin.getAchievementManager().onSeasonChanged(currentSeason);
        }

        data.set(SEASON_PATH, currentSeason.name());
        data.set(DAY_PATH, dayInSeason);
        try { data.save(dataFile); } catch (Exception ignored) {}

        plugin.getAchievementManager().onGlobalDayPassed();
    }

    public Season getCurrentSeason() { return currentSeason; }
    public int getDayInSeason() { return dayInSeason; }
}