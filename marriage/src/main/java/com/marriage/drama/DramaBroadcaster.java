package com.marriage.drama;

import com.marriage.MarriageConfig;
import org.bukkit.Bukkit;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Picks a random line from a configured pool and broadcasts it server-wide.
 * The line pools live under top-level keys in messages.yml:
 *   wedding:        - "..." - "..."
 *   divorce:        - "..." - "..."
 *   partner-death:  - "..." - "..."
 *
 * If a pool is empty the broadcast is silently skipped — avoids spamming the
 * server with a fallback in case the admin deliberately blanked a section.
 */
public final class DramaBroadcaster {

    private final MarriageConfig config;

    public DramaBroadcaster(MarriageConfig config) {
        this.config = config;
    }

    public void broadcastWedding(String a, String b, String roleA, String roleB) {
        broadcast("wedding", Map.of(
                "a", a, "b", b,
                "role_a", roleA, "role_b", roleB
        ));
    }

    public void broadcastDivorce(String a, String b) {
        broadcast("divorce", Map.of("a", a, "b", b));
    }

    public void broadcastPartnerDeath(String a, String b, long days, String killer) {
        broadcast("partner-death", Map.of(
                "a", a, "b", b,
                "days", String.valueOf(days),
                "killer", killer
        ));
    }

    private void broadcast(String poolKey, Map<String, String> placeholders) {
        List<String> pool = config.messageList(poolKey);
        if (pool == null || pool.isEmpty()) return;
        String template = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        String rendered = Text.render(template, placeholders);
        Bukkit.broadcastMessage(rendered);
    }
}
