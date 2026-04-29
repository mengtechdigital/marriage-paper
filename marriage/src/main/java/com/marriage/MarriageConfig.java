package com.marriage;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Snapshot of config.yml + messages.yml. Re-read on /m reload — listeners
 * hold a reference and pick up new values on the next event.
 */
public final class MarriageConfig {

    private long proposalTimeoutSeconds;
    private String roleLabelPrimary;
    private String roleLabelSecondary;
    private long bachelorTitleHours;
    private String bachelorTitle;
    private String chatPrefixFormat;
    private String tabPrefixFormat;
    private String bachelorPrefixFormat;

    private boolean friendlyFireEnabled;

    private boolean separationEnabled;
    private double separationMaxDistance;
    private double separationDamagePerTick;
    private long separationTickPeriodSeconds;
    private boolean separationCrossDimension;
    private String separationWarningMessage;

    private String databaseFile;
    private long partnerDeathCooldownSeconds;

    private FileConfiguration messages;

    public void load(Plugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();

        this.proposalTimeoutSeconds = c.getLong("proposal-timeout-seconds", 60);
        this.roleLabelPrimary = c.getString("roles.primary", "Husband");
        this.roleLabelSecondary = c.getString("roles.secondary", "Wife");
        this.bachelorTitleHours = c.getLong("bachelor-title-hours", 24);
        this.bachelorTitle = c.getString("bachelor-title", "Bachelor");
        this.chatPrefixFormat = c.getString("chat-prefix-format", "&7[&d{role} of {partner}&7] &r");
        this.tabPrefixFormat = c.getString("tab-prefix-format", "&d[{role}] &r");
        this.bachelorPrefixFormat = c.getString("bachelor-prefix-format", "&7[&8{title}&7] &r");

        this.friendlyFireEnabled = c.getBoolean("friendly-fire.enabled", true);

        this.separationEnabled = c.getBoolean("separation.enabled", true);
        this.separationMaxDistance = c.getDouble("separation.max-distance", 64);
        this.separationDamagePerTick = c.getDouble("separation.damage-per-tick", 1.0);
        this.separationTickPeriodSeconds = c.getLong("separation.tick-period-seconds", 5);
        this.separationCrossDimension = c.getBoolean("separation.cross-dimension", false);
        this.separationWarningMessage = c.getString("separation.warning-message",
                "&c⚠ You are too far from your spouse. Get closer or take damage.");

        this.databaseFile = c.getString("database-file", "marriage.db");
        this.partnerDeathCooldownSeconds = c.getLong("partner-death-cooldown-seconds", 10);

        loadMessages(plugin);
    }

    private void loadMessages(Plugin plugin) {
        File f = new File(plugin.getDataFolder(), "messages.yml");
        if (!f.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        this.messages = YamlConfiguration.loadConfiguration(f);

        // Layer plugin-jar defaults in so any newly added keys exist even if
        // the on-disk messages.yml is older than the bundled one.
        try (InputStream in = plugin.getResource("messages.yml")) {
            if (in != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(in, StandardCharsets.UTF_8));
                this.messages.setDefaults(defaults);
            }
        } catch (IOException ignored) { }
    }

    public long proposalTimeoutSeconds() { return proposalTimeoutSeconds; }
    public String roleLabelPrimary()    { return roleLabelPrimary; }
    public String roleLabelSecondary()  { return roleLabelSecondary; }
    public long bachelorTitleHours()    { return bachelorTitleHours; }
    public String bachelorTitle()       { return bachelorTitle; }
    public String chatPrefixFormat()    { return chatPrefixFormat; }
    public String tabPrefixFormat()     { return tabPrefixFormat; }
    public String bachelorPrefixFormat() { return bachelorPrefixFormat; }

    public boolean friendlyFireEnabled() { return friendlyFireEnabled; }

    public boolean separationEnabled()         { return separationEnabled; }
    public double separationMaxDistance()      { return separationMaxDistance; }
    public double separationDamagePerTick()    { return separationDamagePerTick; }
    public long separationTickPeriodSeconds()  { return separationTickPeriodSeconds; }
    public boolean separationCrossDimension()  { return separationCrossDimension; }
    public String separationWarningMessage()   { return separationWarningMessage; }

    public String databaseFile() { return databaseFile; }
    public long partnerDeathCooldownSeconds() { return partnerDeathCooldownSeconds; }

    public FileConfiguration messages() { return messages; }
    public List<String> messageList(String path) {
        return messages.getStringList(path);
    }
    public String message(String path, String fallback) {
        return messages.getString(path, fallback);
    }
}
