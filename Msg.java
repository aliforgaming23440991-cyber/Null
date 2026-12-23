package dev.nullplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

public final class Msg {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private Msg() {
    }

    /** '&' colour codes -> Component, with italics turned off (good for item names/lore). */
    public static Component c(String text) {
        return LEGACY.deserialize(text).decoration(TextDecoration.ITALIC, false);
    }

    public static void send(CommandSender to, String text) {
        if (to != null) {
            to.sendMessage(c("&8[&7Null&8] &7" + text));
        }
    }
}
