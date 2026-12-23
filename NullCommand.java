package dev.nullplugin;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class NullCommand implements TabExecutor {

    private static final List<String> SUBS = List.of(
            "gui", "list", "stats", "inv", "follow", "stay", "come", "attack", "unattack", "team", "unteam",
            "break", "build", "stop", "dismiss", "help", "admin");

    private final NullPlugin plugin;

    public NullCommand(NullPlugin plugin) {
        this.plugin = plugin;
    }

    private NullManager mgr() {
        return plugin.manager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (!(sender instanceof Player p)) {
            Msg.send(sender, "Players only.");
            return true;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) {
            help(p);
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) {
            admin(p, a);
            return true;
        }
        UUID tid = plugin.totems().heldId(p);
        if (tid == null) {
            Msg.send(p, "&cHold &8&lTHE TOTEM OF NULL&c in your main or off hand first.");
            return true;
        }
        TotemState ts = mgr().state(tid);

        switch (sub) {
            case "gui" -> new Menus.Main(plugin, p, tid).open();
            case "stats" -> {
                int cap = plugin.getConfig().getInt("nulls.max-per-totem", 50);
                Msg.send(p, "Tokens: &f" + ts.tokens + "&7  Kills: &f" + ts.kills
                        + "&7  Nulls: &f" + ts.units.size() + "/" + cap);
            }
            case "list" -> {
                if (ts.units.isEmpty()) {
                    Msg.send(p, "You have no Nulls. Shift + right-click the totem to recruit.");
                    return true;
                }
                for (NullUnit u : ts.units) {
                    boolean active = u.npc != null && u.npc.isSpawned();
                    p.sendMessage(Msg.c("&8 - " + (u.elite ? "&6" : "&f") + u.name + " &7[" + u.mode.name()
                            + (active ? "" : ", resting") + "]"));
                }
            }
            case "inv" -> {
                if (a.length < 2) {
                    Msg.send(p, "Usage: /null inv <name>");
                    return true;
                }
                List<NullUnit> r = mgr().resolve(ts, a[1]);
                if (r.isEmpty() || a[1].equalsIgnoreCase("all")) {
                    Msg.send(p, "&cNo Null with that name. Try /null list");
                    return true;
                }
                p.openInventory(r.get(0).inventory);
            }
            case "follow", "stay", "come" -> {
                List<NullUnit> r = mgr().resolve(ts, a.length > 1 ? a[1] : null);
                if (r.isEmpty()) {
                    Msg.send(p, "&cNo Null with that name.");
                    return true;
                }
                for (NullUnit u : r) {
                    u.workBlock = null;
                    if (sub.equals("follow")) {
                        u.mode = NullUnit.Mode.FOLLOW;
                    } else if (sub.equals("stay")) {
                        u.mode = NullUnit.Mode.STAY;
                        u.stayPoint = u.npc != null && u.npc.isSpawned()
                                ? u.npc.getEntity().getLocation() : p.getLocation();
                    } else if (u.npc != null && u.npc.isSpawned()) {
                        u.npc.teleport(p.getLocation(), TeleportCause.PLUGIN);
                    }
                }
                Msg.send(p, "Done (" + r.size() + ").");
            }
            case "attack", "unattack", "team", "unteam" -> playerList(p, ts, sub, a);
            case "break" -> region(p, ts, a, false);
            case "build" -> region(p, ts, a, true);
            case "stop" -> {
                List<NullUnit> r = mgr().resolve(ts, a.length > 1 ? a[1] : null);
                if (a.length <= 1) {
                    ts.job = null;
                }
                for (NullUnit u : r) {
                    u.mode = NullUnit.Mode.FOLLOW;
                    u.workBlock = null;
                }
                Msg.send(p, "Stopped. The Nulls follow you.");
            }
            case "dismiss" -> {
                if (a.length < 2 || a[1].equalsIgnoreCase("all")) {
                    Msg.send(p, "Usage: /null dismiss <name>  (use the menu to dismiss everyone)");
                    return true;
                }
                List<NullUnit> r = mgr().resolve(ts, a[1]);
                if (r.isEmpty()) {
                    Msg.send(p, "&cNo Null with that name.");
                    return true;
                }
                mgr().dismiss(ts, r.get(0), p);
                Msg.send(p, "Dismissed. Items returned to you.");
            }
            default -> help(p);
        }
        return true;
    }

    private void help(Player p) {
        p.sendMessage(Msg.c("&8&l=== THE TOTEM OF NULL ==="));
        String[] lines = {
                "&7Hold the totem (main/off hand). &fShift + right-click &7it for the menu.",
                "&f/null gui|list|stats",
                "&f/null inv <name> &7- edit a Null's inventory (gapples, mace, wind charges, blocks)",
                "&f/null follow|stay|come [name]",
                "&f/grind [name] &7- roam & fight.  &f/grind stop [name]",
                "&f/null attack <player> &7- Nulls hunt that player;  &f/null unattack <player>",
                "&f/null team <player> &7- Nulls never hurt them;  &f/null unteam <player>",
                "&f/null break 16x12[xDepth] [name] &7- aim at the bottom-centre of the wall",
                "&f/null build 8x4[xDepth] <block> [name] &7- builds on the wall you look at",
                "&f/null stop [name] &7- cancel jobs / grinding",
                "&f/null dismiss <name>"
        };
        for (String l : lines) {
            p.sendMessage(Msg.c(l));
        }
    }

    private void playerList(Player p, TotemState ts, String sub, String[] a) {
        if (a.length < 2) {
            Msg.send(p, "Usage: /null " + sub + " <player>");
            return;
        }
        UUID id;
        String shown;
        Player online = Bukkit.getPlayerExact(a[1]);
        if (online != null) {
            id = online.getUniqueId();
            shown = online.getName();
        } else {
            OfflinePlayer off = Bukkit.getOfflinePlayerIfCached(a[1]);
            if (off == null) {
                Msg.send(p, "&cUnknown player: " + a[1]);
                return;
            }
            id = off.getUniqueId();
            shown = off.getName() != null ? off.getName() : a[1];
        }
        if (id.equals(p.getUniqueId())) {
            Msg.send(p, "&cThat's you.");
            return;
        }
        switch (sub) {
            case "attack" -> {
                ts.team.remove(id);
                ts.attack.add(id);
                Msg.send(p, "The Nulls will hunt &c" + shown + "&7.");
            }
            case "unattack" -> {
                ts.attack.remove(id);
                ts.threats.remove(id);
                Msg.send(p, "The Nulls stop hunting &f" + shown + "&7.");
            }
            case "team" -> {
                ts.attack.remove(id);
                ts.threats.remove(id);
                ts.team.add(id);
                Msg.send(p, "&a" + shown + "&7 is now friendly with the Nulls.");
            }
            default -> {
                ts.team.remove(id);
                Msg.send(p, "&f" + shown + "&7 is no longer on your team.");
            }
        }
        mgr().markDirty();
    }

    private int[] parseDims(String s) {
        String[] parts = s.toLowerCase(Locale.ROOT).split("x");
        if (parts.length < 2 || parts.length > 3) {
            return null;
        }
        try {
            int w = Integer.parseInt(parts[0]);
            int h = Integer.parseInt(parts[1]);
            int d = parts.length == 3 ? Integer.parseInt(parts[2]) : 1;
            if (w < 1 || h < 1 || d < 1) {
                return null;
            }
            return new int[]{w, h, d};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void region(Player p, TotemState ts, String[] a, boolean build) {
        if (a.length < 2) {
            Msg.send(p, build ? "Usage: /null build 8x4[xDepth] <block> [name]"
                    : "Usage: /null break 16x12[xDepth] [name]");
            return;
        }
        int[] dims = parseDims(a[1]);
        if (dims == null) {
            Msg.send(p, "&cSize must look like 16x12 (or 16x12x3).");
            return;
        }
        var cfg = plugin.getConfig();
        int w = dims[0];
        int h = dims[1];
        int d = dims[2];
        if (w > cfg.getInt("work.max-width", 32) || h > cfg.getInt("work.max-height", 32)
                || d > cfg.getInt("work.max-depth", 8) || w * h * d > cfg.getInt("work.max-blocks", 2048)) {
            Msg.send(p, "&cThat area is too big (see work.* in config.yml).");
            return;
        }
        Material mat = null;
        String nameArg;
        if (build) {
            if (a.length < 3) {
                Msg.send(p, "Usage: /null build 8x4[xDepth] <block> [name]");
                return;
            }
            mat = Material.matchMaterial(a[2]);
            if (mat == null || !mat.isBlock() || !mat.isItem()) {
                Msg.send(p, "&cUnknown block: " + a[2]);
                return;
            }
            nameArg = a.length > 3 ? a[3] : null;
        } else {
            nameArg = a.length > 2 ? a[2] : null;
        }
        List<NullUnit> workers = mgr().resolve(ts, nameArg);
        if (workers.isEmpty()) {
            Msg.send(p, "&cNo Nulls to do that.");
            return;
        }
        int range = cfg.getInt("work.range", 40);
        Block target = p.getTargetBlockExact(range);
        BlockFace face = p.getTargetBlockFace(range);
        if (target == null || face == null) {
            Msg.send(p, "&cLook at a block first.");
            return;
        }
        List<Block> blocks = WorkJob.region(target, face, w, h, d, build);
        blocks.removeIf(b -> b.getY() < b.getWorld().getMinHeight() || b.getY() >= b.getWorld().getMaxHeight());
        if (blocks.isEmpty()) {
            Msg.send(p, "&cNothing to do there.");
            return;
        }
        blocks.sort(Comparator.comparingInt(Block::getY));
        if (!build) {
            Collections.reverse(blocks);
        }
        for (NullUnit u : ts.units) {
            if (u.mode == NullUnit.Mode.WORK) {
                u.mode = NullUnit.Mode.FOLLOW;
            }
            u.workBlock = null;
        }
        ts.job = new WorkJob(build ? WorkJob.Type.BUILD : WorkJob.Type.BREAK, new ArrayDeque<>(blocks), mat,
                blocks.size());
        for (NullUnit u : workers) {
            u.mode = NullUnit.Mode.WORK;
        }
        Msg.send(p, (build ? "Building " : "Breaking ") + "&f" + blocks.size() + " &7blocks with &f"
                + workers.size() + " &7Null(s). Use /null stop to cancel.");
    }

    private void admin(Player p, String[] a) {
        if (!p.hasPermission("totemofnull.admin")) {
            Msg.send(p, "&cNo permission.");
            return;
        }
        if (a.length >= 2 && a[1].equalsIgnoreCase("totem")) {
            p.getInventory().addItem(plugin.totems().newCursedTotem());
            Msg.send(p, "Given a Curse-of-Vanishing totem. It converts within a second.");
        } else if (a.length >= 3 && a[1].equalsIgnoreCase("tokens")) {
            UUID tid = plugin.totems().heldId(p);
            if (tid == null) {
                Msg.send(p, "&cHold a THE TOTEM OF NULL first.");
                return;
            }
            try {
                TotemState ts = mgr().state(tid);
                ts.tokens += Integer.parseInt(a[2]);
                mgr().markDirty();
                Msg.send(p, "Tokens: &f" + ts.tokens);
            } catch (NumberFormatException ex) {
                Msg.send(p, "&cNot a number.");
            }
        } else if (a.length >= 3 && a[1].equalsIgnoreCase("give")) {
            // /null admin give <amount> [player] [elite]
            int amount;
            try {
                amount = Integer.parseInt(a[2]);
            } catch (NumberFormatException ex) {
                Msg.send(p, "&cNot a number.");
                return;
            }
            if (amount < 1) {
                Msg.send(p, "&cAmount must be at least 1.");
                return;
            }
            Player target = p;
            boolean elite = false;
            for (int i = 3; i < a.length; i++) {
                if (a[i].equalsIgnoreCase("elite")) {
                    elite = true;
                } else {
                    target = Bukkit.getPlayerExact(a[i]);
                    if (target == null) {
                        Msg.send(p, "&cPlayer not online: " + a[i]);
                        return;
                    }
                }
            }
            UUID tid = plugin.totems().heldId(target);
            if (tid == null) {
                Msg.send(p, "&c" + target.getName() + " must hold THE TOTEM OF NULL in a hand.");
                return;
            }
            TotemState ts = mgr().state(tid);
            int made = mgr().giveFree(target, ts, amount, elite);
            if (made == 0) {
                Msg.send(p, "&cThat totem is at the Null limit.");
            } else {
                Msg.send(p, "Gave &f" + made + (elite ? " elite" : "") + " &7free Null(s) to &f" + target.getName() + "&7.");
                if (!target.equals(p)) {
                    Msg.send(target, "&f" + made + " &7Null(s) join you.");
                }
            }
        } else {
            Msg.send(p, "/null admin totem | tokens <n> | give <amount> [player] [elite]");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player p)) {
            return out;
        }
        if (a.length == 1) {
            for (String s : SUBS) {
                if (s.startsWith(a[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
            return out;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        if (sub.equals("admin") && p.hasPermission("totemofnull.admin")) {
            if (a.length == 2) {
                for (String s : List.of("totem", "tokens", "give")) {
                    if (s.startsWith(last)) {
                        out.add(s);
                    }
                }
            } else if (a.length >= 4 && a[1].equalsIgnoreCase("give")) {
                if ("elite".startsWith(last)) {
                    out.add("elite");
                }
                for (Player o : Bukkit.getOnlinePlayers()) {
                    if (o.getName().toLowerCase(Locale.ROOT).startsWith(last)) {
                        out.add(o.getName());
                    }
                }
            }
            return out;
        }
        if (a.length == 2 && List.of("attack", "unattack", "team", "unteam").contains(sub)) {
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (o.getName().toLowerCase(Locale.ROOT).startsWith(last) && !o.equals(p)) {
                    out.add(o.getName());
                }
            }
            return out;
        }
        if (sub.equals("build") && a.length == 3) {
            for (Material m : Material.values()) {
                if (!m.isLegacy() && m.isBlock() && m.isItem()
                        && m.name().toLowerCase(Locale.ROOT).startsWith(last)) {
                    out.add(m.name().toLowerCase(Locale.ROOT));
                    if (out.size() >= 30) {
                        break;
                    }
                }
            }
            return out;
        }
        boolean nameSlot = (List.of("inv", "follow", "stay", "come", "stop", "dismiss").contains(sub) && a.length == 2)
                || (sub.equals("break") && a.length == 3) || (sub.equals("build") && a.length == 4);
        if (nameSlot) {
            UUID tid = plugin.totems().heldId(p);
            if (tid != null && mgr().existing(tid) != null) {
                for (NullUnit u : mgr().existing(tid).units) {
                    if (u.name.toLowerCase(Locale.ROOT).startsWith(last)) {
                        out.add(u.name);
                    }
                }
                if ("all".startsWith(last) && !sub.equals("inv") && !sub.equals("dismiss")) {
                    out.add("all");
                }
            }
        }
        return out;
    }
}
