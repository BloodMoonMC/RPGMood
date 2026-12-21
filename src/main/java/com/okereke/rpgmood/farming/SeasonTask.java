package com.okereke.rpgmood.farming;

import com.okereke.rpgmood.RPGMoodPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/** Advances the shared season and survival-day clock once per 24000 server ticks. */
public class SeasonTask extends BukkitRunnable {

    private final RPGMoodPlugin plugin;
    private int mcDayCounter = 0;

    public SeasonTask(RPGMoodPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        mcDayCounter++;

        if (mcDayCounter >= 24000) {
            mcDayCounter = 0;
            plugin.getSeasonManager().advanceDay();
        }
    }
}