package dev.nullplugin;

import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Zombie;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/**
 * The physical body of one Null, with no outside plugin needed.
 *
 * <ul>
 *   <li><b>brain</b>: an invisible, silent Zombie with its vanilla goals removed. It provides health,
 *       armor, pathfinding, fall/lava handling and hit detection.</li>
 *   <li><b>visual</b>: a Paper Mannequin (a real player-model entity) with the scrambled name and the
 *       black skin, teleported onto the brain every tick.</li>
 * </ul>
 */
public final class MannequinBody extends NullBody {

    private final NullPlugin plugin;
    private final NullUnit unit;
    private final BrainNav nav = new BrainNav();

    private Mob brain;
    private Entity visual;
    private UUID brainId;
    private UUID visualId;
    private int tickCounter;

    public MannequinBody(NullPlugin plugin, NullUnit unit) {
        this.plugin = plugin;
        this.unit = unit;
    }

    // ------------------------------------------------------------------
    // state
    // ------------------------------------------------------------------

    @Override
    public String backendName() {
        return "Mannequin";
    }

    @Override
    public boolean isSpawned() {
        return brain != null && brain.isValid() && !brain.isDead();
    }

    public LivingEntity getEntity() {
        return isSpawned() ? brain : null;
    }

    public boolean owns(UUID id) {
        return id != null && (id.equals(brainId) || id.equals(visualId));
    }

    @Override
    public boolean isVisual(UUID id) {
        return id != null && id.equals(visualId);
    }

    public NullBody.Nav getNavigator() {
        return nav;
    }

    // ------------------------------------------------------------------
    // spawn / despawn
    // ------------------------------------------------------------------

    public boolean spawn(Location loc) {
        if (isSpawned()) {
            return true;
        }
        World w = loc.getWorld();
        if (w == null) {
            return false;
        }
        try {
            Zombie z = w.spawn(loc, Zombie.class, false, zz -> {
                zz.setBaby(false);
                zz.setShouldBurnInDay(false);
                zz.setCanBreakDoors(false);
                zz.setSilent(true);
                zz.setInvisible(true);
                zz.setCanPickupItems(false);
                zz.setRemoveWhenFarAway(false);
                zz.setPersistent(false);
                zz.setCollidable(false);
                zz.getPersistentDataContainer().set(key(plugin), PersistentDataType.STRING, unit.id.toString());
            });
            Bukkit.getMobGoals().removeAllGoals(z);
            z.getPathfinder().setCanOpenDoors(true);
            z.getPathfinder().setCanPassDoors(true);
            z.getPathfinder().setCanFloat(true);
            brain = z;
            brainId = z.getUniqueId();
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not spawn Null brain: " + t);
            return false;
        }
        makeVisual(loc);
        return true;
    }


    private void makeVisual(Location loc) {
        removeVisual();
        try {
            Entity e = loc.getWorld().spawnEntity(loc, EntityType.MANNEQUIN);
            if (e instanceof Mannequin m) {
                m.setProfile(buildProfile());
                m.setDescription(null);
                m.customName(Component.text(unit.name));
                m.setCustomNameVisible(true);
                m.setGravity(false);
                m.setSilent(true);
                m.setPersistent(false);
                m.setCollidable(false);
                m.getPersistentDataContainer().set(key(plugin), PersistentDataType.STRING, unit.id.toString());
            }
            visual = e;
            visualId = e.getUniqueId();
            brain.setInvisible(true);
        } catch (Throwable t) {
            // No Mannequin available: show the zombie body itself so the Null is still usable.
            plugin.getLogger().warning("Mannequin unavailable, using the plain body: " + t);
            visual = null;
            visualId = null;
            if (brain != null) {
                brain.setInvisible(false);
                brain.customName(Component.text(unit.name));
                brain.setCustomNameVisible(true);
            }
        }
    }

    private ResolvableProfile buildProfile() {
        ResolvableProfile.Builder b = ResolvableProfile.resolvableProfile();
        String tex = plugin.getConfig().getString("skin.texture", "");
        String sig = plugin.getConfig().getString("skin.signature", "");
        String skinName = plugin.getConfig().getString("skin.name", "");
        if (tex != null && !tex.isBlank()) {
            b.addProperty(new ProfileProperty("textures", tex,
                    (sig == null || sig.isBlank()) ? null : sig));
        } else if (skinName != null && !skinName.isBlank()) {
            b.name(skinName);
        }
        return b.build();
    }

    private void removeVisual() {
        if (visual != null) {
            try {
                visual.remove();
            } catch (Throwable ignored) {
                // already gone
            }
        }
        visual = null;
        visualId = null;
    }

    public void despawn() {
        nav.cancelNavigation();
        removeVisual();
        if (brain != null) {
            try {
                brain.remove();
            } catch (Throwable ignored) {
                // already gone
            }
        }
        brain = null;
        brainId = null;
    }

    public void destroy() {
        despawn();
    }

    // ------------------------------------------------------------------
    // movement helpers
    // ------------------------------------------------------------------

    public void teleport(Location to, TeleportCause cause) {
        if (!isSpawned()) {
            return;
        }
        brain.teleport(to, cause);
        syncVisual();
    }

