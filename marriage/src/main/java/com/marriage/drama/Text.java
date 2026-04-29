package com.marriage.drama;

import org.bukkit.ChatColor;

import java.util.Map;

/**
 * Tiny templating + colour helper. We deliberately avoid pulling in Adventure
 * MiniMessage to keep dependencies minimal — the messages file uses the
 * legacy &amp;-codes that every server admin already knows.
 */
public final class Text {

    private Text() {}

    public static String colorize(String s) {
        if (s == null) return "";
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    /** Replace {key} placeholders with the given replacements, then colorise. */
    public static String render(String template, Map<String, String> replacements) {
        if (template == null) return "";
        String out = template;
        for (Map.Entry<String, String> e : replacements.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
        }
        return colorize(out);
    }
}
