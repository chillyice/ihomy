package com.ihomy.homestead.core;

import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.BattleDifficulty;
import java.util.ArrayList;
import java.util.List;

/** 地图只引用怪物码、防御与掉落表,不再绑定任何生活技能。 */
public final class HomesteadDungeon {
    private HomesteadDungeon() {}

    /**
     * 一张战斗地图。普通区域一轮十波(前九波 2~5 只小怪、第十波首领)按轮收 15*tier²;
     * 深处沿用地区排名，门票、敌人强度和奖励单独计算。
     * shard 是首领必掉的碎片码,由内容显式给出,不再按技能拼。
     */
    public record Region(String code, String name, String nameEn, int tier, int rank,
                         List<String> monsters, String boss, String shard, int toughBp, boolean deep) {
        public Region {
            monsters = monsters == null ? List.of() : List.copyOf(monsters);
        }

        public int entryFee() { return 15 * tier * tier * (deep ? 3 : 1); }
        public boolean contains(String target) { return monsters.contains(target) || boss.equals(target); }
        public int difficultyBp(int factorBp) { return (int) ((long) toughBp * factorBp / 10000); }
    }

    /** 地图编码沿用 HUNT/WARD/EXORCISE_阶 的历史命名(只是地名),这三个词不再对应技能。 */
    private static Region region(String legacy, int tier, String name, String en, String... monsters) {
        int rank = tier + List.of("HUNT", "WARD", "EXORCISE").indexOf(legacy);
        String code = legacy + "_" + tier;
        return new Region(code, name, en, tier, rank, List.of(monsters),
                legacy + "_BOSS_" + tier, legacy + "_SHARD_" + tier, 10000, false);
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
    ).stream().sorted(java.util.Comparator.comparingInt(Region::rank)).toList();

    // 新属性体系的装备成长约 25 倍,深处血线/伤害要跟得上,否则低档深处被一回合推平。
    private static final int FIRST_DEPTH_BP = 48_000;
    private static final int LAST_DEPTH_BP = 1_500_000;
    private static final List<Region> DEEP = REGIONS.stream().map(HomesteadDungeon::deepen).toList();

    private static Region deepen(Region base) {
        int step = base.rank() - 1;
        // 高阶蓝本和配件有更高的强化收益，深处按九档逐渐拉开；外图沿用各自的怪物强度。
        int toughBp = FIRST_DEPTH_BP + (LAST_DEPTH_BP - FIRST_DEPTH_BP) * step * step * step / (8 * 8 * 8);
        return new Region(base.code() + "_DEEP", base.name() + "·深处", base.nameEn() + " Depths",
                base.tier(), base.rank(), base.monsters(), base.boss(), base.shard(), toughBp, true);
    }

    public static long waveXp(ActionDef lead, int count) {
        return lead.xp() * (10 + 6L * (count - 1)) / 10;
    }

    public static long routeXp(Region region, BattleDifficulty difficulty, long waveXp) {
        long base = region.deep() ? waveXp * 3 / 2 : waveXp;
        return base * difficulty.xpBp() / 10000;
    }

    /** 打完十波才退本轮门票。退票不吃难度或装备倍率。 */
    public static long clearCoins(Region region, BattleDifficulty difficulty) {
        return region.entryFee() + clearReward(region, difficulty);
    }

    /** 战报只记净奖励，避免把返还的门票算成收益。 */
    public static long clearReward(Region region, BattleDifficulty difficulty) {
        return region.tier() * region.tier() * (region.deep() ? 15L : 5L) * difficulty.coinBp() / 10000;
    }

    public static List<Region> all() { return REGIONS; }
    public static List<Region> deep() { return DEEP; }
    public static Region get(String code) {
        for (Region region : REGIONS) if (region.code().equals(code)) return region;
        for (Region region : DEEP) if (region.code().equals(code)) return region;
        return null;
    }
    /** 掉落池:本档全部带战斗属性的蓝本(含旧版同档备选),与 source 无关 */
    public static List<EquipmentDef> equipmentPool(HomesteadContent content, Region region) {
        return content.equipment().stream()
                .filter(g -> g.hasStats() && HomesteadTier.dropBand(g.requireLevel()) == region.tier()).toList();
    }

    /** 一阶地图第一波只安排本区最初两种对手。深处和后续地图仍按原规则抽取。 */
    private static boolean openingPair(Region region, int waveIndex) {
        return waveIndex == 0 && !region.deep() && region.tier() == 1;
    }

    /** 外图进阶区域的三波增援。原始名单仍负责掉落、经验和书，首领与深处不变。 */
    public static int formationSize(Region region, int waveIndex, int originals) {
        if (region == null || region.deep() || region.rank() < 4 || originals < 2) return originals;
        return switch (waveIndex) {
            case 2 -> 6;
            case 5 -> 7;
            case 8 -> 9;
            default -> originals;
        };
    }

    public static int groupScaleBp(Region region, int waveIndex, int count) {
        if (count <= 1) return 10000;
        return openingPair(region, waveIndex) ? 7400 : 30000 / (count + 1);
    }

    /** 前三图首波的双怪夹击逐图减轻保护，伤害依次为 24%、48%、72%，再叠加所选难度。 */
    public static int groupAttackBp(Region region, int waveIndex, int gradeBp) {
        return openingPair(region, waveIndex) ? gradeBp * (24 * region.rank()) / 100 : gradeBp;
    }

    /**
     * 一轮十波:前九波每波 2~5 只本区小怪(同一波优先不重复,波与波之间可重复),
     * 第十波首领独自压阵。种子固定即可复算。
     */
    public static List<List<String>> waves(Region region, long seed) {
        var result = new ArrayList<List<String>>(10);
        int normalWaves = 9;
        for (int i = 0; i < normalWaves; i++) {
            if (openingPair(region, i)) {
                result.add(region.monsters().subList(0, 2));
                continue;
            }
            long roll = HomesteadEngine.mix64(seed + i * 31L);
            int count = 2 + (int) Long.remainderUnsigned(roll, 4);
            var pool = new ArrayList<>(region.monsters());
            var wave = new ArrayList<String>(count);
            for (int k = 0; k < count; k++) {
                if (pool.isEmpty()) pool.addAll(region.monsters());
                long draw = HomesteadEngine.mix64(seed + i * 53L + k * 7L);
                wave.add(pool.remove((int) Long.remainderUnsigned(draw, pool.size())));
            }
            result.add(List.copyOf(wave));
        }
        result.add(List.of(region.boss()));
        return List.copyOf(result);
    }
}
