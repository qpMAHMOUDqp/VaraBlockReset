package com.vara.blockreset;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Players may only break blocks that players placed (the ones the block reset removes),
 * blocks inside CataMines mines, and blocks inside the allowed WorldGuard regions.
 * Everything else (the map, natural blocks) can't be broken.
 */
public class BreakRestrictionListener implements Listener {

    private static final String BYPASS = "varablockreset.break.bypass";

    private final VaraBlockReset plugin;
    private final Map<UUID, Long> lastWarn = new HashMap<>();

    private boolean enabled;
    private boolean creativeBypass;
    private boolean allowMines;
    private final List<String> allowedRegions = new ArrayList<>();
    private final Set<String> worlds = new HashSet<>();
    private boolean warnActionBar;
    private long warnCooldownMs;

    public BreakRestrictionListener(VaraBlockReset plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        FileConfiguration c = plugin.getConfig();
        enabled = c.getBoolean("break-restriction.enabled", true);
        creativeBypass = c.getBoolean("break-restriction.creative-bypass", true);
        allowMines = c.getBoolean("break-restriction.allow-mine-blocks", true);
        allowedRegions.clear();
        allowedRegions.addAll(c.getStringList("break-restriction.allowed-regions"));
        worlds.clear();
        worlds.addAll(c.getStringList("break-restriction.worlds"));
        warnActionBar = "ACTIONBAR".equalsIgnoreCase(c.getString("break-restriction.warning-type", "CHAT"));
        warnCooldownMs = Math.max(0, c.getLong("break-restriction.warning-cooldown-ms", 1500));
    }

    /** True if a player without bypass may break this block. */
    public boolean canBreak(Block block) {
        if (plugin.manager().isTracked(block)) return true;
        Location loc = block.getLocation();
        if (allowMines && plugin.cataMines().isInMine(loc)) return true;
        return !allowedRegions.isEmpty() && plugin.worldGuard().isInAnyRegion(loc, allowedRegions);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!enabled) return;
        Player player = event.getPlayer();
        if (player.hasPermission(BYPASS)) return;
        if (creativeBypass && player.getGameMode() == GameMode.CREATIVE) return;
        Block block = event.getBlock();
        if (!worlds.isEmpty() && !worlds.contains(block.getWorld().getName())) return;
        if (canBreak(block)) return;
        event.setCancelled(true);
        warn(player);
    }

    private void warn(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastWarn.get(player.getUniqueId());
        if (last != null && now - last < warnCooldownMs) return;
        lastWarn.put(player.getUniqueId(), now);
        if (warnActionBar) plugin.msg().actionBar(player, "break-not-allowed");
        else plugin.msg().send(player, "break-not-allowed");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastWarn.remove(event.getPlayer().getUniqueId());
    }
}
