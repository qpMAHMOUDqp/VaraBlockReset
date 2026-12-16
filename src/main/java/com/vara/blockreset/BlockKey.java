package com.vara.blockreset;

import org.bukkit.block.Block;

/** A block position that doesn't hold a World reference (safe to keep across world unloads and restarts). */
public record BlockKey(String world, int x, int y, int z) {

    public static BlockKey of(Block b) {
        return new BlockKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }
}
