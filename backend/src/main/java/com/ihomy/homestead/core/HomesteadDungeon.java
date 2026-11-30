package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.SkillDef;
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
    /** Average unbuffed gathering at the entrance band, in copper/hour. */
    public static double gatheringRate(HomesteadContent content, Region region) {
        return content.actions().stream().filter(a -> a.level() == region.level()
                        && SkillDef.KIND_GATHER.equals(content.skill(a.skill()).kind()))
                .mapToDouble(a -> a.yields().stream().mapToLong(d -> d.qty() * content.item(d.item()).sellPrice()).sum()
                        * 3600.0 / a.seconds()).average().orElseThrow();
    }

    public static List<EquipmentDef> equipmentPool(HomesteadContent content, Region region) {
        return content.equipment().stream()
                .filter(g -> g.power() > 0 && HomesteadTier.equipmentBand(g.requireLevel()) == region.tier()).toList();
    }
    /** Travel occupies game time even when an overlevelled character wins in one swing. */
    public static long travelMs(HomesteadContent content, Region region, List<String> route, boolean fullRun) {
        double coins = 0;
        long time = 0;
        for (String target : route) {
            var fight = content.action(target);
            time += fight.baseMs();
            for (var drop : fight.yields()) coins += 1.5 * content.item(drop.item()).sellPrice();
            for (var rare : fight.rares()) {
                double chance = rare.chancePpm() / 1_000_000.0;
                long pity = HomesteadEngine.hardPity(rare, fight.baseMs());
                if (pity > 0 && chance > 0 && chance < 1)
                    chance /= -Math.expm1(pity * Math.log1p(-chance));
                coins += rare.qty() * chance * content.item(rare.item()).sellPrice();
            }
            if (fullRun && region.boss().equals(target))
                coins += content.item(region.skill() + "_SHARD_" + region.tier()).sellPrice();
        }
        if (fullRun && route.size() == 15) {
            coins += region.tier() * region.tier() * 5L;
            for (String target : region.monsters()) coins += content.item(content.action(target).yields().getFirst().item()).sellPrice();
            // Include the dismantle value of an equipment drop, using the most valuable eligible blueprint.
            String bestQuality = content.rarities().getLast().code();
            long equipmentValue = equipmentPool(content, region).stream()
                    .mapToLong(g -> HomesteadLoot.dismantle(content, g.code(), bestQuality).stream()
                            .mapToLong(d -> d.qty() * content.item(d.item()).sellPrice()).sum())
                    .max().orElse(0);
            coins += equipmentValue * (region.tier()==1 ? .05 : region.tier()==4 ? .10 : .15);
        }
        return Math.max(time, (long)Math.ceil(coins * 3_600_000 / Math.max(1,1.5 * gatheringRate(content,region))));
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
