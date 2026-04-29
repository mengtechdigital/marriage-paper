package com.marriage.listener;

import com.marriage.MarriageConfig;
import com.marriage.data.Marriage;
import com.marriage.data.MarriageStore;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.projectiles.ProjectileSource;

/**
 * Prevents partners damaging each other. Covers melee, projectiles, splash
 * potions, and lingering area-effect clouds — anything that traces back to a
 * {@link Player} damager and lands on a {@link Player} victim.
 *
 * Keeps the joke pure: spouses literally cannot harm each other no matter
 * how creative they get. Disable via friendly-fire.enabled in config.
 */
public final class FriendlyFireListener implements Listener {

    private final MarriageConfig config;
    private final MarriageStore store;

    public FriendlyFireListener(MarriageConfig config, MarriageStore store) {
        this.config = config;
        this.store = store;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!config.friendlyFireEnabled()) return;
        Entity victim = event.getEntity();
        if (!(victim instanceof Player victimP)) return;

        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null) return;
        if (attacker.getUniqueId().equals(victimP.getUniqueId())) return;

        if (areMarried(attacker, victimP)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPotionSplash(PotionSplashEvent event) {
        if (!config.friendlyFireEnabled()) return;
        ThrownPotion potion = event.getPotion();
        Player attacker = sourceAsPlayer(potion.getShooter());
        if (attacker == null) return;

        // Strip every married partner of the attacker out of the affected set,
        // so a splash potion thrown by one spouse never lands on the other.
        event.getAffectedEntities().removeIf(e -> {
            if (!(e instanceof Player p)) return false;
            if (p.getUniqueId().equals(attacker.getUniqueId())) return false;
            return areMarried(attacker, p);
        });
    }

    private Player resolveAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj) return sourceAsPlayer(proj.getShooter());
        if (damager instanceof AreaEffectCloud aec) return sourceAsPlayer(aec.getSource());
        if (damager instanceof TNTPrimed tnt) {
            // Primed-by may be the player who lit it directly, a creeper, or
            // a dispenser — only the player case counts as friendly-fire.
            Entity source = tnt.getSource();
            if (source instanceof Player p) return p;
        }
        return null;
    }

    private Player sourceAsPlayer(ProjectileSource src) {
        return src instanceof Player p ? p : null;
    }

    private boolean areMarried(Player a, Player b) {
        Marriage m = store.marriageOf(a.getUniqueId());
        return m != null && m.involves(b.getUniqueId());
    }
}
