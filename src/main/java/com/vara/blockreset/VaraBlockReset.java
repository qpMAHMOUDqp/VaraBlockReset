package com.vara.blockreset;

import com.vara.blockreset.hook.CataMinesHook;
import com.vara.blockreset.hook.WorldGuardHook;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * VaraBlockReset - removes every block players placed, on a timer, and (optionally)
 * only lets players break blocks that players placed or blocks inside CataMines mines.
 */
public final class VaraBlockReset extends JavaPlugin {

    private YamlConfiguration messages = new YamlConfiguration();
    private Msg msg;
    private WorldGuardHook worldGuard;
    private CataMinesHook cataMines;
    private BlockResetManager manager;
    private BreakRestrictionListener breakRestriction;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        msg = new Msg(this);
        worldGuard = new WorldGuardHook(this);
        cataMines = new CataMinesHook(this);
        manager = new BlockResetManager(this);
        breakRestriction = new BreakRestrictionListener(this);
        reloadAll();

        Bukkit.getPluginManager().registerEvents(new BlockResetListener(this), this);
        Bukkit.getPluginManager().registerEvents(breakRestriction, this);

        PluginCommand cmd = getCommand("blockreset");
        if (cmd != null) {
            BlockResetCommand executor = new BlockResetCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new ResetExpansion(this).register();
            getLogger().info("Hooked into PlaceholderAPI.");
        }
    }

    @Override
    public void onDisable() {
        if (manager != null) manager.shutdown();
    }

    /** Reloads config.yml and messages.yml and applies them. */
    public void reloadAll() {
        reloadConfig();
        messages = loadYaml("messages.yml");
        msg.reload();
        manager.reload();
        breakRestriction.reload();
    }

    private YamlConfiguration loadYaml(String path) {
        File file = new File(getDataFolder(), path);
        if (!file.exists()) saveResource(path, false);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        try (InputStream in = getResource(path)) {
            if (in != null) yaml.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (IOException ignored) {
        }
        return yaml;
    }

    public YamlConfiguration messages() {
        return messages;
    }

    public Msg msg() {
        return msg;
    }

    public WorldGuardHook worldGuard() {
        return worldGuard;
    }

    public CataMinesHook cataMines() {
        return cataMines;
    }

    public BlockResetManager manager() {
        return manager;
    }
}
