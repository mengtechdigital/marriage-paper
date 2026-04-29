package com.marriage.task;

import com.marriage.MarriageConfig;
import com.marriage.data.Marriage;
import com.marriage.data.MarriageStore;
import com.marriage.drama.Text;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * "Ball-and-chain" mechanic. Every {@code separation.tick-period-seconds}
 * we walk every active marriage where both partners are online and apply
 * damage if they're farther apart than {@code separation.max-distance}.
 *
 * Skipped cases (no damage, no warning):
 *   - One or both partners offline
 *   - Either partner in CREATIVE or SPECTATOR
 *   - Different worlds + cross-dimension disabled in config
 *
 * On the first damage tick of a separation we send a warning; subsequent
 * ticks are silent so the chat doesn't get spammed.
 */
public final class SeparationDamageTask extends BukkitRunnable {

    private final MarriageConfig config;
    private final MarriageStore store;

    /** Players we've already warned this separation cycle. */
    private final Set<UUID> warned = new HashSet<>();

    public SeparationDamageTask(MarriageConfig config, MarriageStore store) {
        this.config = config;
        this.store = store;
    }

    @Override
    public void run() {
        if (!config.separationEnabled()) return;

        double maxDist = config.separationMaxDistance();
        double maxDistSq = maxDist * maxDist;
        double damage = config.separationDamagePerTick();
        boolean crossDim = config.separationCrossDimension();
        String warning = config.separationWarningMessage();

        // all() returns one entry per couple — process each marriage exactly once.
        for (Marriage m : store.all()) {
            Player pa = Bukkit.getPlayer(m.a());
            Player pb = Bukkit.getPlayer(m.b());
            if (pa == null || pb == null) {
                warned.remove(m.a());
                warned.remove(m.b());
                continue;
            }
            if (skipMode(pa) || skipMode(pb)) continue;

            boolean sameWorld = pa.getWorld().equals(pb.getWorld());
            boolean tooFar;
            if (!sameWorld) {
                tooFar = crossDim;
            } else {
                tooFar = pa.getLocation().distanceSquared(pb.getLocation()) > maxDistSq;
            }

            if (!tooFar) {
                warned.remove(pa.getUniqueId());
                warned.remove(pb.getUniqueId());
                continue;
            }

            warnIfFirst(pa, warning);
            warnIfFirst(pb, warning);
            pa.damage(damage);
            pb.damage(damage);
        }
    }

    private boolean skipMode(Player p) {
        GameMode g = p.getGameMode();
        return g == GameMode.CREATIVE || g == GameMode.SPECTATOR;
    }

    private void warnIfFirst(Player p, String message) {
        if (warned.add(p.getUniqueId())) {
            if (message != null && !message.isEmpty()) {
                p.sendMessage(Text.colorize(message));
            }
        }
    }
}
