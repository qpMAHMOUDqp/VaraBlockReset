package com.vara.blockreset;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

public class BlockResetCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN = "varablockreset.admin";
    private final VaraBlockReset plugin;

    public BlockResetCommand(VaraBlockReset plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        Msg msg = plugin.msg();
        BlockResetManager mgr = plugin.manager();
        if (!sender.hasPermission(ADMIN)) {
            if (mgr.isEnabled()) msg.send(sender, "time", "time", TimeParser.format(mgr.secondsLeft()));
            else msg.send(sender, "no-permission");
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            plugin.reloadAll();
            msg.send(sender, "reloaded");
            return true;
        }
        if (!mgr.isEnabled() && !sub.equals("help")) {
            msg.send(sender, "reset-disabled");
            return true;
        }
        switch (sub) {
            case "now" -> mgr.resetNow(sender);
            case "stats" -> msg.send(sender, "stats",
                    "count", String.valueOf(mgr.trackedCount()),
                    "interval", TimeParser.format(mgr.intervalSeconds()),
                    "time", TimeParser.format(mgr.secondsLeft()));
            case "time" -> msg.send(sender, "time", "time", TimeParser.format(mgr.secondsLeft()));
            case "interval" -> {
                if (args.length < 2) {
                    msg.send(sender, "usage-interval", "label", label);
                    return true;
                }
                long secs = TimeParser.parseSeconds(args[1]);
                if (secs < 60) {
                    msg.send(sender, "invalid-time", "input", args[1]);
                    return true;
                }
                mgr.setInterval(secs);
                msg.send(sender, "interval-set",
                        "interval", TimeParser.format(secs), "time", TimeParser.format(mgr.secondsLeft()));
            }
            default -> msg.sendList(sender, "help", "label", label);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String @NotNull [] args) {
        if (!sender.hasPermission(ADMIN)) return List.of();
        if (args.length == 1) {
            return List.of("now", "stats", "time", "interval", "reload").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("interval")) return List.of("10m", "15m", "30m", "1h");
        return List.of();
    }
}
