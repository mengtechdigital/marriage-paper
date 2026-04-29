package com.marriage.listener;

import com.marriage.MarriageConfig;
import com.marriage.data.Marriage;
import com.marriage.data.MarriageStore;
import com.marriage.data.NameCache;
import com.marriage.data.Role;
import com.marriage.drama.Text;
import com.marriage.integration.LuckPermsHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Applies the marriage / bachelor chat prefix to {@link AsyncPlayerChatEvent}
 * and to the player's tab-list name (via {@link Player#setPlayerListName}).
 *
 * The chat hook prepends to the existing format string so other plugins'
 * formats (LuckPerms group prefix etc.) still come through.
 *
 * Tab note: if the server runs a heavyweight tab plugin (TAB, Featherboard)
 * it will likely override {@code setPlayerListName} with its own template.
 * That's fine — admins running such plugins typically wire prefixes through
 * placeholders. We do the vanilla thing and trust the operator.
 */
public final class PrefixUpdater implements Listener {

    private final MarriageConfig config;
    private final MarriageStore store;
    private final NameCache nameCache;
    /** Optional — null when LuckPerms isn't installed; we fall back to chat-event setFormat. */
    private final LuckPermsHook luckPerms;

    public PrefixUpdater(MarriageConfig config, MarriageStore store,
                         NameCache nameCache, LuckPermsHook luckPerms) {
        this.config = config;
        this.store = store;
        this.nameCache = nameCache;
        this.luckPerms = luckPerms;
    }

    /** Recompute and re-apply the tab prefix and (when available) the LuckPerms transient prefix. */
    public void refresh(Player player) {
        String tabPrefix = computeTabPrefix(player);
        if (tabPrefix == null) {
            player.setPlayerListName(player.getName());
        } else {
            player.setPlayerListName(Text.colorize(tabPrefix) + player.getName());
        }

        if (luckPerms != null) {
            // Use the chat-prefix format here — it's the richer one and is
            // what shows in chat / above-head / tab when a chat or tab plugin
            // reads %luckperms_prefix%. That's the joke: everyone sees it.
            String chatPrefix = computeChatPrefix(player);
            if (chatPrefix == null) {
                luckPerms.clear(player);
            } else {
                luckPerms.apply(player, Text.colorize(chatPrefix));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        nameCache.remember(event.getPlayer());
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Drop the LuckPerms transient prefix on disconnect — that's the
        // intended lifecycle for transient nodes, and it keeps our internal
        // tracking map from holding stale entries across sessions.
        if (luckPerms != null) luckPerms.clear(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        String prefix = computeChatPrefix(event.getPlayer());
        if (prefix == null) return;
        event.setFormat(Text.colorize(prefix) + event.getFormat());
    }

    private String computeTabPrefix(Player player) {
        Marriage m = store.marriageOf(player.getUniqueId());
        if (m != null) {
            return config.tabPrefixFormat()
                    .replace("{role}", labelFor(m.roleOf(player.getUniqueId())));
        }
        if (isBachelor(player.getUniqueId())) {
            return config.bachelorPrefixFormat().replace("{title}", config.bachelorTitle());
        }
        return null;
    }

    private String computeChatPrefix(Player player) {
        Marriage m = store.marriageOf(player.getUniqueId());
        if (m != null) {
            // Async-safe path: never call Bukkit.getOfflinePlayer here. The
            // chat hook runs on AsyncPlayerChatEvent and getOfflinePlayer
            // can hit the user-cache file or main-thread locks.
            UUID partnerId = m.partnerOf(player.getUniqueId());
            String partnerName = nameCache.get(partnerId);
            if (partnerName == null) partnerName = "?";
            return Text.render(config.chatPrefixFormat(), Map.of(
                    "role", labelFor(m.roleOf(player.getUniqueId())),
                    "partner", partnerName
            ));
        }
        if (isBachelor(player.getUniqueId())) {
            return Text.render(config.bachelorPrefixFormat(), Map.of(
                    "title", config.bachelorTitle()
            ));
        }
        return null;
    }

    private boolean isBachelor(UUID id) {
        Instant until = store.bachelorUntil(id);
        return until != null && Instant.now().isBefore(until);
    }

    private String labelFor(Role role) {
        return role == Role.PRIMARY ? config.roleLabelPrimary() : config.roleLabelSecondary();
    }
}
