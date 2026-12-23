package dev.nullplugin;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** One Null (a hidden Zombie brain + a Mannequin skin) plus its AI state and inventory. */
public final class NullUnit {

    public enum Mode { FOLLOW, STAY, GRIND, WORK }

    public final UUID id;
    public final UUID totemId;
    public final String name;
    public final boolean elite;
    public final Inventory inventory;

    public NullBody npc;
    public Mode mode = Mode.FOLLOW;

    public UUID targetId;
    public UUID navTargetId;
    public Location anchor;
    public Location stayPoint;
    public long lastAttack;
    public long lastWind;
    public long lastEat;
    public long lastEscape;
    public long lastNav;
    public long nextWander;
    public long idleUntil;
    public long smashStart;
    public long smashUntil;
    public boolean smashArmed;
    public double apexY;
    public ItemStack mainHand;
    public Block workBlock;

    // targeted grinding (/grind <null> <what>)
    public GrindSpec spec;
    public Block mineBlock;
    public Location mineStand;
    public long mineEnd;
    public long lastSwing;
    public long nextScan;
    public long lastToolWarn;
    public long lastFullWarn;
    public ItemStack activeTool;
    public final java.util.Set<Long> badBlocks = new java.util.HashSet<>();
    public long badClear;

    public NullUnit(UUID id, UUID totemId, String name, boolean elite) {
        this.id = id;
        this.totemId = totemId;
        this.name = name;
        this.elite = elite;
        NullInvHolder holder = new NullInvHolder(this);
        this.inventory = Bukkit.createInventory(holder, 27, Component.text("Null " + name));
        holder.inventory = this.inventory;
    }

    /** Marks the inventory GUI of a Null so the listener can recognise it. */
    public static final class NullInvHolder implements InventoryHolder {
        public final NullUnit unit;
        Inventory inventory;

        NullInvHolder(NullUnit unit) {
            this.unit = unit;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
