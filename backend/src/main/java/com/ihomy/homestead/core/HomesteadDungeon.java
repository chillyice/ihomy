package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import java.util.ArrayList;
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

    /**
     * 一路十五波,每波 2~5 只怪(全部打死才进下一波):每星段 4 个普通波(2~4 只)+ 1 个头目波
     * (两只小怪 + 头目)。同一波内优先不重复,怪池不够时才会重复出现。
     */
    public static List<List<String>> waves(Region region, long seed) {
        var result = new ArrayList<List<String>>(15);
        for (int star = 0; star < 3; star++) {
            for (int i = 0; i < 4; i++) {
                long roll = HomesteadEngine.mix64(seed + star * 31L + i);
                int count = 2 + (int) Long.remainderUnsigned(roll, 3);
                var pool = new ArrayList<>(region.monsters());
                var wave = new ArrayList<String>(count);
                for (int k = 0; k < count && !pool.isEmpty(); k++) {
                    long draw = HomesteadEngine.mix64(seed + star * 53L + i * 7L + k);
                    wave.add(pool.remove((int) Long.remainderUnsigned(draw, pool.size())));
                }
                result.add(List.copyOf(wave));
            }
            var bossWave = new ArrayList<String>(4);
            var bossPool = new ArrayList<>(region.monsters());
            int minions = 2 + (int) Long.remainderUnsigned(HomesteadEngine.mix64(seed + star * 89L), 2);
            for (int k = 0; k < minions && !bossPool.isEmpty(); k++) {
                long draw = HomesteadEngine.mix64(seed + star * 97L + k);
                bossWave.add(bossPool.remove((int) Long.remainderUnsigned(draw, bossPool.size())));
            }
            bossWave.add(region.boss());
            result.add(List.copyOf(bossWave));
        }
        return List.copyOf(result);
    }
}
