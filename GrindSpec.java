package dev.nullplugin;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a Null should grind: blocks to mine (ores, logs, stone ... or any block whose drop is the item
 * you named) and/or mobs to hunt (for mob drops such as bone or string).
 */
public final class GrindSpec {

    public final String label;
    public final Set<Material> blocks = EnumSet.noneOf(Material.class);
    public final Set<EntityType> mobs = EnumSet.noneOf(EntityType.class);
    /** Item the Null should end up with; any exposed block whose drops contain it counts. */
    public Material item;
    private final Map<Material, Boolean> dropCache = new EnumMap<>(Material.class);

    /** Does this world block count as a target? */
    public boolean matches(Block b) {
        Material t = b.getType();
        if (blocks.contains(t)) {
            return true;
        }
        if (item == null || t.isAir() || untouchable(t)) {
            return false;
        }
        Boolean c = dropCache.get(t);
        if (c == null) {
            boolean hit = false;
            try {
                for (ItemStack d : b.getDrops(new ItemStack(Material.NETHERITE_PICKAXE))) {
                    if (d.getType() == item) {
                        hit = true;
                        break;
                    }
                }
            } catch (Throwable ignored) {
                // no drops
            }
            dropCache.put(t, hit);
            c = hit;
        }
        return c;
    }

    public boolean mines() {
        return !blocks.isEmpty() || item != null;
    }

    private GrindSpec(String label) {
        this.label = label;
    }

    public boolean isEmpty() {
        return blocks.isEmpty() && mobs.isEmpty() && item == null;
    }

    // ------------------------------------------------------------------

    private static final Map<Material, EntityType[]> MOB_DROPS = new EnumMap<>(Material.class);

    static {
        MOB_DROPS.put(Material.BONE, new EntityType[]{EntityType.SKELETON, EntityType.STRAY});
        MOB_DROPS.put(Material.ARROW, new EntityType[]{EntityType.SKELETON, EntityType.STRAY});
        MOB_DROPS.put(Material.ROTTEN_FLESH, new EntityType[]{EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED});
        MOB_DROPS.put(Material.STRING, new EntityType[]{EntityType.SPIDER, EntityType.CAVE_SPIDER});
        MOB_DROPS.put(Material.SPIDER_EYE, new EntityType[]{EntityType.SPIDER, EntityType.CAVE_SPIDER});
        MOB_DROPS.put(Material.GUNPOWDER, new EntityType[]{EntityType.CREEPER, EntityType.WITCH});
        MOB_DROPS.put(Material.ENDER_PEARL, new EntityType[]{EntityType.ENDERMAN});
        MOB_DROPS.put(Material.BLAZE_ROD, new EntityType[]{EntityType.BLAZE});
        MOB_DROPS.put(Material.SLIME_BALL, new EntityType[]{EntityType.SLIME});
        MOB_DROPS.put(Material.MAGMA_CREAM, new EntityType[]{EntityType.MAGMA_CUBE});
        MOB_DROPS.put(Material.GHAST_TEAR, new EntityType[]{EntityType.GHAST});
        MOB_DROPS.put(Material.PHANTOM_MEMBRANE, new EntityType[]{EntityType.PHANTOM});
        MOB_DROPS.put(Material.LEATHER, new EntityType[]{EntityType.COW});
        MOB_DROPS.put(Material.BEEF, new EntityType[]{EntityType.COW});
        MOB_DROPS.put(Material.PORKCHOP, new EntityType[]{EntityType.PIG});
        MOB_DROPS.put(Material.MUTTON, new EntityType[]{EntityType.SHEEP});
        MOB_DROPS.put(Material.WHITE_WOOL, new EntityType[]{EntityType.SHEEP});
        MOB_DROPS.put(Material.CHICKEN, new EntityType[]{EntityType.CHICKEN});
        MOB_DROPS.put(Material.FEATHER, new EntityType[]{EntityType.CHICKEN});
        MOB_DROPS.put(Material.RABBIT, new EntityType[]{EntityType.RABBIT});
        MOB_DROPS.put(Material.INK_SAC, new EntityType[]{EntityType.SQUID});
    }

