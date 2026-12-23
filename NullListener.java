package dev.nullplugin;

import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.Sound;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class NullListener implements Listener {

    private final NullPlugin plugin;
    /** Null totems pulled out of a doomed player's inventory so Curse of Vanishing can't destroy them. */
    private final Map<UUID, List<ItemStack>> stashed = new HashMap<>();

    public NullListener(NullPlugin plugin) {
        this.plugin = plugin;
    }

    private NullManager mgr() {
        return plugin.manager();
    }

    private TotemUtil totems() {
        return plugin.totems();
    }

    // ------------------------------------------------------------------
    // Curse of Vanishing totem -> THE TOTEM OF NULL
    // ------------------------------------------------------------------

    private void scanSoon(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                totems().scan(p);
            }
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        scanSoon(e.getPlayer());
    }

    @EventHandler
    public void onItemHeld(PlayerItemHeldEvent e) {
        scanSoon(e.getPlayer());
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        scanSoon(e.getPlayer());
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && mgr().unitOf(p) == null) {
            scanSoon(p);
        }
    }

    @EventHandler
    public void onClickScan(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) {
            scanSoon(p);
        }
    }

    // ------------------------------------------------------------------
    // Opening the menu: shift + right-click with the totem
    // ------------------------------------------------------------------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player p = e.getPlayer();
        if (!p.isSneaking() || !totems().isNullTotem(e.getItem())) {
            return;
        }
        UUID id = totems().idOf(e.getItem());
        if (id == null) {
            return;
        }
        e.setCancelled(true);
        new Menus.Main(plugin, p, id).open();
    }

    // ------------------------------------------------------------------
    // GUI clicks
    // ------------------------------------------------------------------

    private boolean allowed(ItemStack it) {
        if (it == null || it.getType().isAir()) {
            return true;
        }
        Material m = it.getType();
        String n = m.name();
        if (totems().isNullTotem(it)) {
            return false;
        }
        for (String s : plugin.getConfig().getStringList("nulls.denied-materials")) {
            if (n.equals(s.toUpperCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        Inventory top = e.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();

        if (holder instanceof Menus.Menu menu) {
            e.setCancelled(true);
            if (!menu.stillValid()) {
                p.closeInventory();
                Msg.send(p, "&cYou no longer hold THE TOTEM OF NULL.");
                return;
            }
            if (e.getClickedInventory() == top) {
                menu.click(e);
            }
            return;
        }

        if (holder instanceof NullUnit.NullInvHolder nh) {
            if (nh.unit.totemId == null || !nh.unit.totemId.equals(totems().heldId(p))) {
                e.setCancelled(true);
                p.closeInventory();
                Msg.send(p, "&cOnly the holder of THE TOTEM OF NULL can open this.");
                return;
            }
            boolean bad = false;
            if (e.getClickedInventory() == top) {
                if (!allowed(e.getCursor())) {
                    bad = true;
                }
                if (e.getClick() == ClickType.NUMBER_KEY) {
                    ItemStack hb = p.getInventory().getItem(e.getHotbarButton());
                    if (!allowed(hb)) {
                        bad = true;
                    }
                }
                if (e.getClick() == ClickType.SWAP_OFFHAND && !allowed(p.getInventory().getItemInOffHand())) {
                    bad = true;
                }
            } else if (e.isShiftClick() && !allowed(e.getCurrentItem())) {
                bad = true;
            }
            if (bad) {
                e.setCancelled(true);
                Msg.send(p, "&cThat item can't be given to a Null.");
                return;
            }
            NullUnit unit = nh.unit;
            mgr().markDirty();
            Bukkit.getScheduler().runTask(plugin, () -> mgr().applyEquipment(unit));
        }
    }

    @EventHandler
    public void onGuiDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (holder instanceof Menus.Menu) {
            e.setCancelled(true);
            return;
        }
        if (holder instanceof NullUnit.NullInvHolder nh) {
            boolean touchesTop = false;
            for (int slot : e.getRawSlots()) {
                if (slot < top.getSize()) {
                    touchesTop = true;
                    break;
                }
            }
            if (touchesTop && !allowed(e.getOldCursor())) {
                e.setCancelled(true);
                return;
            }
            NullUnit unit = nh.unit;
            mgr().markDirty();
            Bukkit.getScheduler().runTask(plugin, () -> mgr().applyEquipment(unit));
        }
    }

    @EventHandler
    public void onGuiClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof NullUnit.NullInvHolder nh) {
            mgr().applyEquipment(nh.unit);
            mgr().markDirty();
        }
    }

    // ------------------------------------------------------------------
    // Damage rules
    // ------------------------------------------------------------------

    /** Hits on the visible Mannequin skin are forwarded to the hidden brain that holds the health. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVisualHit(EntityDamageEvent e) {
        NullManager m = mgr();
        if (!m.isVisualBody(e.getEntity())) {
            return;
        }
        e.setCancelled(true);
        NullUnit u = m.unitOf(e.getEntity());
        LivingEntity brain = u == null ? null : u.npc.getEntity();
        if (brain == null) {
            return;
        }
        if (e instanceof EntityDamageByEntityEvent ee) {
            Entity damager = ee.getDamager();
            if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) {
                damager = shooter;
            }
            brain.damage(ee.getDamage(), damager);
        } else {
            brain.damage(e.getDamage());
        }
        e.getEntity().playEffect(EntityEffect.HURT);
        e.getEntity().getWorld().playSound(e.getEntity().getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 1f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNullTarget(EntityTargetEvent e) {
        NullManager m = mgr();
        if (m.unitOf(e.getEntity()) != null
                || (e.getTarget() != null && e.getTarget().getType() != org.bukkit.entity.EntityType.PLAYER
                && m.unitOf(e.getTarget()) != null)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNullTransform(EntityTransformEvent e) {
        if (mgr().unitOf(e.getEntity()) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        NullUnit u = mgr().unitOf(e.getEntity());
        if (u == null) {
            return;
        }
        EntityDamageEvent.DamageCause c = e.getCause();
        if (c == EntityDamageEvent.DamageCause.FALL
                && plugin.getConfig().getBoolean("nulls.fall-damage-immunity", true)) {
            e.setCancelled(true);
            return;
        }
        if (plugin.getConfig().getBoolean("nulls.lava-fire-safety-net", true)
                && (c == EntityDamageEvent.DamageCause.LAVA || c == EntityDamageEvent.DamageCause.FIRE
                || c == EntityDamageEvent.DamageCause.FIRE_TICK || c == EntityDamageEvent.DamageCause.HOT_FLOOR)) {
            e.setCancelled(true);
            e.getEntity().setFireTicks(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity damager = e.getDamager();
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) {
            damager = shooter;
        }
        NullManager m = mgr();
        NullUnit du = m.unitOf(damager);
        NullUnit vu = m.unitOf(e.getEntity());

        if (du != null) {
            if (vu != null) {
                e.setCancelled(true);
                return;
            }
            TotemState ts = m.existing(du.totemId);
            if (ts != null && e.getEntity() instanceof Player victim && m.isFriendly(ts, victim)) {
                e.setCancelled(true);
            }
            return;
        }

        if (vu != null) {
            TotemState ts = m.existing(vu.totemId);
            if (ts == null) {
                return;
            }
            if (damager instanceof Player dp && m.isFriendly(ts, dp)) {
                e.setCancelled(true);
                return;
            }
            if (damager instanceof LivingEntity dl) {
                m.addThreat(ts, dl);
            }
            return;
        }

        if (e.getEntity() instanceof Player victim && damager instanceof LivingEntity dl) {
            UUID tid = totems().heldId(victim);
            if (tid == null) {
                return;
            }
            TotemState ts = m.existing(tid);
            if (ts == null || ts.units.isEmpty()) {
                return;
            }
            if (damager instanceof Player dp && m.isFriendly(ts, dp)) {
                return;
            }
            m.addThreat(ts, dl);
        }
    }

    // ------------------------------------------------------------------
    // Totem pop -> the Null disappear
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        if (mgr().unitOf(p) != null) {
            return;
        }
        UUID id;
        EquipmentSlot hand = e.getHand();
        if (hand == EquipmentSlot.OFF_HAND) {
            id = totems().idOf(p.getInventory().getItemInOffHand());
        } else if (hand == EquipmentSlot.HAND) {
            id = totems().idOf(p.getInventory().getItemInMainHand());
        } else {
            id = totems().heldId(p);
        }
        if (id != null) {
            mgr().pop(id, p);
        }
    }

    // ------------------------------------------------------------------
    // Death: keep the totem droppable, count kills, handle Null deaths
    // ------------------------------------------------------------------

    /** If a lethal hit is incoming, pull Null totems out so Curse of Vanishing can't delete them. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || mgr().unitOf(p) != null) {
            return;
        }
        if (e.getFinalDamage() < p.getHealth()) {
            return;
        }
        PlayerInventory inv = p.getInventory();
        if (inv.getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
                || inv.getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
            return; // a totem will pop instead
        }
        List<ItemStack> stash = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && totems().isNullTotem(it)) {
                stash.add(it.clone());
                inv.setItem(i, null);
            }
        }
        if (stash.isEmpty()) {
            return;
        }
        UUID id = p.getUniqueId();
        stashed.put(id, stash);
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<ItemStack> left = stashed.remove(id);
            if (left == null) {
                return;
            }
            for (ItemStack it : left) {
                if (p.isDead() || !p.isOnline()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), it);
                } else {
                    p.getInventory().addItem(it);
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(EntityDeathEvent e) {
        NullManager m = mgr();
        NullUnit nu = m.unitOf(e.getEntity());
        if (nu != null) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            if (e instanceof PlayerDeathEvent pde) {
                pde.deathMessage(null);
            }
            m.onNullDeath(nu, e.getEntity().getLocation());
            return;
        }

        if (e instanceof PlayerDeathEvent pde) {
            Player victim = pde.getEntity();
            List<ItemStack> stash = stashed.remove(victim.getUniqueId());
            if (stash != null) {
                if (pde.getKeepInventory()) {
                    for (ItemStack it : stash) {
                        victim.getInventory().addItem(it);
                    }
                } else {
                    pde.getDrops().addAll(stash);
                }
            }
            creditKill(victim, victim.getKiller(), nullKillerTotem(victim));
        } else if (plugin.getConfig().getBoolean("kills.count-mob-kills", false)) {
            creditKill(null, e.getEntity().getKiller(), nullKillerTotem(e.getEntity()));
        }
    }

    /** The totem of the Null that landed the last hit, or null if a Null did not kill this entity. */
    private UUID nullKillerTotem(LivingEntity victim) {
        if (victim.getLastDamageCause() instanceof EntityDamageByEntityEvent ee) {
            Entity d = ee.getDamager();
            if (d instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) {
                d = shooter;
            }
            NullUnit ku = mgr().unitOf(d);
            if (ku != null) {
                return ku.totemId;
            }
        }
        return null;
    }

    private void creditKill(Player victim, Player killer, UUID nullTotem) {
        if (nullTotem == null && (killer == null || killer.equals(victim))) {
            return;
        }
        NullManager m = mgr();
        UUID totem = nullTotem != null ? nullTotem : totems().heldId(killer);
        if (totem == null) {
            return;
        }
        if (victim != null) {
            if (!m.registerKill(totem, victim.getUniqueId())) {
                return;
            }
            if (victim.getGameMode() == GameMode.SPECTATOR) {
                return;
            }
        }
        m.addKill(totem);
    }
}
