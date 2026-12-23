package dev.nullplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

public final class TotemUtil {

    private final NullPlugin plugin;
    private final NamespacedKey tagKey;
    private final NamespacedKey idKey;

    public TotemUtil(NullPlugin plugin) {
        this.plugin = plugin;
        this.tagKey = new NamespacedKey(plugin, "null_totem");
        this.idKey = new NamespacedKey(plugin, "totem_id");
    }

    public boolean isNullTotem(ItemStack item) {
        if (item == null || item.getType() != Material.TOTEM_OF_UNDYING || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(tagKey, PersistentDataType.BYTE);
    }

    /** The unique id of this totem (the Nulls are bound to this id), or null if it is not a Null totem. */
    public UUID idOf(ItemStack item) {
        if (!isNullTotem(item)) {
            return null;
        }
        String s = item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        if (s == null) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Totem id if the player holds a Null totem in main hand or off hand. */
    public UUID heldId(Player p) {
        UUID id = idOf(p.getInventory().getItemInMainHand());
        if (id != null) {
            return id;
        }
        return idOf(p.getInventory().getItemInOffHand());
    }

    /** Totem id if the player carries a Null totem anywhere in the inventory. */
    public UUID carriedId(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            UUID id = idOf(it);
            if (id != null) {
                return id;
            }
        }
        return null;
    }

    /** Turns a Curse-of-Vanishing Totem of Undying into THE TOTEM OF NULL. Returns true if changed. */
    public boolean convertIfNeeded(ItemStack item) {
        if (item == null || item.getType() != Material.TOTEM_OF_UNDYING) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (pdc.has(tagKey, PersistentDataType.BYTE)) {
            return false;
        }
        if (!meta.hasEnchant(Enchantment.VANISHING_CURSE)) {
            return false;
        }
        pdc.set(tagKey, PersistentDataType.BYTE, (byte) 1);
        pdc.set(idKey, PersistentDataType.STRING, UUID.randomUUID().toString());
        String name = plugin.getConfig().getString("totem.name", "THE TOTEM OF NULL");
        meta.displayName(Component.text(name, NamedTextColor.DARK_GRAY, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Hold it to command THE NULL.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Shift + right-click: open the menu.", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("If it pops, the Null disappear.", NamedTextColor.DARK_RED)
                        .decoration(TextDecoration.ITALIC, false)));
        item.setItemMeta(meta);
        return true;
    }

    public void scan(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && it.getType() == Material.TOTEM_OF_UNDYING && convertIfNeeded(it)) {
                inv.setItem(i, it);
            }
        }
    }

    /** A fresh Curse-of-Vanishing totem (it auto-converts in the holder's inventory). Admin/testing. */
    public ItemStack newCursedTotem() {
        ItemStack t = new ItemStack(Material.TOTEM_OF_UNDYING);
        t.addUnsafeEnchantment(Enchantment.VANISHING_CURSE, 1);
        return t;
    }
}
