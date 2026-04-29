package com.marriage.command;

import com.marriage.MarriageConfig;
import com.marriage.MarriagePlugin;
import com.marriage.data.Marriage;
import com.marriage.data.MarriageStore;
import com.marriage.drama.Text;
import com.marriage.manager.MarriageManager;
import com.marriage.manager.ProposalStore;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class MarriageCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = Arrays.asList(
            "propose", "accept", "deny", "divorce", "info", "list", "help", "reload"
    );

    private final MarriagePlugin plugin;
    private final MarriageConfig config;
    private final MarriageStore store;
    private final MarriageManager manager;
    private final ProposalStore proposals;

    public MarriageCommand(MarriagePlugin plugin, MarriageConfig config,
                           MarriageStore store, MarriageManager manager,
                           ProposalStore proposals) {
        this.plugin = plugin;
        this.config = config;
        this.store = store;
        this.manager = manager;
        this.proposals = proposals;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("reload")) {
            if (!sender.hasPermission("marriage.reload")) {
                sender.sendMessage(msg("errors.no-permission",
                        "&cYou don't have permission to reload."));
                return true;
            }
            plugin.getMarriageConfig().load(plugin);
            sender.sendMessage(Text.colorize("&aMarriage config + messages reloaded."));
            return true;
        }
        if (sub.equals("help")) { sendHelp(sender); return true; }
        if (sub.equals("list")) { sendList(sender); return true; }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("errors.console-only", "&cOnly players can run that."));
            return true;
        }

        switch (sub) {
            case "propose" -> {
                if (args.length < 2) {
                    player.sendMessage(Text.colorize("&7Usage: /m propose <player>"));
                    return true;
                }
                runPropose(player, args[1]);
            }
            case "accept"  -> runAccept(player);
            case "deny"    -> runDeny(player);
            case "divorce" -> runDivorce(player);
            case "info"    -> runInfo(player);
            default -> player.sendMessage(msg("errors.unknown-subcommand",
                    "&cUnknown subcommand. Try /m help."));
        }
        return true;
    }

    // -----------------------------------------------------------------
    // Subcommand handlers
    // -----------------------------------------------------------------

    private void runPropose(Player proposer, String targetName) {
        MarriageManager.ProposeResult r = manager.propose(proposer, targetName);
        switch (r) {
            case OK -> {
                Player target = Bukkit.getPlayerExact(targetName);
                long secs = config.proposalTimeoutSeconds();
                proposer.sendMessage(Text.render(
                        msg("proposal.sent", "&dProposal sent to {b}."),
                        Map.of("b", target.getName(), "seconds", String.valueOf(secs))
                ));
                target.sendMessage(Text.render(
                        msg("proposal.received", "&d{a} just proposed to you."),
                        Map.of("a", proposer.getName(), "seconds", String.valueOf(secs))
                ));
            }
            case SELF -> proposer.sendMessage(msg("errors.self-propose",
                    "&cYou cannot propose to yourself."));
            case NOT_ONLINE -> proposer.sendMessage(msg("errors.not-online",
                    "&cThat player isn't online."));
            case ALREADY_MARRIED -> proposer.sendMessage(msg("errors.already-married",
                    "&cYou are already married."));
            case TARGET_ALREADY_MARRIED -> proposer.sendMessage(Text.render(
                    msg("errors.target-already-married", "&c{b} is already married."),
                    Map.of("b", targetName)
            ));
        }
    }

    private void runAccept(Player target) {
        ProposalStore.Proposal p = proposals.pendingFor(target.getUniqueId());
        if (p == null) {
            target.sendMessage(msg("errors.no-pending", "&cYou have no pending proposal."));
            return;
        }
        MarriageManager.AcceptResult r = manager.accept(target);
        switch (r) {
            case OK -> {
                String partner = Bukkit.getOfflinePlayer(p.proposer()).getName();
                target.sendMessage(Text.render(
                        msg("success.proposal-accepted", "&dYou are now married to {b}."),
                        Map.of("b", partner == null ? "?" : partner)
                ));
                // The wedding broadcast itself is already handled by the manager.
            }
            case NO_PENDING -> target.sendMessage(msg("errors.no-pending",
                    "&cYou have no pending proposal."));
            case ALREADY_MARRIED -> target.sendMessage(msg("errors.already-married",
                    "&cYou are already married."));
            case PROPOSER_OFFLINE -> target.sendMessage(Text.colorize(
                    "&cThe person who proposed is no longer online."));
            case PROPOSER_ALREADY_MARRIED -> target.sendMessage(Text.colorize(
                    "&cThe person who proposed has since married someone else."));
        }
    }

    private void runDeny(Player target) {
        boolean dropped = manager.deny(target);
        if (!dropped) {
            target.sendMessage(msg("errors.no-pending", "&cYou have no pending proposal."));
            return;
        }
        target.sendMessage(msg("success.proposal-denied", "&7You denied the proposal."));
    }

    private void runDivorce(Player initiator) {
        Marriage m = store.marriageOf(initiator.getUniqueId());
        if (m == null) {
            initiator.sendMessage(msg("errors.no-marriage", "&cYou aren't married."));
            return;
        }
        UUID partnerId = m.partnerOf(initiator.getUniqueId());
        String partnerName = Bukkit.getOfflinePlayer(partnerId).getName();
        manager.divorce(initiator);
        initiator.sendMessage(Text.render(
                msg("success.divorced", "&7You divorced {b}."),
                Map.of("b", partnerName == null ? "?" : partnerName)
        ));
    }

    private void runInfo(Player player) {
        Marriage m = store.marriageOf(player.getUniqueId());
        if (m == null) {
            player.sendMessage(msg("info.not-married", "&7You are not married."));
            return;
        }
        UUID partnerId = m.partnerOf(player.getUniqueId());
        String partnerName = Bukkit.getOfflinePlayer(partnerId).getName();
        long days = m.daysMarried(Instant.now());
        player.sendMessage(Text.render(
                msg("info.current", "&dMarried to &f{partner} &7({role}) — &7{days} day(s)."),
                Map.of(
                        "partner", partnerName == null ? "?" : partnerName,
                        "role", manager.labelFor(m.roleOf(player.getUniqueId())),
                        "days", String.valueOf(days)
                )
        ));
    }

    private void sendList(CommandSender sender) {
        var all = store.all();
        if (all.isEmpty()) {
            sender.sendMessage(msg("list.empty", "&7No active marriages."));
            return;
        }
        sender.sendMessage(msg("list.header", "&d&lActive marriages"));
        Instant now = Instant.now();
        for (Marriage m : all) {
            String aName = Bukkit.getOfflinePlayer(m.a()).getName();
            String bName = Bukkit.getOfflinePlayer(m.b()).getName();
            sender.sendMessage(Text.render(
                    msg("list.entry", "&7- &f{a} &d♥ &f{b} &7({days}d)"),
                    Map.of(
                            "a", aName == null ? "?" : aName,
                            "b", bName == null ? "?" : bName,
                            "days", String.valueOf(m.daysMarried(now))
                    )
            ));
        }
    }

    private void sendHelp(CommandSender sender) {
        for (String line : config.messageList("help")) {
            sender.sendMessage(Text.colorize(line));
        }
    }

    private String msg(String key, String fallback) {
        return Text.colorize(config.message(key, fallback));
    }

    // -----------------------------------------------------------------
    // Tab completion
    // -----------------------------------------------------------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return SUBCOMMANDS.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("propose")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) names.add(p.getName());
            }
            return names;
        }
        return Collections.emptyList();
    }
}
