package com.marriage.task;

import com.marriage.data.MarriageStore;
import com.marriage.listener.PrefixUpdater;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Instant;
import java.util.UUID;

/**
 * Walks the bachelor stamps periodically, removing any that have expired.
 * Online ex-bachelors get their tab/chat prefix refreshed so the title
 * vanishes immediately rather than at next login.
 *
 * Period is set by the caller (one tick per minute is plenty — no one
 * cares if the title hangs around for 30 extra seconds).
 */
public final class BachelorExpiryTask extends BukkitRunnable {

    private final MarriageStore store;
    private final PrefixUpdater prefix;

    public BachelorExpiryTask(MarriageStore store, PrefixUpdater prefix) {
        this.store = store;
        this.prefix = prefix;
    }

    @Override
    public void run() {
        Instant now = Instant.now();

        // Collect names of players whose stamp is now expired before purging,
        // so we can refresh their prefix afterwards.
        var expired = new java.util.ArrayList<UUID>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            Instant until = store.bachelorUntil(online.getUniqueId());
            if (until != null && !now.isBefore(until)) {
                expired.add(online.getUniqueId());
            }
        }

        store.purgeExpiredBachelors(now);

        for (UUID id : expired) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) prefix.refresh(p);
        }
    }
}
