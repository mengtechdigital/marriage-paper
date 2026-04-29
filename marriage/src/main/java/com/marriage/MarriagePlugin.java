package com.marriage;

import com.marriage.command.MarriageCommand;
import com.marriage.data.MarriageStore;
import com.marriage.data.NameCache;
import com.marriage.data.SqliteMarriageStore;
import com.marriage.drama.DramaBroadcaster;
import com.marriage.integration.LuckPermsHook;
import com.marriage.listener.DeathDramaListener;
import com.marriage.listener.FriendlyFireListener;
import com.marriage.listener.PrefixUpdater;
import com.marriage.manager.MarriageManager;
import com.marriage.manager.ProposalStore;
import com.marriage.task.BachelorExpiryTask;
import com.marriage.task.SeparationDamageTask;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.time.Instant;
import java.util.logging.Level;

public final class MarriagePlugin extends JavaPlugin {

    private MarriageConfig config;
    private SqliteMarriageStore store;
    private ProposalStore proposals;
    private MarriageManager manager;
    private PrefixUpdater prefix;

    @Override
    public void onEnable() {
        this.config = new MarriageConfig();
        this.config.load(this);

        File dbFile = new File(getDataFolder(), config.databaseFile());
        this.store = new SqliteMarriageStore(this, dbFile);
        try {
            this.store.open();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to open marriage database — disabling plugin", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.proposals = new ProposalStore();
        NameCache nameCache = new NameCache();
        DramaBroadcaster drama = new DramaBroadcaster(config);
        LuckPermsHook luckPerms = LuckPermsHook.attempt(this);
        this.prefix = new PrefixUpdater(config, store, nameCache, luckPerms);
        this.manager = new MarriageManager(config, store, proposals, drama, prefix, nameCache);

        // Listeners
        getServer().getPluginManager().registerEvents(prefix, this);
        getServer().getPluginManager().registerEvents(
                new FriendlyFireListener(config, store), this);
        getServer().getPluginManager().registerEvents(
                new DeathDramaListener(manager), this);

        // Periodic tasks
        long sepPeriodTicks = Math.max(20L, config.separationTickPeriodSeconds() * 20L);
        new SeparationDamageTask(config, store)
                .runTaskTimer(this, sepPeriodTicks, sepPeriodTicks);
        // Bachelor sweep every minute — title accuracy is not time-critical.
        new BachelorExpiryTask(store, prefix).runTaskTimer(this, 20L * 60L, 20L * 60L);
        // Periodically purge stale proposal entries that have expired.
        getServer().getScheduler().runTaskTimer(this,
                () -> proposals.purgeExpired(Instant.now()),
                20L * 30L, 20L * 30L);

        // Apply prefixes to anyone already online (e.g. after /reload). Also
        // seed the name cache so the async chat hook can resolve partner
        // names without hitting Bukkit.getOfflinePlayer on the chat thread.
        for (Player p : getServer().getOnlinePlayers()) {
            nameCache.remember(p);
            prefix.refresh(p);
        }

        // Command
        MarriageCommand cmd = new MarriageCommand(this, config, store, manager, proposals);
        PluginCommand pc = getCommand("marriage");
        if (pc != null) {
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }

        getLogger().info("Marriage enabled.");
    }

    @Override
    public void onDisable() {
        if (store != null) store.close();
    }

    public MarriageConfig getMarriageConfig() { return config; }
    public MarriageStore getStore() { return store; }
    public MarriageManager getManager() { return manager; }
}
