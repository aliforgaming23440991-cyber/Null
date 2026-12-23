package dev.nullplugin;

import java.util.Locale;
import java.util.Random;
import java.util.Set;

/** Generates names like ##$#QSSD, Q$0@XL_9 or ______ . Avoids '&', '%', '<', '>'. */
public final class Names {

    private static final String CHARS = "#$@!?*_QWXZSDLKJHGFPOIUYTREMNBVC0123456789";

    private Names() {
    }

    public static String scramble(Random r, Set<String> takenLowercase) {
        for (int attempt = 0; attempt < 200; attempt++) {
            String name;
            if (r.nextInt(10) < 2) {
                int len = 5 + r.nextInt(6);
                StringBuilder sb = new StringBuilder("_".repeat(len));
                if (r.nextBoolean()) {
                    sb.setCharAt(r.nextInt(len), CHARS.charAt(r.nextInt(CHARS.length())));
                }
                name = sb.toString();
            } else {
                int len = 6 + r.nextInt(4);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < len; i++) {
                    sb.append(CHARS.charAt(r.nextInt(CHARS.length())));
                }
                name = sb.toString();
            }
            if (!takenLowercase.contains(name.toLowerCase(Locale.ROOT))) {
                return name;
            }
        }
        return "NULL" + r.nextInt(1_000_000);
    }
}
