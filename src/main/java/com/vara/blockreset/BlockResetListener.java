package com.vara.blockreset;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class BlockResetListener implements Listener {

    private final VaraBlockReset plugin;
    private final NamespacedKey fallingKey;

    public BlockResetListener(VaraBlockReset plugin) {
        this.plugin = plugin;
        this.fallingKey = new NamespacedKey(plugin, "tracked_falling");
    }

    private BlockResetManager mgr() {
        return plugin.manager();
    }

    private boolean ignored(Player player) {
        GameMode gm = player.getGameMode();
        return gm == GameMode.SPECTATOR || mgr().isPermanent(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        BlockResetManager mgr = mgr();
        if (!mgr.isEnabled()) return;
        Player player = event.getPlayer();
        List<BlockState> replaced = event instanceof BlockMultiPlaceEvent multi
                ? multi.getReplacedBlockStates()
                : List.of(event.getBlockReplacedState());

        if (mgr.isPermanent(player)) {
            // Creative / permanent-permission changes are part of the map: forget anything we tracked here.
            for (BlockState s : replaced) mgr.untrack(s.getBlock());
            return;
        }
        if (ignored(player)) return;
        Block placed = event.getBlockPlaced();
        if (!mgr.canTrack(placed)) return;

        for (BlockState s : replaced) {
            mgr.track(new BlockKey(s.getWorld().getName(), s.getX(), s.getY(), s.getZ()), s.getBlockData().getAsString());
        }
        trackSecondHalf(placed);
    }

    /** Doors, tall flowers and beds place their second half after the event fires. */
    private void trackSecondHalf(Block placed) {
        BlockData data = placed.getBlockData();
        Block other = null;
        if (data instanceof Bisected bis && bis.getHalf() == Bisected.Half.BOTTOM) {
            other = placed.getRelative(BlockFace.UP);
        } else if (data instanceof Bed bed && bed.getPart() == Bed.Part.FOOT) {
            other = placed.getRelative(bed.getFacing());
        }
        if (other == null) return;
        Block second = other;
        Material type = placed.getType();
        // If the second half is already there, the original was air (it must have been replaceable).
        String original = second.getType() == type ? Material.AIR.createBlockData().getAsString()
                : second.getBlockData().getAsString();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (second.getType() == type) mgr().track(BlockKey.of(second), original);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        BlockResetManager mgr = mgr();
        Block block = event.getBlock();
        if (!mgr.isTracked(block)) return;
        if (mgr.isPermanent(event.getPlayer())) {
            mgr.untrack(block);
            return;
        }
        // Keep tracking only when the original was a liquid (e.g. a block placed over water: put the water back).
        // Anything else is untracked: air needs no restore, and restoring a real block the player just mined
        // (e.g. a natural slab they waterlogged with a bucket) would duplicate it.
        if (!BlockResetManager.isLiquidData(mgr.getOriginal(block))) mgr.untrack(block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        BlockResetManager mgr = mgr();
        if (!mgr.isEnabled()) return;
        Block block = event.getBlock();
        if (mgr.isPermanent(event.getPlayer())) {
            mgr.untrack(block);
            return;
        }
        if (!mgr.trackBuckets() || ignored(event.getPlayer()) || !mgr.canTrack(block)) return;
        mgr.snapshot(block); // the liquid isn't placed yet, so this is the original block
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        BlockResetManager mgr = mgr();
        if (!mgr.isEnabled() || !mgr.trackFlow()) return;
        if (!mgr.isTracked(event.getBlock())) return;
        Block to = event.getToBlock();
        // Only snapshot empty space. If water washes away a natural torch/flower, it drops as an item;
        // restoring it as well would duplicate it.
        if (!to.getType().isAir() && !to.isLiquid()) return;
        if (mgr.canTrack(to)) mgr.snapshot(to);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        handlePiston(event.getBlock(), event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        handlePiston(event.getBlock(), event.getBlocks(), event.getDirection());
    }

    /**
     * When a piston moves PLAYER-PLACED blocks, the spots they land on are snapshotted (before the move),
     * so the reset removes them there. Their old spots stay tracked. Natural blocks are never snapshotted:
     * pushing a natural ore, mining it, and having the reset put it back would be a dupe.
     * {@code direction} is the direction the blocks move (for both extend and retract).
     */
    private void handlePiston(Block piston, List<Block> moved, BlockFace direction) {
        BlockResetManager mgr = mgr();
        if (!mgr.isEnabled() || !mgr.trackPistons()) return;
        Set<Block> movedSet = new LinkedHashSet<>(moved);
        List<Block> destinations = new ArrayList<>();
        for (Block b : moved) {
            if (!mgr.isTracked(b)) continue;
            Block dest = b.getRelative(direction);
            if (!movedSet.contains(dest)) destinations.add(dest); // a moved block's spot is handled by its own entry
        }
        if (mgr.isTracked(piston)) {
            Block head = piston.getRelative(direction); // the extending piston head
            if (!movedSet.contains(head)) destinations.add(head);
        }
        for (Block dest : destinations) {
            if (mgr.canTrack(dest) && (dest.getType().isAir() || dest.isLiquid())) mgr.snapshot(dest);
        }
        // A tracked block pushed onto an untracked spot that another moved block left: track that spot too.
        for (Block b : moved) {
            Block dest = b.getRelative(direction);
            if (mgr.isTracked(b) && movedSet.contains(dest) && !mgr.isTracked(dest) && mgr.canTrack(dest)) {
                mgr.track(BlockKey.of(dest), org.bukkit.Material.AIR.createBlockData().getAsString());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFalling(EntityChangeBlockEvent event) {
        BlockResetManager mgr = mgr();
        if (!mgr.isEnabled() || !mgr.trackFalling()) return;
        if (!(event.getEntity() instanceof FallingBlock falling)) return;
        Block block = event.getBlock();
        if (event.getTo().isAir()) {
            // A block starts falling: remember whether it was a player block.
            if (mgr.isTracked(block)) {
                falling.getPersistentDataContainer().set(fallingKey, PersistentDataType.BYTE, (byte) 1);
            }
        } else if (falling.getPersistentDataContainer().has(fallingKey, PersistentDataType.BYTE)) {
            if (mgr.canTrack(block)) mgr.snapshot(block); // it landed: remember what was there before
        }
    }
}
