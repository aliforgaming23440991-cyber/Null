package dev.nullplugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Everything bound to one THE TOTEM OF NULL (identified by its unique id). */
public final class TotemState {

    public final UUID id;
    public int tokens;
    public int kills;
    public int squads;
    public final Set<UUID> team = new HashSet<>();
    public final Set<UUID> attack = new HashSet<>();
    public final Map<UUID, Long> threats = new HashMap<>();
    public final List<NullUnit> units = new ArrayList<>();
    public UUID lastHolder;
    public long holderlessSince = -1;
    public WorkJob job;

    public TotemState(UUID id) {
        this.id = id;
    }
}
