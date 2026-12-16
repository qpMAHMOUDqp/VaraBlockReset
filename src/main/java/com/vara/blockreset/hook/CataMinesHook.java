package com.vara.blockreset.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Optional CataMines support through reflection: "is this block inside a CataMines mine?".
 * Works with CataMines 2.x (de.c4t4lysm) and 3.x (me.catalysmrl). Without CataMines it always says no.
 */
public final class CataMinesHook {

    private final JavaPlugin plugin;
    private boolean warned;

    // 3.x: CataMines.getInstance().getMineManager().getMineAtLocation(Location) -> Optional
    private Object managerV3;
    private Method mineAtLocation;

    // 2.x: MineManager.getInstance().getMines() -> each mine: getWorld() (String), getRegion() (WorldEdit Region)
    private Method getInstanceV2;
    private Method getMinesV2;
    private Method blockVectorAt;

    public CataMinesHook(JavaPlugin plugin) {
        this.plugin = plugin;
        Plugin cm = Bukkit.getPluginManager().getPlugin("CataMines");
        if (cm == null || !cm.isEnabled()) return;
        ClassLoader cl = cm.getClass().getClassLoader();
        try {
            Class<?> main = Class.forName("me.catalysmrl.catamines.CataMines", true, cl);
            managerV3 = main.getMethod("getMineManager").invoke(cm);
            mineAtLocation = managerV3.getClass().getMethod("getMineAtLocation", Location.class);
            plugin.getLogger().info("Hooked into CataMines (3.x).");
            return;
        } catch (Throwable ignored) {
            managerV3 = null;
            mineAtLocation = null;
        }
        try {
            Class<?> mgr = Class.forName("de.c4t4lysm.catamines.schedulers.MineManager", true, cl);
            getInstanceV2 = mgr.getMethod("getInstance");
            getMinesV2 = mgr.getMethod("getMines");
            Class<?> bv3 = Class.forName("com.sk89q.worldedit.math.BlockVector3", true, cl);
            blockVectorAt = bv3.getMethod("at", int.class, int.class, int.class);
            plugin.getLogger().info("Hooked into CataMines (2.x).");
        } catch (Throwable t) {
            getInstanceV2 = null;
            plugin.getLogger().warning("CataMines found but the hook failed: " + t);
        }
    }

    public boolean isReady() {
        return mineAtLocation != null || getInstanceV2 != null;
    }

    /** True if the block location is inside any CataMines mine. */
    public boolean isInMine(Location loc) {
        if (loc.getWorld() == null) return false;
        try {
            if (mineAtLocation != null) {
                return ((Optional<?>) mineAtLocation.invoke(managerV3, loc)).isPresent();
            }
            if (getInstanceV2 == null) return false;
            Object manager = getInstanceV2.invoke(null);
            if (manager == null) return false;
            String world = loc.getWorld().getName();
            Object vec = null;
            for (Object mine : (Iterable<?>) getMinesV2.invoke(manager)) {
                Object mineWorld = mine.getClass().getMethod("getWorld").invoke(mine);
                if (!world.equals(mineWorld)) continue;
                Object region = mine.getClass().getMethod("getRegion").invoke(mine);
                if (region == null) continue;
                if (vec == null) vec = blockVectorAt.invoke(null, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
                Method contains = findContains(region.getClass(), vec.getClass());
                if (contains != null && (Boolean) contains.invoke(region, vec)) return true;
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("CataMines mine check failed: " + t);
            }
        }
        return false;
    }

    private static Method findContains(Class<?> regionClass, Class<?> vecClass) {
        for (Method m : regionClass.getMethods()) {
            if (m.getName().equals("contains") && m.getParameterCount() == 1
                    && m.getParameterTypes()[0].isAssignableFrom(vecClass)) return m;
        }
        return null;
    }
}
