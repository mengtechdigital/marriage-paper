package com.marriage.manager;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory store of pending proposals. Each entry maps the *target* (the
 * person being proposed to) to the proposer + an expiry instant. We key by
 * target so {@code /m accept} can resolve who proposed at O(1) without
 * having to scan.
 *
 * Not persisted: a proposal that's pending across a server restart is fine
 * to drop — the joke survives.
 */
public final class ProposalStore {

    public record Proposal(UUID proposer, Instant expiresAt) { }

    private final Map<UUID, Proposal> byTarget = new ConcurrentHashMap<>();

    /**
     * Register a proposal. Overwrites any prior pending proposal to the same
     * target — so the most recent suitor wins.
     */
    public void offer(UUID target, UUID proposer, Instant expiresAt) {
        byTarget.put(target, new Proposal(proposer, expiresAt));
    }

    public Proposal pendingFor(UUID target) {
        Proposal p = byTarget.get(target);
        if (p == null) return null;
        if (Instant.now().isAfter(p.expiresAt())) {
            byTarget.remove(target, p);
            return null;
        }
        return p;
    }

    public Proposal consume(UUID target) {
        Proposal p = pendingFor(target);
        if (p == null) return null;
        byTarget.remove(target, p);
        return p;
    }

    /** Drop any proposal where {@code who} is either the target or the proposer. */
    public void dropAllInvolving(UUID who) {
        byTarget.remove(who);
        byTarget.entrySet().removeIf(e -> e.getValue().proposer().equals(who));
    }

    public void purgeExpired(Instant now) {
        byTarget.entrySet().removeIf(e -> now.isAfter(e.getValue().expiresAt()));
    }
}
