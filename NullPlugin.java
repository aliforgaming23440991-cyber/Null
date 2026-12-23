package dev.nullplugin;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class NullPlugin extends JavaPlugin {

    private TotemUtil totems;
    private NullManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (getConfig().getInt("config-version", 1) < 2) {
            getConfig().set("nulls.max-per-totem", 50);
            getConfig().set("config-version", 2);
            saveConfig();
        }
        totems = new TotemUtil(this);
        manager = new NullManager(this, totems);
        manager.load();
        manager.start();

        Bukkit.getPluginManager().registerEvents(new NullListener(this), this);

        NullCommand nullCommand = new NullCommand(this);
        PluginCommand c1 = getCommand("null");
        if (c1 != null) {
            c1.setExecutor(nullCommand);
            c1.setTabCompleter(nullCommand);
        }
        GrindCommand grindCommand = new GrindCommand(this);
        PluginCommand c2 = getCommand("grind");
        if (c2 != null) {
            c2.setExecutor(grindCommand);
            c2.setTabCompleter(grindCommand);
        }

        // Curse-of-Vanishing totems are converted into THE TOTEM OF NULL within a second.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                totems.scan(p);
            }
        }, 20L, 20L);
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.shutdown();
        }
    }

    public TotemUtil totems() {
        return totems;
    }

    public NullManager manager() {
        return manager;
    }
}
