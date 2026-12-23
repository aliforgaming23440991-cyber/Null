package dev.nullplugin;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** All GUIs. Only the player currently holding THE TOTEM OF NULL can use them. */
public final class Menus {

    private Menus() {
    }

    public abstract static class Menu implements InventoryHolder {
        protected final NullPlugin plugin;
        protected final Player player;
        protected final UUID totemId;
        protected Inventory inv;

        protected Menu(NullPlugin plugin, Player player, UUID totemId) {
            this.plugin = plugin;
            this.player = player;
            this.totemId = totemId;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }

        /** Still holding the same totem? */
        public boolean stillValid() {
            return totemId.equals(plugin.totems().heldId(player));
        }

        public abstract void click(InventoryClickEvent e);

        public void open() {
            player.openInventory(inv);
        }

        protected void fill() {
            ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, " ");
            for (int i = 0; i < inv.getSize(); i++) {
                inv.setItem(i, pane);
            }
        }

        protected void later(Runnable r) {
            Bukkit.getScheduler().runTask(plugin, r);
        }

        protected static ItemStack item(Material m, String name, String... lore) {
            ItemStack it = new ItemStack(m);
            ItemMeta meta = it.getItemMeta();
            meta.displayName(Msg.c(name));
            if (lore.length > 0) {
                List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
                for (String l : lore) {
                    lines.add(Msg.c(l));
                }
                meta.lore(lines);
            }
            it.setItemMeta(meta);
            return it;
        }
    }

    // ------------------------------------------------------------------
    // Main menu
    // ------------------------------------------------------------------
    public static final class Main extends Menu {
        private boolean confirm;

        public Main(NullPlugin plugin, Player p, UUID totemId) {
            super(plugin, p, totemId);
            this.inv = Bukkit.createInventory(this, 27, Msg.c("&8&lTHE TOTEM OF NULL"));
            render();
        }

        private void render() {
            TotemState ts = plugin.manager().state(totemId);
            int cap = plugin.getConfig().getInt("nulls.max-per-totem", 50);
            int tokenCost = plugin.getConfig().getInt("nulls.token-cost", 11);
            int diamondCost = plugin.getConfig().getInt("nulls.diamond-cost", 50);
            int need = plugin.getConfig().getInt("squad.kills-required", 11);
            int size = plugin.getConfig().getInt("squad.size", 7);
            int max = plugin.getConfig().getInt("squad.max-times", 1);
            fill();
            inv.setItem(4, item(Material.TOTEM_OF_UNDYING, "&8&lTHE NULL",
                    "&7Army: &f" + ts.units.size() + "&7/&f" + cap,
                    "&7Kill tokens: &f" + ts.tokens));
            inv.setItem(10, item(Material.WITHER_SKELETON_SKULL, "&f&lRecruit a Null",
                    "&7Cost: &e" + tokenCost + " kill tokens",
                    "&7You have: &f" + ts.tokens,
                    "",
                    "&eClick to recruit"));
            inv.setItem(12, item(Material.DIAMOND, "&b&lRecruit with diamonds",
                    "&7Cost: &b" + diamondCost + " diamonds",
                    "",
                    "&eClick to recruit"));
            inv.setItem(14, item(Material.BOOK, "&f&lYour Nulls",
                    "&7Arm, command, send grinding",
                    "&7or dismiss each Null.",
                    "",
                    "&eClick to open"));
            String squadLine = ts.squads >= max
                    ? "&7Squad already summoned."
                    : "&7Kills: &f" + ts.kills + "&7/&f" + need * (ts.squads + 1);
            inv.setItem(16, item(Material.NETHER_STAR, "&6&lElite Squad",
                    "&7Reach &f" + need + " &7kills to summon",
                    "&f" + size + " &7Nulls with Protection II armor",
                    "&7and Sharpness II swords.",
                    squadLine));
            if (confirm) {
                inv.setItem(22, item(Material.TNT, "&c&lCLICK AGAIN to dismiss ALL",
                        "&7Their items are returned to you."));
            } else {
                inv.setItem(22, item(Material.BARRIER, "&c&lDismiss all Nulls",
                        "&7Their items are returned to you."));
            }
        }

        @Override
        public void click(InventoryClickEvent e) {
            NullManager m = plugin.manager();
            TotemState ts = m.state(totemId);
            switch (e.getRawSlot()) {
                case 10 -> {
                    confirm = false;
                    m.buyWithTokens(player, ts);
                    render();
                }
                case 12 -> {
                    confirm = false;
                    m.buyWithDiamonds(player, ts);
                    render();
                }
                case 14 -> later(() -> new Roster(plugin, player, totemId).open());
                case 22 -> {
                    if (!confirm) {
                        confirm = true;
                    } else {
                        confirm = false;
                        m.dismissAll(ts, player);
                    }
                    render();
                }
                default -> {
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Roster of Nulls
    // ------------------------------------------------------------------
    public static final class Roster extends Menu {
        private final List<NullUnit> shown = new ArrayList<>();
        private int page;

        public Roster(NullPlugin plugin, Player p, UUID totemId) {
            super(plugin, p, totemId);
            this.inv = Bukkit.createInventory(this, 54, Msg.c("&8Your Nulls"));
            render();
        }

        private void render() {
            TotemState ts = plugin.manager().state(totemId);
            fill();
            shown.clear();
            int pages = Math.max(1, (ts.units.size() + 44) / 45);
            if (page >= pages) {
                page = pages - 1;
            }
            int from = page * 45;
            for (int i = from; i < Math.min(ts.units.size(), from + 45); i++) {
                shown.add(ts.units.get(i));
            }
            for (int i = 0; i < shown.size(); i++) {
                NullUnit u = shown.get(i);
                boolean active = u.npc != null && u.npc.isSpawned();
                inv.setItem(i, item(u.elite ? Material.WITHER_SKELETON_SKULL : Material.SKELETON_SKULL,
                        (u.elite ? "&6" : "&f") + u.name,
                        "&7Tier: " + (u.elite ? "&6Elite" : "&7Standard"),
                        "&7Mode: &f" + u.mode.name(),
                        "&7Status: " + (active ? "&aActive" : "&8Resting"),
                        "",
                        "&eClick to manage"));
            }
            if (page > 0) {
                inv.setItem(45, item(Material.ARROW, "&7Previous page"));
            }
            if (page < pages - 1) {
                inv.setItem(53, item(Material.ARROW, "&7Next page"));
            }
            inv.setItem(49, item(Material.BARRIER, "&7Back", "&8Page " + (page + 1) + "/" + pages));
        }

        @Override
        public void click(InventoryClickEvent e) {
            int slot = e.getRawSlot();
            if (slot == 49) {
                later(() -> new Main(plugin, player, totemId).open());
            } else if (slot == 45 && page > 0) {
                page--;
                render();
            } else if (slot == 53) {
                page++;
                render();
            } else if (slot >= 0 && slot < shown.size()) {
                NullUnit u = shown.get(slot);
                later(() -> new Manage(plugin, player, totemId, u).open());
            }
        }
    }

    // ------------------------------------------------------------------
    // One Null
    // ------------------------------------------------------------------
    public static final class Manage extends Menu {
        private final NullUnit unit;
        private boolean confirm;

        public Manage(NullPlugin plugin, Player p, UUID totemId, NullUnit unit) {
            super(plugin, p, totemId);
            this.unit = unit;
            this.inv = Bukkit.createInventory(this, 27, Msg.c("&8" + unit.name));
            render();
        }

        private void render() {
            fill();
            inv.setItem(4, item(unit.elite ? Material.WITHER_SKELETON_SKULL : Material.SKELETON_SKULL,
                    (unit.elite ? "&6" : "&f") + unit.name,
                    "&7Mode: &f" + unit.mode.name()));
            inv.setItem(10, item(Material.CHEST, "&f&lInventory",
                    "&7Give it armor, weapons, a pickaxe,", "&7golden apples, wind charges...", "&8(armor, swords, pickaxes OK)"));
            inv.setItem(11, item(Material.LEAD, "&f&lFollow me"));
            inv.setItem(12, item(Material.OAK_SIGN, "&f&lStay here"));
            inv.setItem(13, item(Material.GRASS_BLOCK, "&a&lGrind", "&7Roams the surface and kills mobs."));
            inv.setItem(14, item(Material.ENDER_PEARL, "&f&lTeleport to me"));
            if (confirm) {
                inv.setItem(16, item(Material.TNT, "&c&lCLICK AGAIN to dismiss", "&7Items are returned to you."));
            } else {
                inv.setItem(16, item(Material.BARRIER, "&c&lDismiss", "&7Items are returned to you."));
            }
            inv.setItem(22, item(Material.ARROW, "&7Back"));
        }

        @Override
        public void click(InventoryClickEvent e) {
            NullManager m = plugin.manager();
            TotemState ts = m.state(totemId);
            if (!ts.units.contains(unit)) {
                player.closeInventory();
                return;
            }
            switch (e.getRawSlot()) {
                case 10 -> later(() -> player.openInventory(unit.inventory));
                case 11 -> {
                    unit.mode = NullUnit.Mode.FOLLOW;
                    render();
                }
                case 12 -> {
                    unit.mode = NullUnit.Mode.STAY;
                    unit.stayPoint = unit.npc != null && unit.npc.isSpawned()
                            ? unit.npc.getEntity().getLocation() : player.getLocation();
                    render();
                }
                case 13 -> {
                    unit.mode = NullUnit.Mode.GRIND;
                    unit.anchor = player.getLocation().clone();
                    render();
                }
                case 14 -> {
                    if (unit.npc != null && unit.npc.isSpawned()) {
                        unit.npc.teleport(player.getLocation(),
                                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
                    }
                }
                case 16 -> {
                    if (!confirm) {
                        confirm = true;
                        render();
                    } else {
                        m.dismiss(ts, unit, player);
                        later(() -> new Roster(plugin, player, totemId).open());
                    }
                }
                case 22 -> later(() -> new Roster(plugin, player, totemId).open());
                default -> {
                }
            }
        }
    }
}
