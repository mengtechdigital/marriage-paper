package com.marriage.manager;

import com.marriage.MarriageConfig;
import com.marriage.data.Marriage;
import com.marriage.data.MarriageStore;
import com.marriage.data.NameCache;
import com.marriage.data.Role;
import com.marriage.drama.DramaBroadcaster;
import com.marriage.listener.PrefixUpdater;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * High-level marriage operations — propose / accept / deny / divorce — plus
 * the role-randomisation that makes one player the "Husband" and the other
 * the "Wife" with no input from either.
 *
 * Side effects (drama broadcasts, prefix refresh, bachelor stamping) live
 * here so the command and event listeners stay thin.
 */
public final class MarriageManager {

    public enum ProposeResult {
        OK,
        SELF,
        NOT_ONLINE,
        ALREADY_MARRIED,
        TARGET_ALREADY_MARRIED
    }

    public enum AcceptResult {
        OK,
        NO_PENDING,
        ALREADY_MARRIED,
        PROPOSER_OFFLINE,
        PROPOSER_ALREADY_MARRIED
    }

    private final MarriageConfig config;
    private final MarriageStore store;
    private final ProposalStore proposals;
    private final DramaBroadcaster drama;
    private final PrefixUpdater prefix;
    private final NameCache nameCache;
    /** Last partner-death broadcast time per deceased UUID. Anti-spam. */
    private final Map<UUID, Instant> lastDeathBroadcast = new ConcurrentHashMap<>();

    public MarriageManager(MarriageConfig config, MarriageStore store,
                           ProposalStore proposals, DramaBroadcaster drama,
                           PrefixUpdater prefix, NameCache nameCache) {
        this.config = config;
        this.store = store;
        this.proposals = proposals;
        this.drama = drama;
        this.prefix = prefix;
        this.nameCache = nameCache;
    }

    public ProposeResult propose(Player proposer, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) return ProposeResult.NOT_ONLINE;
        if (target.getUniqueId().equals(proposer.getUniqueId())) return ProposeResult.SELF;
        if (store.marriageOf(proposer.getUniqueId()) != null) return ProposeResult.ALREADY_MARRIED;
        if (store.marriageOf(target.getUniqueId()) != null) return ProposeResult.TARGET_ALREADY_MARRIED;

        Instant expires = Instant.now().plusSeconds(config.proposalTimeoutSeconds());
        proposals.offer(target.getUniqueId(), proposer.getUniqueId(), expires);
        return ProposeResult.OK;
    }

    /**
     * Resolve the pending proposal for the given player and consume it.
     * On success, marriage is persisted, drama fires, and prefixes refresh.
     */
    public AcceptResult accept(Player target) {
        ProposalStore.Proposal pending = proposals.pendingFor(target.getUniqueId());
        if (pending == null) return AcceptResult.NO_PENDING;
        if (store.marriageOf(target.getUniqueId()) != null) return AcceptResult.ALREADY_MARRIED;

        Player proposer = Bukkit.getPlayer(pending.proposer());
        if (proposer == null) return AcceptResult.PROPOSER_OFFLINE;
        if (store.marriageOf(proposer.getUniqueId()) != null) return AcceptResult.PROPOSER_ALREADY_MARRIED;

        // Random role assignment — one becomes PRIMARY (Husband), the other
        // SECONDARY (Wife). Coin-flip; the comedy depends on neither having
        // a say in which they get.
        boolean targetIsPrimary = ThreadLocalRandom.current().nextBoolean();
        Role roleProposer = targetIsPrimary ? Role.SECONDARY : Role.PRIMARY;
        Role roleTarget = targetIsPrimary ? Role.PRIMARY : Role.SECONDARY;

        // Atomic check-and-create — closes the TOCTOU window where two
        // simultaneous /m accept calls could both pass the marriageOf
        // guard above and end up double-marrying.
        Marriage m = store.createIfAbsent(
                proposer.getUniqueId(), target.getUniqueId(),
                roleProposer, roleTarget,
                Instant.now()
        );
        if (m == null) return AcceptResult.ALREADY_MARRIED;

        // Prime the name cache for both players so the chat hook (which is
        // async-only-safe) can resolve names without touching Bukkit.
        nameCache.remember(proposer);
        nameCache.remember(target);

        proposals.consume(target.getUniqueId());
        proposals.dropAllInvolving(target.getUniqueId());
        proposals.dropAllInvolving(proposer.getUniqueId());

        // Bachelor titles get cleared as soon as either party marries again.
        store.clearBachelor(proposer.getUniqueId());
        store.clearBachelor(target.getUniqueId());

        prefix.refresh(proposer);
        prefix.refresh(target);

        drama.broadcastWedding(
                proposer.getName(), target.getName(),
                labelFor(roleProposer), labelFor(roleTarget)
        );
        return AcceptResult.OK;
    }

    public boolean deny(Player target) {
        return proposals.consume(target.getUniqueId()) != null;
    }

    /**
     * @return true if the player was married and has now been divorced.
     */
    public boolean divorce(Player initiator) {
        UUID id = initiator.getUniqueId();
        Marriage m = store.divorce(id);
        if (m == null) return false;

        UUID partnerId = m.partnerOf(id);
        Player partner = Bukkit.getPlayer(partnerId);

        Instant until = Instant.now().plus(config.bachelorTitleHours(), ChronoUnit.HOURS);
        store.stampBachelor(id, until);
        store.stampBachelor(partnerId, until);

        prefix.refresh(initiator);
        if (partner != null) prefix.refresh(partner);

        String aName = initiator.getName();
        String bName = partner != null ? partner.getName() : Bukkit.getOfflinePlayer(partnerId).getName();
        drama.broadcastDivorce(aName, bName == null ? partnerId.toString() : bName);
        return true;
    }

    /**
     * Called from PlayerDeathEvent: if the deceased was married, fire the
     * partner-death drama line. The marriage stays in place — death doesn't
     * end it (you can still grieve / divorce manually).
     */
    public void onPartnerDeath(Player deceased, String killer) {
        Marriage m = store.marriageOf(deceased.getUniqueId());
        if (m == null) return;

        // Cooldown: respawn loops or rapid deaths shouldn't spam global chat.
        Instant now = Instant.now();
        Instant last = lastDeathBroadcast.get(deceased.getUniqueId());
        if (last != null && now.isBefore(last.plusSeconds(config.partnerDeathCooldownSeconds()))) return;
        lastDeathBroadcast.put(deceased.getUniqueId(), now);

        UUID partnerId = m.partnerOf(deceased.getUniqueId());
        String partnerName = nameCache.get(partnerId);
        if (partnerName == null) {
            partnerName = Bukkit.getOfflinePlayer(partnerId).getName();
        }
        if (partnerName == null) partnerName = partnerId.toString();
        long days = m.daysMarried(now);
        drama.broadcastPartnerDeath(partnerName, deceased.getName(), days, killer);
    }

    public String labelFor(Role role) {
        return role == Role.PRIMARY ? config.roleLabelPrimary() : config.roleLabelSecondary();
    }
}
