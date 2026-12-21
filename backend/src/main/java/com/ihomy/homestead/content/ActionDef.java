package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 动作条目(content/homestead/actions.json)。
 * inputs 为空即采集(可无限挂);加工/战斗/精炼动作材料耗尽会自动停。
 * <p>
 * 稀有掉落用 {@code rares[]}(最多 3 条,单条旧字段 rare 仍兼容):
 * 每条只登记物品编码与数量,掉率由物品的 {@code expected_hours} 按动作裸耗时反算成 ppm(计划 §7.2);
 * 显式 {@code chancePpm}/{@code chanceBp} 仅用于旧内容与单测。
 * <p>
 * byproduct 是加工动作的副产物(25% 概率多出一份上一档材料);battle 是战斗动作的敌人战力档。
 * require_building 不为空时,还要对应场地达到 require_building_level 级才能开工。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ActionDef(
        @JsonProperty("code") String code,
        @JsonProperty("skill") String skill,
        @JsonProperty("name") String name,
        @JsonProperty("name_en") String nameEn,
        @JsonProperty("level") int level,
        @JsonProperty("seconds") int seconds,
        @JsonProperty("xp") long xp,
        @JsonProperty("inputs") List<ItemAmount> inputs,
        @JsonProperty("yields") List<ItemAmount> yields,
        @JsonProperty("rare") RareDrop rare,
        @JsonProperty("rares") List<RareDrop> rareList,
        @JsonProperty("byproduct") ItemAmount byproduct,
        @JsonProperty("battle") BattleDef battle,
        @JsonProperty("require_building") String requireBuilding,
        @JsonProperty("require_building_level") Integer requireBuildingLevel) {

    public ActionDef {
        inputs = inputs == null ? List.of() : List.copyOf(inputs);
        yields = yields == null ? List.of() : List.copyOf(yields);
        rareList = rareList == null ? List.of() : List.copyOf(rareList);
        requireBuildingLevel = requireBuildingLevel == null ? 0 : requireBuildingLevel;
    }

    /** 兼容旧字段:单条 rare + 新 rares 合并(最多 3 条) */
    public List<RareDrop> rares() {
        if (rareList.isEmpty()) {
            return rare == null ? List.of() : List.of(rare);
        }
        if (rare == null) {
            return rareList;
        }
        List<RareDrop> merged = new ArrayList<>(rareList.size() + 1);
        merged.add(rare);
        merged.addAll(rareList);
        return List.copyOf(merged);
    }

    /** 是否加工类(需要材料) */
    public boolean consumesMaterials() {
        return !inputs.isEmpty();
    }

    /** 一次动作的基础毫秒数 */
    public long baseMs() {
        return seconds * 1000L;
    }

    /** 是否被场地锁着(需要对应建筑到指定等级) */
    public boolean needsBuilding() {
        return requireBuilding != null && !requireBuilding.isBlank();
    }

    /**
     * 物品数量。{@code qty_max} 缺省表示固定产量;
     * 给了上限且大于 qty 时,引擎在 [qty, qty_max] 内均匀掷点(采集区间,见计划「产量分层」)。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ItemAmount(
            @JsonProperty("item") String item,
            @JsonProperty("qty") long qty,
            @JsonProperty("qty_max") Long qtyMax) {

        public ItemAmount {
            if (qtyMax != null && qtyMax < qty) {
                throw new IllegalArgumentException("qty_max < qty: " + item);
            }
        }

        /** 固定数量(绝大多数场合) */
        public static ItemAmount of(String item, long qty) {
            return new ItemAmount(item, qty, null);
        }

        /** 区间上限;固定产量时等于 qty */
        public long maxQty() {
            return qtyMax == null ? qty : qtyMax;
        }

        public boolean ranged() {
            return qtyMax != null && qtyMax > qty;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RareDrop(
            @JsonProperty("item") String item,
            @JsonProperty("qty") long qty,
            @JsonProperty("chanceBp") Integer chanceBp,
            @JsonProperty("chancePpm") Integer chancePpm,
            @JsonProperty("expectedHours") Double expectedHours) {

        public RareDrop {
            chanceBp = chanceBp == null ? 0 : chanceBp;
            chancePpm = chancePpm == null ? 0 : chancePpm;
            expectedHours = expectedHours == null ? 0.0 : expectedHours;
        }
    }

    /** 战斗档位:普通/精英/首领,决定修具石掉落(计划 §9.4) */
    public static final String BATTLE_NORMAL = "NORMAL";
    public static final String BATTLE_ELITE = "ELITE";
    public static final String BATTLE_BOSS = "BOSS";

    public record Defense(@JsonProperty("dodge_bp") int dodgeBp, @JsonProperty("resist_bp") int resistBp) {
        public Defense {
            if (dodgeBp < 0 || dodgeBp > 9000 || resistBp < -9000 || resistBp > 9000) {
                throw new IllegalArgumentException("Monster defense outside its combat range");
            }
        }
    }

    /** tempo 为普攻间隔，每单位 200ms，与武器的间隔单位一致。 */
    public record MonsterStats(int hp, int mp, int attack, int tempo, int accuracy, int crit) {
        public MonsterStats {
            if (hp < 1 || mp < 0 || attack < 1 || tempo < 1 || tempo > 50
                    || accuracy < 1 || accuracy > 10000 || crit < 0 || crit > 10000) {
                throw new IllegalArgumentException("Invalid monster attributes");
            }
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BattleDef(@JsonProperty("stats") MonsterStats stats,
                            @JsonProperty("kind") String kind,
                            @JsonProperty("name") String name,
                            @JsonProperty("name_en") String nameEn,
                            @JsonProperty("weak") List<AttackType> weak,
                            @JsonProperty("tough") List<AttackType> tough,
                            @JsonProperty("dodge") AttackType.Group dodge,
                            @JsonProperty("move") AttackType move,
                            @JsonProperty("defenses") Map<AttackType, Defense> defenses) {

        /** 参考战力取平均有效生命与预期普攻秒伤的几何平均，不参与判定。 */
        public int power() {
            double taken = defenses.values().stream().mapToDouble(d ->
                    (1 - d.dodgeBp() / 10000.0) * (1 - d.resistBp() / 10000.0)).average().orElseThrow();
            double dps = stats.attack() * 5.0 / stats.tempo() * (stats.accuracy() / 10000.0)
                    * (1 + stats.crit() / 20000.0);
            return (int) Math.round(3 * Math.sqrt(stats.hp() * dps / taken));
        }

        public BattleDef {
            java.util.Objects.requireNonNull(stats, "Missing monster attributes: " + name);
            defenses = Map.copyOf(defenses);
            if (!defenses.keySet().equals(Set.of(AttackType.values()))) {
                throw new IllegalArgumentException("Missing attack defenses: " + name);
            }
            weak = List.copyOf(weak);
            tough = List.copyOf(tough);
            if (name == null || name.isBlank() || nameEn == null || nameEn.isBlank() || dodge == null || move == null
                    || weak.size() != 2 || tough.size() != 2
                    || java.util.stream.Stream.concat(weak.stream(), tough.stream()).distinct().count() != 4) {
                throw new IllegalArgumentException("Incomplete monster profile: " + name);
            }
            kind = kind == null || kind.isBlank() ? BATTLE_NORMAL : kind;
        }
    }
}
