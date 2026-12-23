package dev.nullplugin;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /grind [null|all] [what]      - wander and fight, or mine/hunt a specific thing
 * /grind stop [null|all]        - stop and follow again
 * what = diamond, ore, iron_ore, coal, oak_log, logs, cobblestone, bone, mobs, animals ... (comma list allowed)
 */
public final class GrindCommand implements TabExecutor {

    private static final String[] COMMON = {
            "ore", "coal", "iron", "copper", "gold", "diamond", "emerald", "lapis_lazuli", "redstone", "quartz",
            "ancient_debris", "logs", "stone", "cobblestone", "dirt", "sand", "gravel", "obsidian", "clay_ball",
            "bone", "rotten_flesh", "string", "gunpowder", "ender_pearl", "mobs", "animals"
    };

    private final NullPlugin plugin;

    public GrindCommand(NullPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isNullName(TotemState ts, String s) {
        if (s.equalsIgnoreCase("all")) {
            return true;
        }
        for (NullUnit u : ts.units) {
            if (u.name.equalsIgnoreCase(s)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (!(sender instanceof Player p)) {
            Msg.send(sender, "Players only.");
            return true;
        }
        UUID tid = plugin.totems().heldId(p);
        if (tid == null) {
            Msg.send(p, "&cHold &8&lTHE TOTEM OF NULL&c in your main or off hand first.");
            return true;
        }
        NullManager m = plugin.manager();
        TotemState ts = m.state(tid);
        if (ts.units.isEmpty()) {
            Msg.send(p, "&cYou have no Nulls.");
            return true;
        }

        boolean stop = a.length > 0 && a[0].equalsIgnoreCase("stop");
        String nameArg = null;
        String whatArg = null;
        if (stop) {
            nameArg = a.length > 1 ? a[1] : null;
        } else if (a.length > 0) {
            if (isNullName(ts, a[0])) {
                nameArg = a[0];
                if (a.length > 1) {
                    whatArg = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length));
                }
            } else {
                // "/grind diamond" = every Null grinds diamond
                whatArg = String.join(" ", a);
            }
        }

        GrindSpec spec = null;
        if (whatArg != null) {
            spec = GrindSpec.parse(whatArg);
            if (spec == null) {
                Msg.send(p, "&cI don't know what \"" + whatArg + "\" is. Try: diamond, ore, iron, coal, logs, "
                        + "cobblestone, bone, mobs ... (an ore, a block, or an item name)");
                return true;
            }
        }

        List<NullUnit> targets = m.resolve(ts, nameArg);
        if (targets.isEmpty()) {
            Msg.send(p, "&cNo Null with that name. Try /null list");
            return true;
        }
        int needTool = 0;
        for (NullUnit u : targets) {
            u.workBlock = null;
            u.mineBlock = null;
            u.mineEnd = 0;
            u.nextScan = 0;
            u.badBlocks.clear();
            u.activeTool = null;
            if (stop) {
                u.mode = NullUnit.Mode.FOLLOW;
                u.spec = null;
            } else {
                u.mode = NullUnit.Mode.GRIND;
                u.spec = spec;
                u.anchor = p.getLocation().clone();
                u.idleUntil = 0;
                u.nextWander = 0;
                if (spec != null && spec.mines() && !m.hasAnyTool(u)) {
                    needTool++;
                }
            }
            m.applyEquipment(u);
        }
        if (stop) {
            Msg.send(p, "Grinding stopped (" + targets.size() + "). They follow you again.");
        } else if (spec == null) {
            Msg.send(p, "&f" + targets.size() + " &7Null(s) are grinding around here. Keep the totem in your hand.");
        } else {
            Msg.send(p, "&f" + targets.size() + " &7Null(s) are grinding &f" + spec.label
                    + "&7. Keep the totem in your hand.");
            if (needTool > 0) {
                Msg.send(p, "&e" + needTool + " of them have no pickaxe/tool yet. Give one with /null inv <name>.");
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player p)) {
            return out;
        }
        UUID tid = plugin.totems().heldId(p);
        TotemState ts = tid == null ? null : plugin.manager().existing(tid);
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        boolean stop = a[0].equalsIgnoreCase("stop");
        boolean nameSlot = a.length == 1 || (a.length == 2 && stop);
        if (nameSlot) {
            if (a.length == 1 && "stop".startsWith(last)) {
                out.add("stop");
            }
            if ("all".startsWith(last)) {
                out.add("all");
            }
            if (ts != null) {
                for (NullUnit u : ts.units) {
                    if (u.name.toLowerCase(Locale.ROOT).startsWith(last)) {
                        out.add(u.name);
                    }
                }
            }
        }
        if (!stop && (a.length == 1 || a.length == 2)) {
            for (String c : COMMON) {
                if (c.startsWith(last)) {
                    out.add(c);
                }
            }
            if (a.length == 2 && last.length() >= 2) {
                int n = 0;
                for (Material mat : Material.values()) {
                    String lower = mat.name().toLowerCase(Locale.ROOT);
                    if (mat.isItem() && lower.startsWith(last) && !out.contains(lower)) {
                        out.add(lower);
                        if (++n >= 30) {
                            break;
                        }
                    }
                }
            }
        }
        return out;
    }
}
