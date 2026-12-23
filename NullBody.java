package dev.nullplugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** The physical body of one Null. Two backends: Citizens (real player NPC) or a built-in Mannequin body. */
public abstract class NullBody {

    /** Movement controller used by the AI. */
    public interface Nav {
        void setTarget(Location l);

        void setTarget(LivingEntity e, boolean aggressive);

        void cancelNavigation();

        boolean isNavigating();
    }

    public static NamespacedKey key(NullPlugin plugin) {
        return new NamespacedKey(plugin, "null_body");
    }

    /** Picks the backend from config (body.backend: auto | citizens | mannequin). */
    public static NullBody create(NullPlugin plugin, NullUnit unit) {
        String mode = plugin.getConfig().getString("body.backend", "auto").toLowerCase();
        if (!mode.equals("mannequin") && Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            try {
                NullBody b = CitizensFactory.create(plugin, unit);
                if (b != null) {
                    return b;
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("Citizens backend unavailable (" + t + "), using the Mannequin body.");
            }
        }
        return new MannequinBody(plugin, unit);
    }

    public abstract String backendName();

    public abstract boolean isSpawned();

    public abstract LivingEntity getEntity();

    public abstract boolean owns(UUID id);

    public boolean isVisual(UUID id) {
        return false;
    }

    public abstract Nav getNavigator();

    public abstract boolean spawn(Location loc);

    public abstract void despawn();

    public void destroy() {
        despawn();
    }

    public abstract void teleport(Location to, TeleportCause cause);

    public abstract void faceLocation(Location at);

    public abstract void swing(boolean offHand);

    public abstract void setGear(ItemStack helmet, ItemStack chest, ItemStack legs, ItemStack boots,
                                 ItemStack main, ItemStack off);

    /** Called every server tick. */
    public void tick() {
    }
}