    private static final EntityType[] HOSTILE = {
            EntityType.ZOMBIE, EntityType.HUSK, EntityType.DROWNED, EntityType.SKELETON, EntityType.STRAY,
            EntityType.SPIDER, EntityType.CAVE_SPIDER, EntityType.CREEPER, EntityType.WITCH, EntityType.SLIME,
            EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PHANTOM, EntityType.BLAZE,
            EntityType.MAGMA_CUBE, EntityType.ZOMBIFIED_PIGLIN
    };
    private static final EntityType[] ANIMALS = {
            EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN, EntityType.RABBIT
    };

    private static boolean isOre(Material m) {
        String n = m.name();
        return m.isBlock() && (n.endsWith("_ORE") || m == Material.ANCIENT_DEBRIS);
    }

    private static boolean untouchable(Material m) {
        String n = m.name();
        return !m.isBlock() || m.isAir() || m.getHardness() < 0 || m == Material.SPAWNER
                || m == Material.END_PORTAL_FRAME || m == Material.TRIAL_SPAWNER || m == Material.VAULT
                || n.contains("CHEST") || n.contains("SHULKER") || n.contains("BARREL")
                || n.contains("FURNACE") || n.contains("HOPPER") || n.contains("_BED")
                || n.contains("SIGN") || n.contains("BANNER") || n.contains("COMMAND_BLOCK")
                || m == Material.BEACON || m == Material.ENCHANTING_TABLE || m == Material.ANVIL;
    }

    /** Parses "diamond", "ore", "iron ore", "oak_log", "logs", "bone", "mobs", or a comma list of those. */
    public static GrindSpec parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        GrindSpec spec = new GrindSpec(raw.trim().toLowerCase(Locale.ROOT));
        List<String> parts = new ArrayList<>();
        for (String p : raw.split(",")) {
            if (!p.isBlank()) {
                parts.add(p);
            }
        }
        for (String p : parts) {
            addOne(spec, p);
        }
        return spec.isEmpty() ? null : spec;
    }

    private static void addOne(GrindSpec spec, String raw) {
        String key = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (key.startsWith("MINECRAFT:")) {
            key = key.substring(10);
        }
        switch (key) {
            case "ORE", "ORES", "ANY_ORE", "ANY", "ANYTHING", "EVERYTHING", "ALL_ORES" -> {
                for (Material m : Material.values()) {
                    if (isOre(m)) {
                        spec.blocks.add(m);
                    }
                }
                return;
            }
            case "WOOD", "LOG", "LOGS", "TREE", "TREES" -> {
                for (Material m : Material.values()) {
                    String n = m.name();
                    if (m.isBlock() && (n.endsWith("_LOG") || n.endsWith("_STEM") || n.endsWith("_WOOD"))
                            && !n.startsWith("STRIPPED_")) {
                        spec.blocks.add(m);
                    }
                }
                return;
            }
            case "MOB", "MOBS", "MONSTER", "MONSTERS", "HOSTILE" -> {
                for (EntityType t : HOSTILE) {
                    spec.mobs.add(t);
                }
                return;
            }
            case "ANIMAL", "ANIMALS", "FOOD" -> {
                for (EntityType t : ANIMALS) {
                    spec.mobs.add(t);
                }
                return;
            }
            default -> {
            }
        }
        Material m = Material.matchMaterial(key);
        if (m == null) {
            m = Material.matchMaterial(key + "_ORE");
        }
        if (m == null) {
            m = Material.matchMaterial(key + "_LOG");
        }
        if (m == null) {
            return;
        }
        if (m.isBlock() && !untouchable(m)) {
            spec.blocks.add(m);
            String n = m.name();
            if (n.endsWith("_ORE")) {
                if (n.startsWith("DEEPSLATE_")) {
                    Material plain = Material.matchMaterial(n.substring(10));
                    if (plain != null) {
                        spec.blocks.add(plain);
                    }
                } else {
                    Material deep = Material.matchMaterial("DEEPSLATE_" + n);
                    if (deep != null) {
                        spec.blocks.add(deep);
                    }
                }
            }
        }
        if (m.isItem()) {
            spec.item = m;
            EntityType[] mobs = MOB_DROPS.get(m);
            if (mobs != null) {
                for (EntityType t : mobs) {
                    spec.mobs.add(t);
                }
            }
        }
    }
}
