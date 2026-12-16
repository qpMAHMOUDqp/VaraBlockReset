package com.vara.blockreset;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

/** %varablockreset_time%, %varablockreset_seconds%, %varablockreset_tracked%, %varablockreset_interval% */
public final class ResetExpansion extends PlaceholderExpansion {

    private final VaraBlockReset plugin;

    public ResetExpansion(VaraBlockReset plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "varablockreset";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Vara";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        BlockResetManager mgr = plugin.manager();
        return switch (params.toLowerCase(java.util.Locale.ROOT)) {
            case "time" -> TimeParser.format(mgr.secondsLeft());
            case "seconds" -> String.valueOf(mgr.secondsLeft());
            case "tracked" -> String.valueOf(mgr.trackedCount());
            case "interval" -> TimeParser.format(mgr.intervalSeconds());
            default -> null;
        };
    }
}
