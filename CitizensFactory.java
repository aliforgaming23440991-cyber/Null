package dev.nullplugin;

/** Isolated so Citizens classes are only touched when the Citizens plugin is installed. */
final class CitizensFactory {
    private CitizensFactory() {
    }

    static NullBody create(NullPlugin plugin, NullUnit unit) {
        return new CitizensBody(plugin, unit);
    }

    static void shutdown() {
        CitizensBody.shutdownRegistry();
    }
}
