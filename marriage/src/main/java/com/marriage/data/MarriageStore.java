package com.marriage.data;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/**
 * High-level marriage data API. Implementations may be in-memory only,
 * SQLite-backed, or a cache wrapping a repo — callers don't care.
 *
 * Read methods are expected to be O(1) hot-path safe (main thread).
 * Write methods may queue async I/O but must reflect in subsequent reads
 * synchronously.
 */
public interface MarriageStore {

    /** @return the marriage one player is in, or null if they aren't married. */
    Marriage marriageOf(UUID player);

    /** @return all currently active marriages. */
    Collection<Marriage> all();

    /** Create a new marriage. Returns the inserted record. */
    Marriage create(UUID a, UUID b, Role roleA, Role roleB, Instant when);

    /**
     * Atomically check that neither player is currently married, then create
     * the marriage. Returns the inserted record on success, or null if
     * either player was already married. Used by the accept handler to
     * close the TOCTOU window where two simultaneous accepts could both
     * pass a separate {@link #marriageOf} guard.
     */
    Marriage createIfAbsent(UUID a, UUID b, Role roleA, Role roleB, Instant when);

    /** Remove an active marriage. Returns the removed record, or null if none. */
    Marriage divorce(UUID player);

    /** Stamp a player as a Bachelor for {@code hours} from now. */
    void stampBachelor(UUID player, Instant until);

    /** Remove the bachelor stamp (e.g. when they remarry). */
    void clearBachelor(UUID player);

    /** @return the instant this player's bachelor title expires, or null. */
    Instant bachelorUntil(UUID player);

    /** Remove all bachelor stamps that have already expired. */
    void purgeExpiredBachelors(Instant now);

    /** Flush any pending async writes and release resources. */
    void close();
}
