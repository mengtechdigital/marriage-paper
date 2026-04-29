package com.marriage.integration;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.types.PrefixNode;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Bridges marriage prefixes into LuckPerms by setting a transient prefix
 * meta node on married/bachelor players. Chat / tab / nameplate plugins
 * that read {@code %luckperms_prefix%} (DeluxeChat, EssentialsX Chat,
 * TAB, etc.) will then surface the marriage label automatically — which
 * is the only path that actually works on a server running a Vault- or
 * PlaceholderAPI-driven chat plugin, where {@code AsyncPlayerChatEvent.setFormat}
 * gets overwritten before it reaches the screen.
 *
 * Returns {@code null} from {@link #attempt(Plugin)} when LuckPerms is not
 * present or its API is not yet ready — callers fall back to the legacy
 * chat-event path in {@link com.marriage.listener.PrefixUpdater}.
 */
public final class LuckPermsHook {

    /** Sits above typical group prefix weights so the marriage tag composes after them. */
    private static final int PREFIX_WEIGHT = 1000;

    private final LuckPerms api;
    /** Last node we applied per player, for clean removal on refresh. */
    private final Map<UUID, Node> applied = new ConcurrentHashMap<>();

    private LuckPermsHook(LuckPerms api) {
        this.api = api;
    }

    public static LuckPermsHook attempt(Plugin plugin) {
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") == null) return null;
        try {
            LuckPerms api = LuckPermsProvider.get();
            plugin.getLogger().info("LuckPerms detected — marriage prefixes will be applied as transient meta nodes.");
            return new LuckPermsHook(api);
        } catch (IllegalStateException e) {
            plugin.getLogger().log(Level.WARNING,
                    "LuckPerms is installed but its API isn't ready yet — falling back to chat-event prefix.", e);
            return null;
        }
    }

    /**
     * Apply a transient prefix to the given player, or clear it when
     * {@code coloredPrefix} is null/empty.
     */
    public void apply(Player player, String coloredPrefix) {
        UUID id = player.getUniqueId();
        User user = api.getUserManager().getUser(id);
        if (user != null) {
            applyTo(user, id, coloredPrefix);
            return;
        }
        api.getUserManager().loadUser(id).thenAccept(loaded -> {
            // Player may have left during the async load — bail rather than
            // pinning a transient node onto an orphaned User instance.
            if (Bukkit.getPlayer(id) == null) return;
            applyTo(loaded, id, coloredPrefix);
        });
    }

    /** Drop our transient node and forget the tracking entry. Safe to call from quit. */
    public void clear(Player player) {
        UUID id = player.getUniqueId();
        User user = api.getUserManager().getUser(id);
        if (user == null) {
            // Not loaded — nothing live to mutate. Just drop our tracking.
            applied.remove(id);
            return;
        }
        applyTo(user, id, null);
    }

    /**
     * compute() holds a per-key lock for the duration of the lambda, so the
     * remove-prev / add-new sequence is atomic per UUID. Without it, two
     * concurrent refreshes (e.g. main-thread divorce + async loadUser
     * callback for the same player) would race and leak a node.
     *
     * Note: nodes are added without an explicit context, so they apply
     * globally. If a deployment uses per-world or per-server LP contexts
     * and wants the marriage label to be scoped accordingly, that's a
     * config knob to add later.
     */
    private void applyTo(User user, UUID id, String coloredPrefix) {
        applied.compute(id, (k, prev) -> {
            if (prev != null) user.transientData().remove(prev);
            if (coloredPrefix == null || coloredPrefix.isEmpty()) return null;
            Node node = PrefixNode.builder(coloredPrefix, PREFIX_WEIGHT).build();
            user.transientData().add(node);
            return node;
        });
    }
}
