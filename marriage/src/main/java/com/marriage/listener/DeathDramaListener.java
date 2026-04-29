package com.marriage.listener;

import com.marriage.manager.MarriageManager;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.projectiles.ProjectileSource;

/**
 * Fires the partner-death drama line when a married player dies. The
 * killer is best-effort: another player's name, a mob's type, or a
 * generic phrase derived from the death cause when nothing else is known.
 */
public final class DeathDramaListener implements Listener {

    private final MarriageManager manager;

    public DeathDramaListener(MarriageManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player deceased = event.getEntity();
        manager.onPartnerDeath(deceased, killerLabel(deceased));
    }

    private String killerLabel(Player deceased) {
        Player killerPlayer = deceased.getKiller();
        if (killerPlayer != null) return killerPlayer.getName();

        var cause = deceased.getLastDamageCause();
        if (cause == null) return "the void";
        if (cause instanceof org.bukkit.event.entity.EntityDamageByEntityEvent edby) {
            Entity damager = edby.getDamager();
            if (damager instanceof Projectile proj) {
                ProjectileSource src = proj.getShooter();
                if (src instanceof Player p) return p.getName();
                if (src instanceof LivingEntity le) return prettifyType(le);
            }
            if (damager instanceof LivingEntity le) return prettifyType(le);
            return prettifyType(damager);
        }
        return cause.getCause().name().toLowerCase().replace('_', ' ');
    }

    private String prettifyType(Entity e) {
        return e.getType().name().toLowerCase().replace('_', ' ');
    }
}
