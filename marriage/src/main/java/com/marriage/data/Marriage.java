package com.marriage.data;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable record of a marriage. Each player's role is fixed at creation
 * (random assignment) and never changes during the marriage's lifetime.
 *
 * Two convenience getters resolve the partner / role of any given UUID
 * regardless of which side of the row they're stored on.
 */
public record Marriage(
        UUID a,
        UUID b,
        Role roleA,
        Role roleB,
        Instant marriedAt
) {
    public boolean involves(UUID id) {
        return a.equals(id) || b.equals(id);
    }

    public UUID partnerOf(UUID id) {
        if (a.equals(id)) return b;
        if (b.equals(id)) return a;
        throw new IllegalArgumentException("UUID is not part of this marriage: " + id);
    }

    public Role roleOf(UUID id) {
        if (a.equals(id)) return roleA;
        if (b.equals(id)) return roleB;
        throw new IllegalArgumentException("UUID is not part of this marriage: " + id);
    }

    public long daysMarried(Instant now) {
        return java.time.Duration.between(marriedAt, now).toDays();
    }
}
