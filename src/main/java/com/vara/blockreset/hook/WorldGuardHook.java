package com.vara.blockreset.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.Collection;

/**
 * Optional WorldGuard support through reflection, so the plugin works with or without WorldGuard
 * and does not need it at compile time.
 */
public final class WorldGuardHook {

    private final JavaPlugin plugin;
    private boolean ready;
    private Object regionContainer;
    private Method createQuery;
    private Method getApplicableRegions;
    private Method adaptLocation;
    private Method getId;

    public WorldGuardHook(JavaPlugin plugin) {
        this.plugin = plugin;
        Plugin wg = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null || !wg.isEnabled()) return;
        try {
            ClassLoader cl = wg.getClass().getClassLoader();
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard", true, cl);
            Object instance = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgClass.getMethod("getPlatform").invoke(instance);
            Class<?> platformClass = Class.forName("com.sk89q.worldguard.internal.platform.WorldGuardPlatform", true, cl);
            regionContainer = platformClass.getMethod("getRegionContainer").invoke(platform);
            Class<?> containerClass = Class.forName("com.sk89q.worldguard.protection.regions.RegionContainer", true, cl);
            createQuery = containerClass.getMethod("createQuery");
            Class<?> queryClass = Class.forName("com.sk89q.worldguard.protection.regions.RegionQuery", true, cl);
            Class<?> weLocation = Class.forName("com.sk89q.worldedit.util.Location", true, cl);
            getApplicableRegions = queryClass.getMethod("getApplicableRegions", weLocation);
            Class<?> adapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, cl);
            adaptLocation = adapter.getMethod("adapt", Location.class);
            Class<?> regionClass = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedRegion", true, cl);
            getId = regionClass.getMethod("getId");
            ready = true;
            plugin.getLogger().info("Hooked into WorldGuard.");
        } catch (Throwable t) {
            plugin.getLogger().warning("WorldGuard found but the hook failed: " + t);
        }
    }

    public boolean isReady() {
        return ready;
    }

    /** True if the location is inside any region whose id is in the list (case-insensitive). */
    public boolean isInAnyRegion(Location loc, Collection<String> regionIds) {
        if (!ready || regionIds.isEmpty() || loc.getWorld() == null) return false;
        try {
            Object query = createQuery.invoke(regionContainer);
            Object weLoc = adaptLocation.invoke(null, loc);
            Object set = getApplicableRegions.invoke(query, weLoc);
            for (Object region : (Iterable<?>) set) {
                String id = (String) getId.invoke(region);
                for (String wanted : regionIds) {
                    if (wanted.equalsIgnoreCase(id)) return true;
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("WorldGuard region check failed: " + t);
        }
        return false;
    }
}
