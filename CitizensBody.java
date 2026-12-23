package dev.nullplugin;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.ai.Navigator;
import net.citizensnpcs.api.ai.TeleportStuckAction;
import net.citizensnpcs.api.npc.MemoryNPCDataStore;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.trait.trait.Equipment;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** A real player NPC made by the Citizens plugin (proper walking, swinging and armor animations). */
final class CitizensBody extends NullBody {

    private static NPCRegistry registry;

    static synchronized NPCRegistry registry() {
        if (registry == null) {
            registry = CitizensAPI.createAnonymousNPCRegistry(new MemoryNPCDataStore());
        }
        return registry;
    }

    static synchronized void shutdownRegistry() {
        if (registry != null) {
            try {
                registry.deregisterAll();
            } catch (Exception ignored) {
                // shutting down anyway
            }
            registry = null;
        }
    }

    private final NullPlugin plugin;
    private final NPC npc;
    private final CitizensNav nav = new CitizensNav();

    CitizensBody(NullPlugin plugin, NullUnit unit) {
        this.plugin = plugin;
        this.npc = registry().createNPC(EntityType.PLAYER, unit.name);
        npc.setProtected(false);
        String skinName = plugin.getConfig().getString("skin.name", "");
        String tex = plugin.getConfig().getString("skin.texture", "");
        if (tex != null && !tex.isBlank()) {
            npc.getOrAddTrait(SkinTrait.class).setSkinPersistent("null_" + unit.id.toString().substring(0, 8),
                    plugin.getConfig().getString("skin.signature", ""), tex);
        } else if (skinName != null && !skinName.isBlank()) {
            npc.getOrAddTrait(SkinTrait.class).setSkinName(skinName);
        }
    }

    @Override
    public String backendName() {
        return "Citizens";
    }

    @Override
    public boolean isSpawned() {
        return npc.isSpawned();
    }

    @Override
    public LivingEntity getEntity() {
        return npc.getEntity() instanceof LivingEntity le ? le : null;
    }

    @Override
    public boolean owns(UUID id) {
        return id != null && npc.isSpawned() && npc.getEntity() != null && id.equals(npc.getEntity().getUniqueId());
    }

    @Override
    public Nav getNavigator() {
        return nav;
    }

    @Override
    public boolean spawn(Location loc) {
        if (npc.isSpawned()) {
            return true;
        }
        if (!npc.spawn(loc)) {
            return false;
        }
        npc.getNavigator().getDefaultParameters()
                .speedModifier((float) plugin.getConfig().getDouble("nulls.speed", 1.25))
                .range(64f)
                .stuckAction(TeleportStuckAction.INSTANCE);
        return true;
    }

    @Override
    public void despawn() {
        try {
            if (npc.isSpawned()) {
                npc.despawn();
            }
        } catch (Exception ignored) {
            // already gone
        }
    }

    @Override
    public void destroy() {
        try {
            npc.destroy();
        } catch (Exception ignored) {
            // already gone
        }
    }

    @Override
    public void teleport(Location to, TeleportCause cause) {
        if (npc.isSpawned()) {
            npc.teleport(to, cause);
        }
    }

    @Override
    public void faceLocation(Location at) {
        if (npc.isSpawned() && at != null) {
            npc.faceLocation(at);
        }
    }

    @Override
    public void swing(boolean offHand) {
        LivingEntity e = getEntity();
        if (e == null) {
            return;
        }
        if (offHand) {
            e.swingOffHand();
        } else {
            e.swingMainHand();
        }
    }

    @Override
    public void setGear(ItemStack helmet, ItemStack chest, ItemStack legs, ItemStack boots,
                        ItemStack main, ItemStack off) {
        Equipment eq = npc.getOrAddTrait(Equipment.class);
        eq.set(Equipment.EquipmentSlot.HELMET, helmet);
        eq.set(Equipment.EquipmentSlot.CHESTPLATE, chest);
        eq.set(Equipment.EquipmentSlot.LEGGINGS, legs);
        eq.set(Equipment.EquipmentSlot.BOOTS, boots);
        eq.set(Equipment.EquipmentSlot.HAND, main);
        eq.set(Equipment.EquipmentSlot.OFF_HAND, off);
    }

    private final class CitizensNav implements Nav {
        private Navigator n() {
            return npc.getNavigator();
        }

        @Override
        public void setTarget(Location l) {
            if (npc.isSpawned()) {
                n().setTarget(l);
            }
        }

        @Override
        public void setTarget(LivingEntity e, boolean aggressive) {
            if (npc.isSpawned()) {
                n().setTarget(e, aggressive);
            }
        }

        @Override
        public void cancelNavigation() {
            if (npc.isSpawned()) {
                n().cancelNavigation();
            }
        }

        @Override
        public boolean isNavigating() {
            return npc.isSpawned() && n().isNavigating();
        }
    }
}
