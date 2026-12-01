package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Monster codes reference the same actions, defenses and loot tables as combat work. */
public final class HomesteadDungeon {
    private HomesteadDungeon() {}
    public record Region(String code, String name, String nameEn, String skill, int tier, int level,
                         List<String> monsters, String boss) {
        public int entryFee() { return 15 * tier * tier; }
        public boolean contains(String target) { return monsters.contains(target) || boss.equals(target); }
    }

    private static Region region(String skill, int tier, String name, String en, String... monsters) {
        return new Region(skill + "_" + tier, name, en, skill, tier, tier == 1 ? 1 : tier == 4 ? 37 : 75,
                List.of(monsters), skill + "_BOSS_" + tier);
    }
    private static final List<Region> REGIONS = List.of(
        region("HUNT",1,"青篱猎径","Hedgerow trail","HUNT_RABBIT","SHOOT_PHEASANT","TRACK_DEER","FIGHT_WOLF"),
        region("HUNT",4,"断崖虎涧","Tiger ravine","HUNT_BEAR","AMBUSH_TIGER","PIERCE_CLOUD","CHASE_LEOPARD"),
        region("HUNT",7,"蛟眠泽","Sleeping dragon marsh","BIND_JIAO","SLAY_DRAGON","BEAST_KING","HUNT_RITE"),
        region("WARD",1,"漏月粮仓","Moonlit granary","NIGHT_PATROL","GUARD_GRANARY","FIGHT_MOUNTAIN_SPIRIT","CALM_NIGHT_CRY"),
        region("WARD",4,"长灯古祠","Lantern shrine","GUARD_VILLAGE_GATE","GUARD_ANCESTRAL_HALL","ETERNAL_LAMP","FIGHT_YAKSHA"),
        region("WARD",7,"无明城","City of night","WARD_HOUSE","ETERNAL_LIGHT","WARD_RITE","TEN_THOUSAND_LIGHTS"),
        region("EXORCISE",1,"灰井旧宅","Ashwell house","CLEAN_HOUSE","DRIVE_FRIGHT","BREAK_CURSE","CAPTURE_DEMON"),
        region("EXORCISE",4,"雾渡鬼市","Mist ferry market","CALM_SOUL","FERRY_GHOST","SEAL_NINE_NETHER","SLAY_PHANTOM"),
        region("EXORCISE",7,"九幽镜宫","Nether mirror palace","SEAL_DEMON","PURGE_EVIL","TAIYI_CLEANSE","LUOTIAN_RITE")
    );
    public static List<Region> all() { return REGIONS; }
    public static Region get(String code) {
        return REGIONS.stream().filter(r -> r.code().equals(code)).findFirst().orElse(null);
    }
    public static List<EquipmentDef> equipmentPool(HomesteadContent content, Region region) {
        return content.equipment().stream()
                .filter(g -> g.power() > 0 && HomesteadTier.dropBand(g.requireLevel()) == region.tier()).toList();
    }

    public static List<String> waves(Region region, long seed) {
        var result = new ArrayList<String>(15);
        for (int star = 0; star < 3; star++) {
            var ordinary = new ArrayList<>(region.monsters());
            for (int i = 3; i > 0; i--) {
                long draw = HomesteadEngine.mix64(seed + star * 13L + i);
                Collections.swap(ordinary, i, (int) Long.remainderUnsigned(draw, i + 1));
            }
            result.addAll(ordinary);
            result.add(region.boss());
        }
        return List.copyOf(result);
    }
}
