package com.marriage.data;

import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UUID → display-name cache populated on player join. The async chat hook
 * reads from this so it never has to call {@code Bukkit.getOfflinePlayer},
 * which can block on disk I/O and is unsafe off the main thread.
 *
 * Stale names are acceptable: Mojang renames are rare and the prefix being
 * one rename behind for a few seconds is harmless.
 */
public final class NameCache {

    private final Map<UUID, String> names = new ConcurrentHashMap<>();

    public void remember(Player player) {
        names.put(player.getUniqueId(), player.getName());
    }

    public void remember(UUID id, String name) {
        if (id != null && name != null) names.put(id, name);
    }

    /** @return cached name, or null if we've never seen this UUID. */
    public String get(UUID id) {
        return names.get(id);
    }
}
