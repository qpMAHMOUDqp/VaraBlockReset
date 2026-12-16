package com.vara.blockreset;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.scheduler.BukkitTask;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Tracks blocks placed by players and puts the original block back on every reset.
 * Data survives restarts (blockreset-data.txt).
 */
public class BlockResetManager {

    private static final String AIR = Material.AIR.createBlockData().getAsString();

    private final VaraBlockReset plugin;
    private final File dataFile;
    /** position -> the block data that was there BEFORE the player changed it */
    private final Map<BlockKey, String> tracked = new LinkedHashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "VaraBlockReset-IO");
        t.setDaemon(true);
        return t;
    });

    private boolean enabled;
    private long intervalSeconds = 900;
    private long secondsLeft = -1;
    private final Set<Long> warnTimes = new HashSet<>();
    private int blocksPerTick = 500;
    private final List<String> protectedRegions = new ArrayList<>();
    private final Set<String> disabledWorlds = new HashSet<>();
    private boolean trackBuckets, trackFlow, trackPistons, trackFalling;
    private boolean creativePermanent;

    private BukkitTask timer;
    private BukkitTask saveTask;
    private BukkitTask resetTask;
    private List<Map.Entry<BlockKey, String>> pending;
    private int pendingIndex;
    private int restored;
    private boolean dirty;

    public BlockResetManager(VaraBlockReset plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.txt");
        load();
    }

    public void reload() {
        FileConfiguration c = plugin.getConfig();
        enabled = c.getBoolean("block-reset.enabled", true);
        long parsed = TimeParser.parseSeconds(c.getString("block-reset.interval", "15m"));
        if (parsed < 60) {
            plugin.getLogger().warning("config.yml: block-reset.interval is invalid or under 1 minute, using 15m");
            parsed = 900;
        }
        intervalSeconds = parsed;
        warnTimes.clear();
        for (Integer i : c.getIntegerList("block-reset.warn-times")) warnTimes.add(i.longValue());
        blocksPerTick = Math.max(10, c.getInt("block-reset.blocks-per-tick", 500));
        protectedRegions.clear();
        protectedRegions.addAll(c.getStringList("block-reset.protected-regions"));
        disabledWorlds.clear();
        disabledWorlds.addAll(c.getStringList("block-reset.disabled-worlds"));
        trackBuckets = c.getBoolean("block-reset.track-buckets", true);
        trackFlow = c.getBoolean("block-reset.track-liquid-flow", true);
        trackPistons = c.getBoolean("block-reset.track-pistons", true);
        trackFalling = c.getBoolean("block-reset.track-falling-blocks", true);
        creativePermanent = c.getBoolean("block-reset.creative-changes-are-permanent", true);

        if (secondsLeft < 0 || secondsLeft > intervalSeconds) secondsLeft = intervalSeconds;

        if (enabled && timer == null) {
            timer = Bukkit.getScheduler().runTaskTimer(plugin, this::tickTimer, 20L, 20L);
        } else if (!enabled && timer != null) {
            timer.cancel();
            timer = null;
        }
        if (saveTask == null) {
            saveTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (dirty) saveAsync();
            }, 600L, 600L);
        }
    }

    private void tickTimer() {
        if (isResetting()) return;
        secondsLeft--;
        if (warnTimes.contains(secondsLeft) && !tracked.isEmpty()) {
            plugin.msg().broadcast("warning", "time", TimeParser.format(secondsLeft));
        }
        if (secondsLeft <= 0) {
            secondsLeft = intervalSeconds;
            resetNow(null);
        }
    }

    // ------------------------------------------------------------------ tracking

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Players whose block changes are part of the map: never tracked, and anything they replace
     * or break stops being tracked (creative players, or the varablockreset.permanent permission).
     */
    public boolean isPermanent(org.bukkit.entity.Player player) {
        if (player.hasPermission("varablockreset.permanent")) return true;
        return creativePermanent && player.getGameMode() == org.bukkit.GameMode.CREATIVE;
    }

    public boolean trackBuckets() {
        return trackBuckets;
    }

    public boolean trackFlow() {
        return trackFlow;
    }

    public boolean trackPistons() {
        return trackPistons;
    }

    public boolean trackFalling() {
        return trackFalling;
    }

    /** Whether changes at this block may be tracked (module on, world allowed, not in a protected region). */
    public boolean canTrack(Block block) {
        if (!enabled) return false;
        if (disabledWorlds.contains(block.getWorld().getName())) return false;
        return !plugin.worldGuard().isInAnyRegion(block.getLocation(), protectedRegions);
    }

    /** Remember the block's CURRENT data as the original, unless this position is already tracked. */
    public void snapshot(Block block) {
        track(BlockKey.of(block), block.getBlockData().getAsString());
    }

    public void track(BlockKey key, String originalData) {
        if (tracked.putIfAbsent(key, originalData) == null) dirty = true;
    }

    public void untrack(Block block) {
        if (tracked.remove(BlockKey.of(block)) != null) dirty = true;
    }

    public boolean isTracked(Block block) {
        return !tracked.isEmpty() && tracked.containsKey(BlockKey.of(block));
    }

    public String getOriginal(Block block) {
        return tracked.get(BlockKey.of(block));
    }

    public static boolean isAirData(String data) {
        return data == null || data.equals(AIR) || data.startsWith("minecraft:air") || data.startsWith("minecraft:cave_air");
    }

    /** Water/lava/bubble columns: worth restoring even after the block on top of them was mined. */
    public static boolean isLiquidData(String data) {
        return data != null && (data.startsWith("minecraft:water") || data.startsWith("minecraft:lava")
                || data.startsWith("minecraft:bubble_column"));
    }

    public int trackedCount() {
        return tracked.size();
    }

    public long secondsLeft() {
        return Math.max(0, secondsLeft);
    }

    public long intervalSeconds() {
        return intervalSeconds;
    }

    public void setInterval(long seconds) {
        intervalSeconds = seconds;
        secondsLeft = seconds;
        plugin.getConfig().set("block-reset.interval", TimeParser.format(seconds).replace(" ", ""));
        plugin.saveConfig();
    }

    // ------------------------------------------------------------------ reset

    public boolean isResetting() {
        return resetTask != null;
    }

    /** @return false if a reset is already running */
    public boolean resetNow(CommandSender sender) {
        if (isResetting()) {
            plugin.msg().send(sender, "already-running");
            return false;
        }
        if (tracked.isEmpty()) {
            if (sender != null) plugin.msg().send(sender, "nothing");
            return true;
        }
        pending = new ArrayList<>(tracked.entrySet().size());
        for (Map.Entry<BlockKey, String> e : tracked.entrySet()) pending.add(Map.entry(e.getKey(), e.getValue()));
        tracked.clear();
        dirty = true;
        pendingIndex = 0;
        restored = 0;
        plugin.msg().broadcast("started", "count", String.valueOf(pending.size()));
        resetTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> processBatch(blocksPerTick), 1L, 1L);
        return true;
    }

    private void processBatch(int max) {
        int end = (int) Math.min(pending.size(), (long) pendingIndex + max); // long: avoids overflow when max = MAX_VALUE
        for (; pendingIndex < end; pendingIndex++) {
            Map.Entry<BlockKey, String> e = pending.get(pendingIndex);
            BlockKey k = e.getKey();
            World world = Bukkit.getWorld(k.world());
            if (world == null) {
                tracked.putIfAbsent(k, e.getValue()); // world not loaded - keep it for the next reset
                continue;
            }
            BlockData data;
            try {
                data = Bukkit.createBlockData(e.getValue());
            } catch (IllegalArgumentException ex) {
                data = Material.AIR.createBlockData();
            }
            Block block = world.getBlockAt(k.x(), k.y(), k.z());
            if (!block.getBlockData().equals(data)) {
                block.setBlockData(data, false);
                restored++;
            }
        }
        if (pendingIndex >= pending.size()) finishReset();
    }

    private void finishReset() {
        if (resetTask != null) resetTask.cancel();
        resetTask = null;
        pending = null;
        plugin.msg().broadcast("finished", "count", String.valueOf(restored));
        plugin.getLogger().info("Block reset finished: " + restored + " blocks restored.");
        saveAsync();
    }

    public void shutdown() {
        if (timer != null) timer.cancel();
        if (saveTask != null) saveTask.cancel();
        timer = null;
        saveTask = null;
        if (isResetting()) processBatch(Integer.MAX_VALUE); // finish the running reset before the server stops
        io.shutdown();
        try {
            io.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        write(snapshotLines());
    }

    // ------------------------------------------------------------------ storage

    private List<String> snapshotLines() {
        List<String> lines = new ArrayList<>(tracked.size());
        for (Map.Entry<BlockKey, String> e : tracked.entrySet()) {
            BlockKey k = e.getKey();
            lines.add(k.world() + '\t' + k.x() + '\t' + k.y() + '\t' + k.z() + '\t' + e.getValue());
        }
        return lines;
    }

    private void saveAsync() {
        dirty = false;
        List<String> lines = snapshotLines();
        if (io.isShutdown()) {
            write(lines);
        } else {
            io.execute(() -> write(lines));
        }
    }

    private synchronized void write(List<String> lines) {
        try {
            File dir = dataFile.getParentFile();
            if (!dir.exists()) dir.mkdirs();
            File tmp = new File(dir, dataFile.getName() + ".tmp");
            try (BufferedWriter w = Files.newBufferedWriter(tmp.toPath(), StandardCharsets.UTF_8)) {
                for (String line : lines) {
                    w.write(line);
                    w.newLine();
                }
            }
            Files.move(tmp.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save blockreset-data.txt: " + e.getMessage());
        }
    }

    private void load() {
        if (!dataFile.exists()) return;
        try (BufferedReader r = Files.newBufferedReader(dataFile.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length != 5) continue;
                try {
                    tracked.put(new BlockKey(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])), p[4]);
                } catch (NumberFormatException ignored) {
                }
            }
            plugin.getLogger().info("Loaded " + tracked.size() + " tracked placed blocks.");
        } catch (IOException e) {
            plugin.getLogger().severe("Could not load blockreset-data.txt: " + e.getMessage());
        }
    }
}
