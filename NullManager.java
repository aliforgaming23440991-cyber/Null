package dev.nullplugin;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public final class NullManager {

    private static final Set<EntityType> IGNORED = EnumSet.of(
            EntityType.ENDERMAN, EntityType.WARDEN, EntityType.WITHER, EntityType.ENDER_DRAGON,
            EntityType.PIGLIN, EntityType.ZOMBIFIED_PIGLIN);

    private static final Set<Material> HAZARDS = EnumSet.of(
            Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.MAGMA_BLOCK, Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.POWDER_SNOW);

    private final NullPlugin plugin;
    private final TotemUtil util;
    private final Random rng = new Random();
    private final Map<UUID, TotemState> states = new HashMap<>();
    private final Map<String, Long> killCooldowns = new HashMap<>();
    private boolean dirty;

    public NullManager(NullPlugin plugin, TotemUtil util) {
        this.plugin = plugin;
        this.util = util;
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    public void markDirty() {
        dirty = true;
    }

    // =====================================================================
    // lookup helpers
    // =====================================================================

    public TotemState state(UUID id) {
        return states.computeIfAbsent(id, TotemState::new);
    }

    public TotemState existing(UUID id) {
        return states.get(id);
    }

    /** The Null this entity is, or null if it is not one of ours. */
    public NullUnit unitOf(Entity e) {
        if (e == null || (e.getType() != EntityType.ZOMBIE && e.getType() != EntityType.MANNEQUIN
                && e.getType() != EntityType.PLAYER)) {
            return null;
        }
        UUID id = e.getUniqueId();
        for (TotemState ts : states.values()) {
            for (NullUnit u : ts.units) {
                if (u.npc != null && u.npc.owns(id)) {
                    return u;
                }
            }
        }
        return null;
    }

    /** True if this entity is the visible Mannequin skin of a Null (not the hidden brain). */
    public boolean isVisualBody(Entity e) {
        NullUnit u = unitOf(e);
        return u != null && u.npc.isVisual(e.getUniqueId());
    }

    public boolean isFriendly(TotemState ts, Entity e) {
        if (unitOf(e) != null) {
            return true;
        }
        if (e instanceof Player p) {
            if (unitOf(p) != null) {
                return true;
            }
            if (ts.team.contains(p.getUniqueId())) {
                return true;
            }
            if (ts.lastHolder != null && ts.lastHolder.equals(p.getUniqueId())) {
                return true;
            }
            return ts.id.equals(util.heldId(p));
        }
        return false;
    }

    public Player holderOf(UUID totemId) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (totemId.equals(util.heldId(p))) {
                return p;
            }
        }
        return null;
    }

    public List<NullUnit> resolve(TotemState ts, String nameArg) {
        List<NullUnit> out = new ArrayList<>();
        if (nameArg == null || nameArg.equalsIgnoreCase("all")) {
            out.addAll(ts.units);
            return out;
        }
        for (NullUnit u : ts.units) {
            if (u.name.equalsIgnoreCase(nameArg)) {
                out.add(u);
            }
        }
        return out;
    }

    public void addThreat(TotemState ts, LivingEntity attacker) {
        if (attacker instanceof Player p
                && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) {
            return;
        }
        ts.threats.put(attacker.getUniqueId(), System.currentTimeMillis() + 15_000L);
    }

    // =====================================================================
    // persistence
    // =====================================================================

    public void load() {
        File f = new File(plugin.getDataFolder(), "data.yml");
        if (!f.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection root = y.getConfigurationSection("totems");
        if (root == null) {
            return;
        }
        for (String key : root.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) {
                continue;
            }
            TotemState ts = new TotemState(id);
            ts.tokens = s.getInt("tokens");
            ts.kills = s.getInt("kills");
            ts.squads = s.getInt("squads");
            for (String t : s.getStringList("team")) {
                try {
                    ts.team.add(UUID.fromString(t));
                } catch (IllegalArgumentException ignored) {
                    // skip bad entry
                }
            }
            for (String t : s.getStringList("attack")) {
                try {
                    ts.attack.add(UUID.fromString(t));
                } catch (IllegalArgumentException ignored) {
                    // skip bad entry
                }
            }
            ConfigurationSection ns = s.getConfigurationSection("nulls");
            if (ns != null) {
                for (String nk : ns.getKeys(false)) {
                    ConfigurationSection n = ns.getConfigurationSection(nk);
                    if (n == null) {
                        continue;
                    }
                    UUID nid;
                    try {
                        nid = UUID.fromString(nk);
                    } catch (IllegalArgumentException ex) {
                        continue;
                    }
                    NullUnit u = new NullUnit(nid, id, n.getString("name", "NULL"), n.getBoolean("elite"));
                    ConfigurationSection inv = n.getConfigurationSection("inv");
                    if (inv != null) {
                        for (String slot : inv.getKeys(false)) {
                            ItemStack it = inv.getItemStack(slot);
                            try {
                                int idx = Integer.parseInt(slot);
                                if (it != null && idx >= 0 && idx < u.inventory.getSize()) {
                                    u.inventory.setItem(idx, it);
                                }
                            } catch (NumberFormatException ignored) {
                                // skip bad slot
                            }
                        }
                    }
                    u.npc = createNpc(u);
                    ts.units.add(u);
                }
            }
            states.put(id, ts);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (TotemState ts : states.values()) {
            if (ts.units.isEmpty() && ts.tokens == 0 && ts.kills == 0 && ts.team.isEmpty() && ts.attack.isEmpty()) {
                continue;
            }
            String b = "totems." + ts.id + ".";
            y.set(b + "tokens", ts.tokens);
            y.set(b + "kills", ts.kills);
            y.set(b + "squads", ts.squads);
            List<String> team = new ArrayList<>();
            for (UUID u : ts.team) {
                team.add(u.toString());
            }
            y.set(b + "team", team);
            List<String> attack = new ArrayList<>();
            for (UUID u : ts.attack) {
                attack.add(u.toString());
            }
            y.set(b + "attack", attack);
            for (NullUnit u : ts.units) {
                String nb = b + "nulls." + u.id + ".";
                y.set(nb + "name", u.name);
                y.set(nb + "elite", u.elite);
                for (int i = 0; i < u.inventory.getSize(); i++) {
                    ItemStack it = u.inventory.getItem(i);
                    if (it != null && !it.getType().isAir()) {
                        y.set(nb + "inv." + i, it);
                    }
                }
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(new File(plugin.getDataFolder(), "data.yml"));
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save data.yml: " + ex.getMessage());
        }
    }

    public void start() {
        cleanupStrays();
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (TotemState ts : states.values()) {
                for (NullUnit u : ts.units) {
                    if (u.npc != null) {
                        u.npc.tick();
                    }
                }
            }
        }, 1L, 1L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 20L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickSmash, 20L, 2L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (dirty) {
                save();
            }
        }, 1200L, 1200L);
    }

    /** Removes leftover Null bodies (after a crash). Bodies are non-persistent, so this is just a safety net. */
    private void cleanupStrays() {
        org.bukkit.NamespacedKey key = NullBody.key(plugin);
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getPersistentDataContainer().has(key, org.bukkit.persistence.PersistentDataType.STRING)) {
                    e.remove();
                }
            }
        }
    }

    public void shutdown() {
        try {
            if (org.bukkit.Bukkit.getPluginManager().getPlugin("Citizens") != null) {
                CitizensFactory.shutdown();
            }
        } catch (Throwable ignored) {
            // Citizens not loaded
        }
        save();
        for (TotemState ts : states.values()) {
            for (NullUnit u : ts.units) {
                try {
                    if (u.npc != null && u.npc.isSpawned()) {
                        u.npc.despawn();
                    }
                } catch (Exception ignored) {
                    // shutting down anyway
                }
            }
        }
    }

    // =====================================================================
    // creating / spawning / removing Nulls
    // =====================================================================

    private NullBody createNpc(NullUnit u) {
        return NullBody.create(plugin, u);
    }

    public NullUnit createUnit(TotemState ts, boolean elite) {
        Set<String> taken = new HashSet<>();
        for (TotemState t : states.values()) {
            for (NullUnit x : t.units) {
                taken.add(x.name.toLowerCase(Locale.ROOT));
            }
        }
        String name = Names.scramble(rng, taken);
        NullUnit u = new NullUnit(UUID.randomUUID(), ts.id, name, elite);
        u.npc = createNpc(u);
        ts.units.add(u);
        dirty = true;
        return u;
    }

    public boolean spawn(NullUnit u, Location loc) {
        if (u.npc == null) {
            u.npc = createNpc(u);
        }
        if (u.npc.isSpawned()) {
            return true;
        }
        if (!u.npc.spawn(loc)) {
            if (!(u.npc instanceof MannequinBody)) {
                plugin.getLogger().warning("Citizens could not spawn a Null; switching it to the Mannequin body.");
                u.npc = new MannequinBody(plugin, u);
                if (!u.npc.spawn(loc)) {
                    return false;
                }
            } else {
                return false;
            }
        }
        applyEquipment(u);
        return true;
    }

    public void despawn(NullUnit u) {
        try {
            if (u.npc != null && u.npc.isSpawned()) {
                u.npc.despawn();
            }
        } catch (Exception ignored) {
            // already gone
        }
        u.targetId = null;
        u.navTargetId = null;
        u.workBlock = null;
    }

    private void destroy(NullUnit u) {
        for (HumanEntity v : new ArrayList<>(u.inventory.getViewers())) {
            v.closeInventory();
        }
        try {
            if (u.npc != null) {
                u.npc.destroy();
            }
        } catch (Exception ignored) {
            // already gone
        }
        u.npc = null;
    }

    private void dropContents(NullUnit u, Location at) {
        for (ItemStack it : u.inventory.getContents()) {
            if (it != null && !it.getType().isAir() && at.getWorld() != null) {
                at.getWorld().dropItemNaturally(at, it);
            }
        }
        u.inventory.clear();
    }

    public void onNullDeath(NullUnit u, Location where) {
        TotemState ts = states.get(u.totemId);
        dropContents(u, where);
        if (ts != null) {
            ts.units.remove(u);
            Player holder = holderOf(ts.id);
            if (holder != null) {
                Msg.send(holder, "&8" + u.name + " &7has fallen.");
            }
        }
        dirty = true;
        Bukkit.getScheduler().runTask(plugin, () -> destroy(u));
    }

    /** The totem popped: every Null bound to it disappears for good. */
    public void pop(UUID totemId, Player holder) {
        TotemState ts = states.remove(totemId);
        if (ts == null) {
            return;
        }
        int count = ts.units.size();
        for (NullUnit u : new ArrayList<>(ts.units)) {
            Location at = (u.npc != null && u.npc.isSpawned() && u.npc.getEntity() != null)
                    ? u.npc.getEntity().getLocation() : holder.getLocation();
            dropContents(u, at);
            destroy(u);
        }
        ts.units.clear();
        dirty = true;
        if (count > 0) {
            Msg.send(holder, "&8The totem pops... THE NULL fade into nothing.");
        }
    }

    public void dismiss(TotemState ts, NullUnit u, Player to) {
        for (ItemStack it : u.inventory.getContents()) {
            if (it == null || it.getType().isAir()) {
                continue;
            }
            Map<Integer, ItemStack> left = to.getInventory().addItem(it);
            for (ItemStack l : left.values()) {
                to.getWorld().dropItemNaturally(to.getLocation(), l);
            }
        }
        u.inventory.clear();
        ts.units.remove(u);
        destroy(u);
        dirty = true;
    }

    public void dismissAll(TotemState ts, Player to) {
        for (NullUnit u : new ArrayList<>(ts.units)) {
            dismiss(ts, u, to);
        }
        ts.job = null;
        Msg.send(to, "All Nulls dismissed. Their items were returned to you.");
    }

    // =====================================================================
    // recruiting / kill system
    // =====================================================================

    private int cap() {
        return cfg().getInt("nulls.max-per-totem", 50);
    }

    public void buyWithTokens(Player p, TotemState ts) {
        int cost = cfg().getInt("nulls.token-cost", 11);
        if (ts.units.size() >= cap()) {
            Msg.send(p, "&cYour army is at its limit (" + cap() + ").");
            return;
        }
        if (ts.tokens < cost) {
            Msg.send(p, "&cYou need &f" + cost + " &ckill tokens (you have " + ts.tokens + ").");
            return;
        }
        ts.tokens -= cost;
        NullUnit u = createUnit(ts, false);
        spawn(u, near(p));
        Msg.send(p, "A Null answers: &f" + u.name);
    }

    public void buyWithDiamonds(Player p, TotemState ts) {
        int cost = cfg().getInt("nulls.diamond-cost", 50);
        if (ts.units.size() >= cap()) {
            Msg.send(p, "&cYour army is at its limit (" + cap() + ").");
            return;
        }
        int have = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && it.getType() == Material.DIAMOND) {
                have += it.getAmount();
            }
        }
        if (have < cost) {
            Msg.send(p, "&cYou need &b" + cost + " diamonds&c (you have " + have + ").");
            return;
        }
        p.getInventory().removeItem(new ItemStack(Material.DIAMOND, cost));
        NullUnit u = createUnit(ts, false);
        spawn(u, near(p));
        Msg.send(p, "A Null answers: &f" + u.name);
    }

    /** Admin: give free Nulls to the totem that `target` is holding. Returns how many were created. */
    public int giveFree(Player target, TotemState ts, int amount, boolean elite) {
        int room = Math.max(0, cap() - ts.units.size());
        int n = Math.min(amount, room);
        for (int i = 0; i < n; i++) {
            NullUnit u = createUnit(ts, elite);
            spawn(u, near(target));
        }
        return n;
    }

    /** Anti-farm: false if this victim already counted for this totem recently. */
    public boolean registerKill(UUID totemId, UUID victim) {
        long now = System.currentTimeMillis();
        long cd = cfg().getLong("kills.same-victim-cooldown-seconds", 600) * 1000L;
        String key = totemId + ":" + victim;
        Long last = killCooldowns.get(key);
        if (last != null && now - last < cd) {
            return false;
        }
        killCooldowns.put(key, now);
        if (killCooldowns.size() > 5000) {
            killCooldowns.values().removeIf(t -> now - t > cd);
        }
        return true;
    }

    public void addKill(UUID totemId) {
        TotemState ts = state(totemId);
        ts.kills++;
        ts.tokens++;
        dirty = true;
        Player holder = holderOf(totemId);
        if (holder != null) {
            holder.sendActionBar(Msg.c("&8+1 Null token &7(" + ts.tokens + ")"));
        }
        int need = cfg().getInt("squad.kills-required", 11);
        int max = cfg().getInt("squad.max-times", 1);
        if (need > 0 && ts.squads < max && ts.kills >= need * (ts.squads + 1)) {
            ts.squads++;
            spawnSquad(ts, holder);
        }
    }

    private void spawnSquad(TotemState ts, Player holder) {
        int size = cfg().getInt("squad.size", 7);
        int room = Math.max(0, cap() - ts.units.size());
        int n = Math.min(size, room);
        for (int i = 0; i < n; i++) {
            NullUnit u = createUnit(ts, true);
            if (holder != null) {
                spawn(u, near(holder));
            }
        }
        if (holder != null) {
            if (n == 0) {
                Msg.send(holder, "&cElite squad earned, but your army is full.");
            } else {
                holder.sendMessage(Msg.c("&8&l[NULL] &7An &6ELITE SQUAD&7 of &f" + n
                        + " &7enchanted Nulls rises."));
            }
        }
    }

    // =====================================================================
    // equipment
    // =====================================================================

    private ItemStack armorPiece(Material m, boolean elite) {
        ItemStack it = new ItemStack(m);
        if (elite) {
            ItemMeta meta = it.getItemMeta();
            meta.addEnchant(Enchantment.PROTECTION, 2, true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack sword(boolean elite) {
        ItemStack it = new ItemStack(Material.IRON_SWORD);
        if (elite) {
            ItemMeta meta = it.getItemMeta();
            meta.addEnchant(Enchantment.SHARPNESS, 2, true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack firstOf(Inventory inv, Material m) {
        for (ItemStack it : inv.getContents()) {
            if (it != null && it.getType() == m) {
                return it;
            }
        }
        return null;
    }

    private static int tierOf(Material m) {
        String n = m.name();
        if (n.startsWith("NETHERITE")) {
            return 6;
        }
        if (n.startsWith("DIAMOND")) {
            return 5;
        }
        if (n.startsWith("IRON")) {
            return 4;
        }
        if (n.startsWith("CHAINMAIL") || n.startsWith("TURTLE")) {
            return 3;
        }
        if (n.startsWith("GOLDEN")) {
            return 2;
        }
        if (n.startsWith("LEATHER")) {
            return 1;
        }
        return 0;
    }

    /** Best armor piece of that kind from the Null's inventory, or the default iron piece. */
    private ItemStack bestArmor(NullUnit u, String suffix, Material def) {
        ItemStack best = null;
        double bestScore = -1;
        for (ItemStack it : u.inventory.getContents()) {
            if (it == null || !it.getType().name().endsWith(suffix)) {
                continue;
            }
            double score = tierOf(it.getType()) * 10 + it.getEnchantmentLevel(Enchantment.PROTECTION);
            if (score > bestScore) {
                bestScore = score;
                best = it;
            }
        }
        if (best == null) {
            return armorPiece(def, u.elite);
        }
        ItemStack c = best.clone();
        c.setAmount(1);
        return c;
    }

    /** Best melee weapon the Null was given (sword or axe), or null. */
    private ItemStack bestWeapon(NullUnit u) {
        ItemStack best = null;
        double bestDmg = 0;
        for (ItemStack it : u.inventory.getContents()) {
            if (it == null) {
                continue;
            }
            String n = it.getType().name();
            if (!n.endsWith("_SWORD") && !n.endsWith("_AXE")) {
                continue;
            }
            double d = damageOf(it) - (n.endsWith("_AXE") ? 1.5 : 0); // axes swing slower
            if (d > bestDmg) {
                bestDmg = d;
                best = it;
            }
        }
        return best;
    }

    public void applyEquipment(NullUnit u) {
        if (u.npc == null || !u.npc.isSpawned()) {
            return;
        }
        ItemStack main;
        if (u.activeTool != null) {
            main = u.activeTool.clone();
            main.setAmount(1);
        } else {
            ItemStack mace = firstOf(u.inventory, Material.MACE);
            boolean hasWind = firstOf(u.inventory, Material.WIND_CHARGE) != null;
            ItemStack weapon = bestWeapon(u);
            if (mace != null && (hasWind || cfg().getBoolean("pvp.mace-without-wind-charge", true))) {
                main = mace.clone();
                main.setAmount(1);
            } else if (weapon != null) {
                main = weapon.clone();
                main.setAmount(1);
            } else {
                main = sword(u.elite);
            }
        }
        u.mainHand = main;

        ItemStack apple = firstOf(u.inventory, Material.ENCHANTED_GOLDEN_APPLE);
        if (apple == null) {
            apple = firstOf(u.inventory, Material.GOLDEN_APPLE);
        }
        ItemStack off = new ItemStack(Material.AIR);
        if (apple != null) {
            off = apple.clone();
            off.setAmount(1);
        } else {
            ItemStack shield = firstOf(u.inventory, Material.SHIELD);
            if (shield != null) {
                off = shield.clone();
                off.setAmount(1);
            }
        }
        u.npc.setGear(bestArmor(u, "_HELMET", Material.IRON_HELMET),
                bestArmor(u, "_CHESTPLATE", Material.IRON_CHESTPLATE),
                bestArmor(u, "_LEGGINGS", Material.IRON_LEGGINGS),
                bestArmor(u, "_BOOTS", Material.IRON_BOOTS), main, off);
    }

    // =====================================================================
    // main AI loop
    // =====================================================================

    private void tickAll() {
        long now = System.currentTimeMillis();
        boolean inventoryCounts = cfg().getBoolean("grind.keep-going-while-totem-in-inventory", false);
        Map<UUID, Player> holders = new HashMap<>();
        Map<UUID, Player> carriers = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID h = util.heldId(p);
            if (h != null) {
                holders.putIfAbsent(h, p);
            }
            if (inventoryCounts) {
                UUID c = util.carriedId(p);
                if (c != null) {
                    carriers.putIfAbsent(c, p);
                }
            }
        }
        for (TotemState ts : new ArrayList<>(states.values())) {
            if (ts.units.isEmpty()) {
                continue;
            }
            Player holder = holders.get(ts.id);
            if (holder != null) {
                ts.lastHolder = holder.getUniqueId();
            }
            Player active = holder != null ? holder : carriers.get(ts.id);
            if (active != null) {
                ts.holderlessSince = -1;
            } else if (ts.holderlessSince < 0) {
                ts.holderlessSince = now;
            }
            ts.threats.values().removeIf(t -> t < now);
            for (NullUnit u : new ArrayList<>(ts.units)) {
                try {
                    tickUnit(ts, u, holder, active, now);
                } catch (Exception ex) {
                    plugin.getLogger().warning("Null AI error: " + ex);
                }
            }
            finishJobIfDone(ts);
        }
    }

    private void tickUnit(TotemState ts, NullUnit u, Player holder, Player active, long now) {
        boolean spawned = u.npc != null && u.npc.isSpawned();
        if (active == null) {
            if (spawned) {
                halt(u);
                long orphanMs = cfg().getLong("nulls.orphan-despawn-seconds", 30) * 1000L;
                if (ts.holderlessSince > 0 && now - ts.holderlessSince > orphanMs) {
                    despawn(u);
                }
            }
            return;
        }
        if (!spawned) {
            if (holder == null || !spawn(u, near(holder))) {
                return;
            }
        }
        Entity ent = u.npc.getEntity();
        if (!(ent instanceof LivingEntity me)) {
            return;
        }
        // The totem must be in a hand for everything except grinding.
        if (holder == null && u.mode != NullUnit.Mode.GRIND) {
            halt(u);
            return;
        }
        if (escapeHazard(u, me, now)) {
            return;
        }
        tryEat(u, me, now);

        LivingEntity target = findTarget(ts, u, me, holder);
        if (target != null) {
            if (u.activeTool != null) {
                u.activeTool = null;
                u.mineEnd = 0;
                applyEquipment(u);
            }
            fight(u, me, target, now);
            return;
        }
        if (u.navTargetId != null) {
            u.navTargetId = null;
            u.npc.getNavigator().cancelNavigation();
        }
        switch (u.mode) {
            case FOLLOW -> follow(u, me, holder);
            case STAY -> stay(u, me);
            case GRIND -> grind(u, me, now);
            case WORK -> work(ts, u, me, holder, now);
        }
    }

    private void halt(NullUnit u) {
        if (u.npc != null && u.npc.isSpawned()) {
            u.npc.getNavigator().cancelNavigation();
        }
        u.navTargetId = null;
    }

    private Location near(Player p) {
        Location base = p.getLocation();
        for (int i = 0; i < 6; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            Location l = base.clone().add(Math.cos(a) * 2.5, 0, Math.sin(a) * 2.5);
            Block b = l.getBlock();
            if (b.isPassable() && b.getRelative(BlockFace.UP).isPassable()
                    && !b.getRelative(BlockFace.DOWN).isPassable()) {
                return l;
            }
        }
        return base;
    }

    // ---------------------------------------------------------------------
    // follow / stay
    // ---------------------------------------------------------------------

    private void follow(NullUnit u, LivingEntity me, Player holder) {
        NullBody.Nav nav = u.npc.getNavigator();
        Location hl = holder.getLocation();
        double tp = cfg().getDouble("nulls.teleport-distance", 40);
        if (!hl.getWorld().equals(me.getWorld()) || hl.distanceSquared(me.getLocation()) > tp * tp) {
            u.npc.teleport(near(holder), TeleportCause.PLUGIN);
            nav.cancelNavigation();
            return;
        }
        double fd = cfg().getDouble("nulls.follow-distance", 4.0);
        if (hl.distance(me.getLocation()) > fd && !nav.isNavigating()) {
            nav.setTarget(holder, false);
        }
    }

    private void stay(NullUnit u, LivingEntity me) {
        if (u.stayPoint == null) {
            u.stayPoint = me.getLocation().clone();
        }
        NullBody.Nav nav = u.npc.getNavigator();
        if (u.stayPoint.getWorld().equals(me.getWorld())
                && u.stayPoint.distanceSquared(me.getLocation()) > 9 && !nav.isNavigating()) {
            nav.setTarget(u.stayPoint);
        }
    }

    // ---------------------------------------------------------------------
    // hazards (lava / fire) and eating
    // ---------------------------------------------------------------------

    private boolean nearHazard(Location l) {
        World w = l.getWorld();
        if (w == null) {
            return false;
        }
        int bx = l.getBlockX();
        int by = l.getBlockY();
        int bz = l.getBlockZ();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (HAZARDS.contains(w.getBlockAt(bx + dx, by + dy, bz + dz).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean standable(World w, int x, int y, int z) {
        Block feet = w.getBlockAt(x, y, z);
        Block head = feet.getRelative(BlockFace.UP);
        Block floor = feet.getRelative(BlockFace.DOWN);
        if (!feet.isPassable() || feet.isLiquid() || !head.isPassable() || head.isLiquid()) {
            return false;
        }
        if (!floor.getType().isSolid()) {
            return false;
        }
        return !nearHazard(feet.getLocation());
    }

    private Location findSafeNear(Location center, int radius) {
        World w = center.getWorld();
        if (w == null) {
            return null;
        }
        int[] dys = {0, 1, -1, 2, -2};
        for (int i = 0; i < 24; i++) {
            int x = center.getBlockX() + rng.nextInt(radius * 2 + 1) - radius;
            int z = center.getBlockZ() + rng.nextInt(radius * 2 + 1) - radius;
            if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            for (int dy : dys) {
                int y = center.getBlockY() + dy;
                if (standable(w, x, y, z)) {
                    return new Location(w, x + 0.5, y, z + 0.5);
                }
            }
        }
        return null;
    }

    /** Random safe spot on the surface (or in a shallow cave mouth) around the centre. */
    private Location findSafeSurface(Location center, int radius, int depth) {
        World w = center.getWorld();
        if (w == null) {
            return null;
        }
        for (int i = 0; i < 16; i++) {
            double ang = rng.nextDouble() * Math.PI * 2;
            double d = 3 + rng.nextDouble() * Math.max(1, radius - 3);
            int x = center.getBlockX() + (int) Math.round(Math.cos(ang) * d);
            int z = center.getBlockZ() + (int) Math.round(Math.sin(ang) * d);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            int top = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            int y = top + 1;
            if (depth > 0 && rng.nextInt(100) < 35) {
                for (int yy = top; yy >= top - depth; yy--) {
                    if (standable(w, x, yy, z)) {
                        y = yy;
                        break;
                    }
                }
            }
            if (standable(w, x, y, z)) {
                return new Location(w, x + 0.5, y, z + 0.5);
            }
        }
        return null;
    }

    private boolean escapeHazard(NullUnit u, LivingEntity me, long now) {
        boolean burning = me.getFireTicks() > 0;
        if (!burning && !nearHazard(me.getLocation())) {
            return false;
        }
        if (cfg().getBoolean("nulls.lava-fire-safety-net", true)) {
            me.setFireTicks(0);
        }
        if (now - u.lastEscape < 1000) {
            return true;
        }
        u.lastEscape = now;
        Location safe = findSafeNear(me.getLocation(), 10);
        if (safe != null) {
            u.npc.getNavigator().setTarget(safe);
            u.navTargetId = null;
        }
        return true;
    }

    private void tryEat(NullUnit u, LivingEntity me, long now) {
        if (now - u.lastEat < 2000) {
            return;
        }
        double pct = me.getHealth() / me.getMaxHealth() * 100.0;
        if (pct > cfg().getDouble("pvp.eat-below-health-percent", 55)) {
            return;
        }
        int slot = -1;
        Material kind = Material.GOLDEN_APPLE;
        if (pct < 30) {
            slot = u.inventory.first(Material.ENCHANTED_GOLDEN_APPLE);
            if (slot >= 0) {
                kind = Material.ENCHANTED_GOLDEN_APPLE;
            }
        }
        if (slot < 0) {
            slot = u.inventory.first(Material.GOLDEN_APPLE);
            kind = Material.GOLDEN_APPLE;
        }
        if (slot < 0) {
            slot = u.inventory.first(Material.ENCHANTED_GOLDEN_APPLE);
            kind = Material.ENCHANTED_GOLDEN_APPLE;
        }
        if (slot < 0) {
            return;
        }
        ItemStack it = u.inventory.getItem(slot);
        if (it == null) {
            return;
        }
        if (it.getAmount() <= 1) {
            u.inventory.setItem(slot, null);
        } else {
            it.setAmount(it.getAmount() - 1);
            u.inventory.setItem(slot, it);
        }
        u.lastEat = now;
        u.npc.swing(true);
        if (kind == Material.ENCHANTED_GOLDEN_APPLE) {
            me.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 400, 1));
            me.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 3));
            me.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 6000, 0));
            me.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 6000, 0));
        } else {
            me.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
            me.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
        }
        me.getWorld().playSound(me.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 1f);
        applyEquipment(u);
        dirty = true;
    }

    // ---------------------------------------------------------------------
    // targeting
    // ---------------------------------------------------------------------

    private boolean validTarget(TotemState ts, LivingEntity me, LivingEntity t) {
        if (t == null || !t.isValid() || t.isDead() || unitOf(t) != null) {
            return false;
        }
        if (!t.getWorld().equals(me.getWorld())) {
            return false;
        }
        if (t.getLocation().distanceSquared(me.getLocation()) > 40 * 40) {
            return false;
        }
        if (t instanceof Player p) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                return false;
            }
            return !isFriendly(ts, p);
        }
        return true;
    }

    private LivingEntity findTarget(TotemState ts, NullUnit u, LivingEntity me, Player holder) {
        if (u.targetId != null) {
            Entity cur = Bukkit.getEntity(u.targetId);
            if (cur instanceof LivingEntity le && validTarget(ts, me, le)) {
                return le;
            }
            u.targetId = null;
        }
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;

        for (UUID id : new ArrayList<>(ts.threats.keySet())) {
            Entity en = Bukkit.getEntity(id);
            if (en instanceof LivingEntity le && validTarget(ts, me, le)) {
                double d = le.getLocation().distanceSquared(me.getLocation());
                if (d < bestD) {
                    bestD = d;
                    best = le;
                }
            }
        }
        if (best == null) {
            for (UUID id : new ArrayList<>(ts.attack)) {
                Player t = Bukkit.getPlayer(id);
                if (t != null && validTarget(ts, me, t)) {
                    double d = t.getLocation().distanceSquared(me.getLocation());
                    if (d < bestD) {
                        bestD = d;
                        best = t;
                    }
                }
            }
        }
        if (best == null) {
            Location center;
            double radius;
            if (u.mode == NullUnit.Mode.STAY && u.stayPoint != null) {
                center = u.stayPoint;
                radius = 8;
            } else if ((u.mode == NullUnit.Mode.FOLLOW || u.mode == NullUnit.Mode.WORK) && holder != null
                    && holder.getWorld().equals(me.getWorld())) {
                center = holder.getLocation();
                radius = cfg().getDouble("nulls.protect-radius", 14);
            } else {
                center = me.getLocation();
                radius = 16;
            }
            best = nearestHostile(ts, me, center, radius);
        }
        if (best != null) {
            u.targetId = best.getUniqueId();
        }
        return best;
    }

    private LivingEntity nearestHostile(TotemState ts, LivingEntity me, Location center, double radius) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity en : me.getNearbyEntities(radius, radius, radius)) {
            if (!(en instanceof Enemy)) {
                continue;
            }
            if (!(en instanceof LivingEntity le)) {
                continue;
            }
            if (le.isDead() || IGNORED.contains(le.getType()) || unitOf(le) != null) {
                continue;
            }
            if (!le.getWorld().equals(center.getWorld())
                    || le.getLocation().distanceSquared(center) > radius * radius) {
                continue;
            }
            if (!me.hasLineOfSight(le)) {
                continue;
            }
            double d = le.getLocation().distanceSquared(me.getLocation());
            if (d < bestD) {
                bestD = d;
                best = le;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------------
    // combat
    // ---------------------------------------------------------------------

    private double damageOf(ItemStack it) {
        if (it == null || it.getType().isAir()) {
            return 1;
        }
        double base = switch (it.getType()) {
            case WOODEN_SWORD, GOLDEN_SWORD -> 4;
            case STONE_SWORD -> 5;
            case IRON_SWORD -> 6;
            case DIAMOND_SWORD -> 7;
            case NETHERITE_SWORD -> 8;
            case MACE -> 6;
            case WOODEN_AXE, GOLDEN_AXE -> 7;
            case STONE_AXE, IRON_AXE, DIAMOND_AXE -> 9;
            case NETHERITE_AXE -> 10;
            case WOODEN_PICKAXE, GOLDEN_PICKAXE -> 2;
            case STONE_PICKAXE -> 3;
            case IRON_PICKAXE -> 4;
            case DIAMOND_PICKAXE -> 5;
            case NETHERITE_PICKAXE -> 6;
            case TRIDENT -> 9;
            default -> 1;
        };
        int sharp = it.getEnchantmentLevel(Enchantment.SHARPNESS);
        if (sharp > 0) {
            base += 0.5 * sharp + 0.5;
        }
        return base;
    }

    private void fight(NullUnit u, LivingEntity me, LivingEntity target, long now) {
        Location tl = target.getLocation();
        double dist = me.getLocation().distance(tl);
        NullBody.Nav nav = u.npc.getNavigator();

        if (tryWindSmash(u, me, target, dist, now)) {
            return;
        }
        if (dist > 2.9) {
            if (!nav.isNavigating() || !target.getUniqueId().equals(u.navTargetId)) {
                nav.setTarget(target, false);
                u.navTargetId = target.getUniqueId();
            }
        } else {
            nav.cancelNavigation();
            u.navTargetId = null;
        }
        if (dist <= 3.4) {
            u.npc.faceLocation(tl);
            boolean mace = u.mainHand != null && u.mainHand.getType() == Material.MACE;
            boolean axe = u.mainHand != null && u.mainHand.getType().name().endsWith("_AXE");
            long cd = axe ? 1000L : (mace ? 900L : 600L);
            if (now - u.lastAttack >= cd) {
                u.lastAttack = now;
                u.npc.swing(false);
                target.damage(damageOf(u.mainHand), me);
            }
        }
    }

    private boolean tryWindSmash(NullUnit u, LivingEntity me, LivingEntity target, double dist, long now) {
        if (u.mainHand == null || u.mainHand.getType() != Material.MACE) {
            return false;
        }
        long cd = cfg().getLong("pvp.wind-charge-cooldown-seconds", 6) * 1000L;
        if (now - u.lastWind < cd || u.smashArmed) {
            return false;
        }
        if (dist < 4.0 || dist > 10.0 || !me.isOnGround()) {
            return false;
        }
        int slot = u.inventory.first(Material.WIND_CHARGE);
        if (slot < 0) {
            return false;
        }
        ItemStack charge = u.inventory.getItem(slot);
        if (charge == null) {
            return false;
        }
        if (charge.getAmount() <= 1) {
            u.inventory.setItem(slot, null);
        } else {
            charge.setAmount(charge.getAmount() - 1);
            u.inventory.setItem(slot, charge);
        }
        u.lastWind = now;
        applyEquipment(u);

        Location feet = me.getLocation();
        Vector toward = target.getLocation().toVector().subtract(feet.toVector());
        toward.setY(0);
        if (toward.lengthSquared() > 0.0001) {
            toward.normalize().multiply(0.35);
        }
        me.getWorld().spawn(feet.clone().add(0, 0.1, 0), WindCharge.class, wc -> {
            wc.setShooter(me);
            wc.setVelocity(new Vector(0, -1, 0));
        });
        me.setVelocity(new Vector(toward.getX(), 1.15, toward.getZ()));
        u.smashArmed = true;
        u.smashStart = now;
        u.smashUntil = now + 4000L;
        u.apexY = feet.getY();
        return true;
    }

    /** Runs every 2 ticks: lands the mace smash for Nulls that wind-charged into the air. */
    private void tickSmash() {
        long now = System.currentTimeMillis();
        for (TotemState ts : states.values()) {
            for (NullUnit u : ts.units) {
                if (!u.smashArmed) {
                    continue;
                }
                if (u.npc == null || !u.npc.isSpawned() || !(u.npc.getEntity() instanceof LivingEntity me)) {
                    u.smashArmed = false;
                    continue;
                }
                if (now > u.smashUntil) {
                    u.smashArmed = false;
                    continue;
                }
                u.apexY = Math.max(u.apexY, me.getLocation().getY());
                Entity te = u.targetId != null ? Bukkit.getEntity(u.targetId) : null;
                if (!(te instanceof LivingEntity target) || target.isDead()
                        || !target.getWorld().equals(me.getWorld())) {
                    if (me.isOnGround() && now - u.smashStart > 400) {
                        u.smashArmed = false;
                    }
                    continue;
                }
                boolean falling = me.getVelocity().getY() < -0.15;
                Location a = me.getLocation();
                Location b = target.getLocation();
                double hd = Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
                double vd = a.getY() - b.getY();
                if (falling && hd <= 2.6 && vd >= -0.5 && vd <= 4.5) {
                    double fall = Math.max(0, u.apexY - b.getY());
                    double bonus = 0;
                    double f = fall;
                    bonus += Math.min(f, 3) * 4;
                    f -= 3;
                    if (f > 0) {
                        bonus += Math.min(f, 5) * 2;
                        f -= 5;
                        if (f > 0) {
                            bonus += f;
                        }
                    }
                    u.npc.swing(false);
                    target.damage(6 + bonus, me);
                    me.getWorld().playSound(b, Sound.ITEM_MACE_SMASH_GROUND, 1f, 1f);
                    u.smashArmed = false;
                    u.lastAttack = now;
                } else if (me.isOnGround() && now - u.smashStart > 400) {
                    u.smashArmed = false;
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // grinding
    // ---------------------------------------------------------------------

    private void grind(NullUnit u, LivingEntity me, long now) {
        if (u.anchor == null || !u.anchor.getWorld().equals(me.getWorld())) {
            u.anchor = me.getLocation().clone();
        }
        NullBody.Nav nav = u.npc.getNavigator();

        if (cfg().getBoolean("grind.pickup-loot", true)) {
            for (Entity en : me.getNearbyEntities(2.5, 2, 2.5)) {
                if (en instanceof Item item && item.getPickupDelay() <= 0) {
                    ItemStack st = item.getItemStack();
                    if (util.isNullTotem(st)) {
                        continue;
                    }
                    Map<Integer, ItemStack> left = u.inventory.addItem(st.clone());
                    if (left.isEmpty()) {
                        item.remove();
                    } else {
                        item.setItemStack(left.values().iterator().next());
                    }
                    dirty = true;
                }
            }
        }

        GrindSpec spec = u.spec;
        if (spec != null) {
            if (!spec.mobs.isEmpty()) {
                LivingEntity prey = findPrey(me, spec);
                if (prey != null) {
                    if (u.activeTool != null) {
                        u.activeTool = null;
                        u.mineBlock = null;
                        applyEquipment(u);
                    }
                    fight(u, me, prey, now);
                    return;
                }
            }
            if (spec.mines() && mine(u, me, now, spec)) {
                return;
            }
            if (u.activeTool != null) {
                u.activeTool = null;
                applyEquipment(u);
            }
        }

        if (nav.isNavigating()) {
            if (now > u.nextWander) {
                nav.cancelNavigation();
            }
            return;
        }
        if (now < u.idleUntil) {
            return;
        }
        Location dest = null;
        if (cfg().getBoolean("grind.pickup-loot", true)) {
            for (Entity en : me.getNearbyEntities(12, 6, 12)) {
                if (en instanceof Item item && !util.isNullTotem(item.getItemStack())
                        && !nearHazard(item.getLocation())) {
                    dest = item.getLocation();
                    break;
                }
            }
        }
        if (dest == null) {
            dest = findSafeSurface(u.anchor, cfg().getInt("grind.radius", 24),
                    cfg().getInt("grind.max-depth-below-surface", 4));
        }
        if (dest != null) {
            nav.setTarget(dest);
        }
        u.nextWander = now + 8000L + rng.nextInt(6000);
        u.idleUntil = now + 1500L + rng.nextInt(2500);
    }

    // ---------------------------------------------------------------------
    // targeted grinding: /grind <null> <ore | item | mob drop>
    // ---------------------------------------------------------------------

    private LivingEntity findPrey(LivingEntity me, GrindSpec spec) {
        double r = cfg().getDouble("grind.mob-scan-radius", 20);
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (Entity en : me.getNearbyEntities(r, r / 2, r)) {
            if (!(en instanceof LivingEntity le) || le.isDead() || !spec.mobs.contains(le.getType())
                    || unitOf(le) != null || le.customName() != null) {
                continue;
            }
            if (le instanceof org.bukkit.entity.Tameable t && t.isTamed()) {
                continue;
            }
            if (nearHazard(le.getLocation())) {
                continue;
            }
            double d = le.getLocation().distanceSquared(me.getLocation());
            if (d < bd) {
                bd = d;
                best = le;
            }
        }
        return best;
    }

    private static long posKey(Block b) {
        return ((long) b.getX() & 0x3FFFFFFL) << 38 | ((long) b.getZ() & 0x3FFFFFFL) << 12 | ((long) (b.getY() + 64) & 0xFFFL);
    }

    private boolean isToolItem(Material m) {
        String n = m.name();
        return n.endsWith("_PICKAXE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE")
                || m == Material.SHEARS;
    }

    public boolean hasAnyTool(NullUnit u) {
        for (ItemStack it : u.inventory.getContents()) {
            if (it != null && isToolItem(it.getType())) {
                return true;
            }
        }
        return false;
    }

    /** The best tool in the Null's inventory for this block, an AIR stack for bare hands, or null if it cannot be mined. */
    private ItemStack toolFor(NullUnit u, Block b) {
        ItemStack best = null;
        double bestScore = -1;
        for (ItemStack it : u.inventory.getContents()) {
            if (it == null || !isToolItem(it.getType())) {
                continue;
            }
            boolean ok;
            try {
                ok = b.isPreferredTool(it);
            } catch (Throwable t) {
                ok = false;
            }
            if (!ok) {
                continue;
            }
            double score = tierOf(it.getType()) * 10 + it.getEnchantmentLevel(Enchantment.EFFICIENCY);
            if (score > bestScore) {
                bestScore = score;
                best = it;
            }
        }
        if (best != null) {
            return best;
        }
        boolean needs;
        try {
            needs = b.getBlockData().requiresCorrectToolForDrops();
        } catch (Throwable t) {
            needs = false;
        }
        return needs ? null : new ItemStack(Material.AIR);
    }

    private long breakMillis(Block b, ItemStack tool) {
        double hardness = Math.max(0.05, b.getType().getHardness());
        double speed = 1;
        boolean preferred = false;
        if (tool != null && !tool.getType().isAir()) {
            speed = switch (tierOf(tool.getType())) {
                case 6 -> 9;
                case 5 -> 8;
                case 4 -> 6;
                case 3, 1 -> 4;
                case 2 -> 12;
                default -> 2;
            };
            int eff = tool.getEnchantmentLevel(Enchantment.EFFICIENCY);
            if (eff > 0) {
                speed += eff * eff + 1;
            }
            try {
                preferred = b.isPreferredTool(tool);
            } catch (Throwable t) {
                preferred = false;
            }
        }
        double ticks = preferred ? hardness * 30 / speed : hardness * 100 / Math.max(1, speed / 2);
        double mult = cfg().getDouble("grind.mine-time-multiplier", 1.0);
        return Math.max(250L, (long) (ticks * 50 * mult));
    }

    private boolean exposed(Block b) {
        for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
                BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            if (n.getType() == Material.LAVA) {
                return false;
            }
        }
        for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
                BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            if (n.isPassable() && n.getType() != Material.LAVA) {
                return true;
            }
        }
        return false;
    }

    private boolean claimedByOther(NullUnit u, Block b) {
        TotemState ts = states.get(u.totemId);
        if (ts == null) {
            return false;
        }
        for (NullUnit x : ts.units) {
            if (x != u && x.mineBlock != null && x.mineBlock.equals(b)) {
                return true;
            }
        }
        return false;
    }

    private Block findMineBlock(NullUnit u, LivingEntity me, GrindSpec spec, long now) {
        int r = cfg().getInt("grind.scan-radius", 16);
        int v = cfg().getInt("grind.scan-height", 10);
        Location l = me.getLocation();
        World w = l.getWorld();
        int cx = l.getBlockX();
        int cy = l.getBlockY();
        int cz = l.getBlockZ();
        List<Block> found = new ArrayList<>();
        boolean needToolButNone = false;
        int minY = w.getMinHeight();
        int maxY = w.getMaxHeight() - 1;
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = Math.max(minY, cy - v); y <= Math.min(maxY, cy + v); y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (b.getType().isAir() || u.badBlocks.contains(posKey(b)) || !spec.matches(b)) {
                        continue;
                    }
                    if (!exposed(b)) {
                        continue;
                    }
                    if (u.anchor != null && u.anchor.getWorld().equals(w)
                            && u.anchor.distanceSquared(b.getLocation()) > Math.pow(cfg().getInt("grind.radius", 24) * 2.5, 2)) {
                        continue;
                    }
                    found.add(b);
                }
            }
        }
        found.sort(java.util.Comparator.comparingDouble(b -> b.getLocation().distanceSquared(l)));
        int tested = 0;
        for (Block b : found) {
            if (tested++ > 14) {
                break;
            }
            if (claimedByOther(u, b) || nearHazard(b.getLocation())) {
                continue;
            }
            if (toolFor(u, b) == null) {
                needToolButNone = true;
                continue;
            }
            Location stand = findSafeNear(b.getLocation().add(0.5, 0.5, 0.5), 3);
            if (stand == null) {
                u.badBlocks.add(posKey(b));
                continue;
            }
            u.mineStand = stand;
            return b;
        }
        if (needToolButNone && now - u.lastToolWarn > 60000L) {
            u.lastToolWarn = now;
            Player holder = holderOf(u.totemId);
            if (holder != null) {
                Msg.send(holder, "&8[NULL] &f" + u.name + " &7found &f" + spec.label
                        + " &7but needs a pickaxe (or the right tool). Put one in its inventory: /null inv " + u.name);
            }
        }
        return null;
    }

    /** Returns true while the Null is busy mining (so the wander logic is skipped). */
    private boolean mine(NullUnit u, LivingEntity me, long now, GrindSpec spec) {
        if (now > u.badClear) {
            u.badBlocks.clear();
            u.badClear = now + 90000L;
        }
        Block b = u.mineBlock;
        if (b != null && (!b.getWorld().equals(me.getWorld()) || !spec.matches(b))) {
            b = null;
            u.mineBlock = null;
            u.mineEnd = 0;
        }
        if (b == null) {
            if (now < u.nextScan) {
                return false;
            }
            u.nextScan = now + 2500L + rng.nextInt(1500);
            b = findMineBlock(u, me, spec, now);
            if (b == null) {
                return false;
            }
            u.mineBlock = b;
            u.mineEnd = 0;
        }
        ItemStack tool = toolFor(u, b);
        if (tool == null) {
            u.mineBlock = null;
            return false;
        }
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        NullBody.Nav nav = u.npc.getNavigator();
        if (c.distanceSquared(me.getEyeLocation()) > 16) {
            if (!nav.isNavigating() || now - u.lastNav > 2500) {
                Location stand = u.mineStand != null ? u.mineStand : findSafeNear(c, 3);
                if (stand == null) {
                    u.badBlocks.add(posKey(b));
                    u.mineBlock = null;
                    return false;
                }
                nav.setTarget(stand);
                u.lastNav = now;
            }
            u.mineEnd = 0;
            return true;
        }
        nav.cancelNavigation();
        u.npc.faceLocation(c);
        ItemStack held = tool.getType().isAir() ? null : tool;
        Material want = held == null ? Material.AIR : held.getType();
        if (u.activeTool == null || u.activeTool.getType() != want) {
            u.activeTool = held == null ? new ItemStack(Material.AIR) : held.clone();
            applyEquipment(u);
        }
        if (u.mineEnd == 0) {
            u.mineEnd = now + breakMillis(b, tool);
        }
        if (now - u.lastSwing > 350L) {
            u.lastSwing = now;
            u.npc.swing(false);
            b.getWorld().spawnParticle(Particle.BLOCK, c, 4, 0.3, 0.3, 0.3, b.getBlockData());
            b.getWorld().playSound(c, b.getBlockData().getSoundGroup().getHitSound(), 0.6f, 0.8f);
        }
        if (now >= u.mineEnd) {
            breakMined(u, me, b, tool);
            u.mineBlock = null;
            u.mineEnd = 0;
            u.nextScan = 0; // look for the next block (veins) right away
        }
        return true;
    }

    private void breakMined(NullUnit u, LivingEntity me, Block b, ItemStack tool) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || m.getHardness() < 0 || b.getState() instanceof Container) {
            return;
        }
        Player owner = holderOf(u.totemId);
        if (owner != null) {
            BlockBreakEvent ev = new BlockBreakEvent(b, owner);
            Bukkit.getPluginManager().callEvent(ev);
            if (ev.isCancelled()) {
                u.badBlocks.add(posKey(b));
                return;
            }
        }
        Collection<ItemStack> drops = b.getDrops(tool, me);
        BlockData data = b.getBlockData();
        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        b.setType(Material.AIR, true);
        World w = b.getWorld();
        w.spawnParticle(Particle.BLOCK, loc, 14, 0.25, 0.25, 0.25, data);
        w.playSound(loc, data.getSoundGroup().getBreakSound(), 1f, 1f);
        boolean full = false;
        for (ItemStack d : drops) {
            Map<Integer, ItemStack> left = u.inventory.addItem(d);
            for (ItemStack l : left.values()) {
                w.dropItemNaturally(loc, l);
                full = true;
            }
        }
        dirty = true;
        if (full && System.currentTimeMillis() - u.lastFullWarn > 60000L) {
            u.lastFullWarn = System.currentTimeMillis();
            if (owner != null) {
                Msg.send(owner, "&8[NULL] &f" + u.name + "&7's inventory is full. Empty it: /null inv " + u.name);
            }
        }
        wearTool(u, tool);
    }

    private void wearTool(NullUnit u, ItemStack tool) {
        if (tool == null || tool.getType().isAir() || tool.getType().getMaxDurability() <= 0) {
            return;
        }
        for (int i = 0; i < u.inventory.getSize(); i++) {
            ItemStack it = u.inventory.getItem(i);
            if (it == null || it.getType() != tool.getType()) {
                continue;
            }
            if (!(it.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dm)) {
                return;
            }
            int unb = it.getEnchantmentLevel(Enchantment.UNBREAKING);
            if (unb > 0 && rng.nextInt(unb + 1) != 0) {
                return;
            }
            dm.setDamage(dm.getDamage() + 1);
            if (dm.getDamage() >= it.getType().getMaxDurability()) {
                u.inventory.setItem(i, null);
                u.activeTool = null;
                u.mineEnd = 0;
                if (u.npc.getEntity() != null) {
                    u.npc.getEntity().getWorld().playSound(u.npc.getEntity().getLocation(),
                            Sound.BLOCK_ANVIL_BREAK, 1f, 1f);
                }
                applyEquipment(u);
            } else {
                it.setItemMeta(dm);
                u.inventory.setItem(i, it);
            }
            return;
        }
    }

    // ---------------------------------------------------------------------
    // /null break and /null build
    // ---------------------------------------------------------------------

    private void work(TotemState ts, NullUnit u, LivingEntity me, Player holder, long now) {
        WorkJob job = ts.job;
        if (job == null) {
            u.mode = NullUnit.Mode.FOLLOW;
            u.workBlock = null;
            return;
        }
        int per = cfg().getInt("work.blocks-per-cycle", 2);
        for (int i = 0; i < per; i++) {
            if (u.workBlock == null) {
                u.workBlock = job.queue.poll();
            }
            if (u.workBlock == null) {
                return;
            }
            Block b = u.workBlock;
            Location c = b.getLocation().add(0.5, 0.5, 0.5);
            if (!c.getWorld().equals(me.getWorld()) || c.distanceSquared(me.getEyeLocation()) > 36) {
                NullBody.Nav nav = u.npc.getNavigator();
                if (!nav.isNavigating() || now - u.lastNav > 2500) {
                    Location stand = findSafeNear(c, 4);
                    if (stand == null) {
                        u.workBlock = null; // unreachable, skip it
                        return;
                    }
                    nav.setTarget(stand);
                    u.lastNav = now;
                }
                return;
            }
            u.npc.faceLocation(c);
            u.npc.swing(false);
            if (job.type == WorkJob.Type.BREAK) {
                doBreak(holder, b);
            } else {
                doPlace(ts, u, holder, job, b);
            }
            u.workBlock = null;
            if (job.outOfBlocks) {
                return;
            }
        }
    }

    private void finishJobIfDone(TotemState ts) {
        WorkJob job = ts.job;
        if (job == null) {
            return;
        }
        boolean busy = false;
        for (NullUnit u : ts.units) {
            if (u.mode == NullUnit.Mode.WORK && u.workBlock != null) {
                busy = true;
                break;
            }
        }
        boolean anyWorker = false;
        for (NullUnit u : ts.units) {
            if (u.mode == NullUnit.Mode.WORK) {
                anyWorker = true;
                break;
            }
        }
        if (job.outOfBlocks || !anyWorker || (job.queue.isEmpty() && !busy)) {
            Player holder = holderOf(ts.id);
            if (holder != null) {
                Msg.send(holder, job.outOfBlocks
                        ? "&cThe Nulls ran out of blocks. Put more in their inventory (/null inv <name>)."
                        : "&aJob finished (" + job.total + " blocks).");
            }
            ts.job = null;
            for (NullUnit u : ts.units) {
                if (u.mode == NullUnit.Mode.WORK) {
                    u.mode = NullUnit.Mode.FOLLOW;
                    u.workBlock = null;
                }
            }
        }
    }

    private void doBreak(Player owner, Block b) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || m.getHardness() < 0 || m == Material.SPAWNER
                || m == Material.END_PORTAL_FRAME || b.getState() instanceof Container) {
            return;
        }
        BlockBreakEvent ev = new BlockBreakEvent(b, owner);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            return;
        }
        ItemStack tool = new ItemStack(Material.NETHERITE_PICKAXE);
        Collection<ItemStack> drops = b.getDrops(tool);
        BlockData data = b.getBlockData();
        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        b.setType(Material.AIR, true);
        World w = b.getWorld();
        w.spawnParticle(Particle.BLOCK, loc, 12, 0.25, 0.25, 0.25, data);
        w.playSound(loc, data.getSoundGroup().getBreakSound(), 1f, 1f);
        for (ItemStack d : drops) {
            Map<Integer, ItemStack> left = owner.getInventory().addItem(d);
            for (ItemStack l : left.values()) {
                owner.getWorld().dropItemNaturally(owner.getLocation(), l);
            }
        }
    }

    private Material takeBlock(TotemState ts, WorkJob job) {
        for (NullUnit x : ts.units) {
            Inventory inv = x.inventory;
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (it == null || it.getType().isAir()) {
                    continue;
                }
                Material m = it.getType();
                boolean ok = job.material != null
                        ? m == job.material
                        : (m.isBlock() && m.isSolid() && !util.isNullTotem(it));
                if (!ok) {
                    continue;
                }
                if (it.getAmount() <= 1) {
                    inv.setItem(i, null);
                } else {
                    it.setAmount(it.getAmount() - 1);
                    inv.setItem(i, it);
                }
                dirty = true;
                return m;
            }
        }
        return null;
    }

    private void doPlace(TotemState ts, NullUnit u, Player owner, WorkJob job, Block b) {
        if (!(b.isEmpty() || b.isReplaceable() || b.isLiquid())) {
            return;
        }
        Material mat = takeBlock(ts, job);
        if (mat == null) {
            job.outOfBlocks = true;
            return;
        }
        BlockState before = b.getState();
        b.setType(mat, true);
        BlockPlaceEvent ev = new BlockPlaceEvent(b, before, b.getRelative(BlockFace.DOWN),
                new ItemStack(mat), owner, true);
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled() || !ev.canBuild()) {
            before.update(true, false);
            u.inventory.addItem(new ItemStack(mat));
            return;
        }
        Location loc = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().playSound(loc, b.getBlockData().getSoundGroup().getPlaceSound(), 1f, 1f);
    }
}
