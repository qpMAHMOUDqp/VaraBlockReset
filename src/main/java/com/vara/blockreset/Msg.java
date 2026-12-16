package com.vara.blockreset;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * messages.yml entries to Adventure components (MiniMessage, legacy &-codes also accepted).
 * Every line gets the configured text shadow (Vara style: black). Placeholder values are escaped.
 */
public final class Msg {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final Pattern HEX = Pattern.compile("[&§]#([0-9a-fA-F]{6})");
    private static final Pattern CODE = Pattern.compile("[&§]([0-9a-fk-orA-FK-OR])");
    private static final Map<Character, String> LEGACY = Map.ofEntries(
            Map.entry('0', "black"), Map.entry('1', "dark_blue"), Map.entry('2', "dark_green"),
            Map.entry('3', "dark_aqua"), Map.entry('4', "dark_red"), Map.entry('5', "dark_purple"),
            Map.entry('6', "gold"), Map.entry('7', "gray"), Map.entry('8', "dark_gray"),
            Map.entry('9', "blue"), Map.entry('a', "green"), Map.entry('b', "aqua"),
            Map.entry('c', "red"), Map.entry('d', "light_purple"), Map.entry('e', "yellow"),
            Map.entry('f', "white"), Map.entry('k', "obf"), Map.entry('l', "b"),
            Map.entry('m', "st"), Map.entry('n', "u"), Map.entry('o', "i"), Map.entry('r', "reset"));

    private final VaraBlockReset plugin;
    private String shadowOpen = "<shadow:#000000:1>";

    public Msg(VaraBlockReset plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        String shadow = plugin.getConfig().getString("text-shadow", "#000000");
        shadowOpen = shadow == null || shadow.isBlank() ? "" : "<shadow:" + shadow.trim() + ":1>";
    }

    private YamlConfiguration lang() {
        return plugin.messages();
    }

    private static String toMini(String s) {
        if (s == null || (s.indexOf('&') < 0 && s.indexOf('§') < 0)) return s;
        s = HEX.matcher(s).replaceAll("<#$1>");
        Matcher m = CODE.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String tag = LEGACY.get(Character.toLowerCase(m.group(1).charAt(0)));
            m.appendReplacement(sb, Matcher.quoteReplacement("<" + tag + ">"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private Component parse(String text, String... kv) {
        if (text == null || text.isEmpty()) return Component.empty();
        String mini = toMini(text);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String v = kv[i + 1] == null ? "" : kv[i + 1];
            mini = mini.replace("%" + kv[i] + "%", MM.escapeTags(v));
        }
        try {
            return MM.deserialize(shadowOpen + mini);
        } catch (Exception e) {
            return Component.text(text);
        }
    }

    private boolean has(String key) {
        if (lang().isList(key)) return !lang().getStringList(key).isEmpty();
        String s = lang().getString(key);
        return s != null && !s.isEmpty();
    }

    /** Sends one message with the prefix (lists are sent line by line, without prefix). */
    public void send(CommandSender to, String key, String... kv) {
        if (to == null || !has(key)) return;
        if (lang().isList(key)) {
            sendList(to, key, kv);
            return;
        }
        to.sendMessage(parse(lang().getString("prefix", "") + lang().getString(key, ""), kv));
    }

    public void sendList(CommandSender to, String key, String... kv) {
        if (to == null) return;
        for (String line : lang().getStringList(key)) to.sendMessage(parse(line, kv));
    }

    /** Sends to the action bar instead of chat (no prefix). */
    public void actionBar(org.bukkit.entity.Player to, String key, String... kv) {
        if (to == null || !has(key)) return;
        to.sendActionBar(parse(lang().getString(key, ""), kv));
    }

    /** Broadcast to everyone (no prefix). */
    public void broadcast(String key, String... kv) {
        if (!has(key)) return;
        Bukkit.getServer().sendMessage(parse(lang().getString(key, ""), kv));
    }
}