    public void faceLocation(Location at) {
        if (!isSpawned() || at == null) {
            return;
        }
        Location eye = brain.getEyeLocation();
        double dx = at.getX() - eye.getX();
        double dy = at.getY() - eye.getY();
        double dz = at.getZ() - eye.getZ();
        double hd = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, hd));
        brain.setRotation(yaw, pitch);
    }

    public void swing(boolean offHand) {
        if (!isSpawned()) {
            return;
        }
        LivingEntity target = (visual instanceof LivingEntity v) ? v : brain;
        if (offHand) {
            target.swingOffHand();
        } else {
            target.swingMainHand();
        }
    }

    // ------------------------------------------------------------------
    // equipment (mirrored onto the visible Mannequin)
    // ------------------------------------------------------------------

    public void setGear(ItemStack helmet, ItemStack chest, ItemStack legs, ItemStack boots,
                        ItemStack main, ItemStack off) {
        if (!isSpawned()) {
            return;
        }
        apply(brain.getEquipment(), helmet, chest, legs, boots, main, off);
        if (visual instanceof LivingEntity v) {
            apply(v.getEquipment(), helmet, chest, legs, boots, main, off);
        }
    }

    private static void apply(EntityEquipment eq, ItemStack h, ItemStack c, ItemStack l, ItemStack b,
                              ItemStack m, ItemStack o) {
        if (eq == null) {
            return;
        }
        eq.setHelmet(h);
        eq.setChestplate(c);
        eq.setLeggings(l);
        eq.setBoots(b);
        eq.setItemInMainHand(m);
        eq.setItemInOffHand(o);
        eq.setHelmetDropChance(0f);
        eq.setChestplateDropChance(0f);
        eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f);
        eq.setItemInMainHandDropChance(0f);
        eq.setItemInOffHandDropChance(0f);
    }

    // ------------------------------------------------------------------
    // per tick
    // ------------------------------------------------------------------

    /** Called every server tick by the manager. */
    @Override
    public void tick() {
        if (!isSpawned()) {
            if (visual != null) {
                removeVisual();
            }
            return;
        }
        brain.setTarget(null);
        syncVisual();
        tickCounter++;
        if (tickCounter % 10 == 0) {
            nav.maintain();
        }
    }

    private void syncVisual() {
        if (!isSpawned()) {
            return;
        }
        Location l = brain.getLocation();
        if (visual == null && !brain.isInvisible()) {
            return; // plain-body fallback
        }
        if (visual == null || !visual.isValid()) {
            makeVisual(l);
            if (visual == null) {
                return;
            }
            setGearFromBrain();
        }
        if (visual.getWorld().equals(l.getWorld())) {
            visual.teleport(l);
        } else {
            visual.teleport(l);
        }
    }

    private void setGearFromBrain() {
        EntityEquipment be = brain.getEquipment();
        if (be != null) {
            setGear(be.getHelmet(), be.getChestplate(), be.getLeggings(), be.getBoots(),
                    be.getItemInMainHand(), be.getItemInOffHand());
        }
    }

    // ------------------------------------------------------------------
    // navigation (Paper pathfinder on the hidden brain)
    // ------------------------------------------------------------------

    public final class BrainNav implements NullBody.Nav {
        private Location destLoc;
        private LivingEntity destEntity;
        private boolean active;
        private Location lastPos;
        private int stuck;

        private double speed() {
            return plugin.getConfig().getDouble("nulls.speed", 1.25);
        }

        public void setTarget(Location l) {
            if (!isSpawned() || l == null || l.getWorld() == null) {
                return;
            }
            destEntity = null;
            destLoc = l.clone();
            stuck = 0;
            active = brain.getPathfinder().moveTo(l, speed());
        }

        public void setTarget(LivingEntity e, boolean aggressive) {
            if (!isSpawned() || e == null) {
                return;
            }
            destEntity = e;
            destLoc = null;
            stuck = 0;
            active = brain.getPathfinder().moveTo(e, speed());
        }

        public void cancelNavigation() {
            destLoc = null;
            destEntity = null;
            active = false;
            stuck = 0;
            if (isSpawned()) {
                brain.getPathfinder().stopPathfinding();
            }
        }

        public boolean isNavigating() {
            return active && isSpawned() && brain.getPathfinder().hasPath();
        }

        /** Every half second: refresh the chase path and teleport out of stuck spots. */
        void maintain() {
            if (!active || !isSpawned()) {
                return;
            }
            Location now = brain.getLocation();
            if (destEntity != null) {
                if (!destEntity.isValid() || !destEntity.getWorld().equals(now.getWorld())) {
                    cancelNavigation();
                    return;
                }
                brain.getPathfinder().moveTo(destEntity, speed());
            }
            if (lastPos != null && lastPos.getWorld().equals(now.getWorld())
                    && lastPos.distanceSquared(now) < 0.04) {
                stuck++;
            } else {
                stuck = 0;
            }
            lastPos = now.clone();
            if (stuck >= 6) {
                Location to = destEntity != null ? destEntity.getLocation() : destLoc;
                stuck = 0;
                if (to != null && to.getWorld().equals(now.getWorld())
                        && to.distanceSquared(now) < 48 * 48
                        && to.getBlock().isPassable()) {
                    teleport(to, TeleportCause.PLUGIN);
                    cancelNavigation();
                }
            }
        }
    }
}
