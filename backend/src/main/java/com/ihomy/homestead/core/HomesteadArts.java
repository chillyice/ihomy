package com.ihomy.homestead.core;

import com.ihomy.homestead.content.*;

import java.util.*;

/**
 * Frozen at battle start. Only the active weapon supplies a move. No per-instance schema changes.
 */
public record HomesteadArts(String route, int level, Set<String> perks) {
    public static final HomesteadArts NONE = new HomesteadArts("", 0, Set.of());

    public HomesteadArts {
        perks = Set.copyOf(perks);
    }

    public boolean has(String key) {
        return perks.contains(key);
    }

    public static String special(EquipmentDef def, HomesteadBonus.WornGear piece) {
        if (def == null
                || piece.affixes().isEmpty()
                || !Set.of("NECK", "CHARM").contains(def.slot())
                || !("EPIC".equals(piece.quality()) || "LEGENDARY".equals(piece.quality())))
            return "";
        // Existing persisted rolls are the source of truth. A reforge changes the imprint, a reload
        // never does.
        var first = piece.affixes().getFirst();
        int key = Math.floorMod(first.kind().hashCode() + first.bp(), 4);
        return ("NECK".equals(def.slot())
                        ? List.of("THUNDER", "HUNT", "VITAL", "SHELL")
                        : List.of("MOON", "RAIN", "BLOOM", "QUAKE"))
                .get(key);
    }

    public static HomesteadArts of(
            HomesteadContent c, EquipmentDef active, List<HomesteadBonus.WornGear> worn) {
        var p = new HashSet<String>();
        var counts = HomesteadBonus.setCounts(c, worn);
        for (var set : c.gearSets())
            for (var step : set.steps()) {
                if (counts.getOrDefault(set.code(), 0) >= step.pieces())
                    p.add(set.code() + "_" + step.pieces());
            }
        for (var piece : worn) {
            var def = c.gear(piece.code());
            String key = special(def, piece);
            if (!key.isEmpty()) p.add(key);
        }
        String branch = active == null || active.requireLevel() < 25 ? null : HomesteadArsenal.branch(active);
        if (active != null && "STAR_SABRE".equals(active.code())) branch = "STAR_SABRE";
        return new HomesteadArts(
                branch == null ? "" : branch, active == null ? 0 : active.requireLevel(), p);
    }
}
