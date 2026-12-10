package com.ihomy.homestead.content;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.core.HomesteadDungeon;
import com.ihomy.homestead.core.HomesteadTier;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Checks workshop ownership, material uses and progression across the work grid. */
final class HomesteadProductionRules {
    private HomesteadProductionRules() {}

    static void validate(HomesteadContent content) {
        Map<String, String> lines = content.skills().stream().filter(s -> "process".equals(s.group()))
                .collect(Collectors.toMap(SkillDef::code, SkillDef::line));
        Set<String> gatheringSkills = content.skills().stream().filter(s -> SkillDef.KIND_GATHER.equals(s.kind()))
                .map(SkillDef::code).collect(Collectors.toSet());
        if (lines.size() != 6 || !gatheringSkills.equals(new HashSet<>(lines.values()))) {
            throw new IllegalStateException("采集与加工必须逐线对应");
        }
        validateWorkshopLines(content, lines);
        validateDungeons(content);

        Set<String> raw = new HashSet<>();
        Set<String> prepared = new HashSet<>();
        Set<String> trophies = new HashSet<>();
        Set<String> household = new HashSet<>();
        Set<String> crafted = new HashSet<>();
        Set<String> used = new HashSet<>(Set.of(HomesteadConst.ITEM_REPAIR_STONE, HomesteadConst.RARE_SHARD_ITEM,
                HomesteadConst.REFINE_ITEM, HomesteadConst.ASCEND_ITEM, "FORGE_CHARM", QuestDef.TASK_CRYSTAL));
        // 保养件/加急券的用途在服务端(修具入口与服务加急),不进任何动作配方
        used.addAll(HomesteadConst.MAINTENANCE_CODES);
        used.addAll(HomesteadConst.RUSH_CODES);
        // 技能精华由工作副产物通道产出(不在 actions.rares 里),用途就是宝石主料,这里按白名单放行
        content.items().stream().filter(item -> item.code().startsWith(HomesteadConst.ESSENCE_PREFIX))
                .forEach(item -> used.add(item.code()));
        // 宝石:低阶喂高阶、素材进配方都算用途;四阶没有下游配方,同样按白名单放行(镶嵌是实例侧)
        for (GemDef gem : content.gems()) {
            used.add(gem.code());
            gem.craft().materials().forEach(material -> used.add(material.item()));
            gem.craft().gems().forEach(input -> used.add(input.code()));
        }

        for (ActionDef action : content.actions()) {
            if (action.inputs().isEmpty()) collect(raw, action.yields());
            if (lines.containsKey(action.skill())) collect(prepared, action.yields());
            if (!"SALVAGE".equals(action.skill())) collect(household, action.inputs());
            collect(used, action.inputs());
        }
        // 怪物独立成表:战利品口径不变,巡逻怪吃掉的弹药同样要算「有用途」
        for (ActionDef monster : content.monsters()) {
            collect(trophies, monster.yields());
            collect(used, monster.inputs());
        }
        for (String skill : List.of("COOKING", "BREWING", "ALCHEMY")) {
            var jobs = content.actionsOf(skill);
            long mixed = jobs.stream().filter(a -> contains(a.inputs(), raw) && contains(a.inputs(), prepared)).count();
            if (mixed * 3 < jobs.size()) throw new IllegalStateException("混用配方不足: " + skill);
        }

        for (ToolDef tool : content.tools()) {
            for (int i = 0; i < tool.steps().size(); i++) {
                var materials = tool.steps().get(i).materials();
                requireTier(content, tool.code(), materials, i + 1);
                if (i == 0 && materials.stream().anyMatch(m -> !raw.contains(m.item()))) {
                    throw new IllegalStateException("首阶工具需要纯原料: " + tool.code());
                }
                collect(used, materials);
            }
        }
        for (EquipmentDef gear : content.equipment()) {
            if (gear.craft() != null) {
                var materials = gear.craft().materials();
                requireTier(content, gear.code(), materials, HomesteadTier.of(gear.requireLevel()));
                if (!contains(materials, prepared)) {
                    throw new IllegalStateException("打造配方缺少工坊部件: " + gear.code());
                }
                collect(used, materials);
                collect(crafted, materials);
            }
            for (int i = 0; i < gear.steps().size(); i++) {
                var materials = gear.steps().get(i).materials();
                requireTier(content, gear.code(), materials, Math.min(9, i + 2));
                collect(used, materials);
            }
        }
        content.buildings().forEach(b -> b.steps().forEach(s -> collect(used, s.materials())));
        content.enhance().levels().forEach(s -> collect(used, s.materials()));
        content.regions().forEach(r -> collect(used, r.supplies()));
        for (ItemDef item : content.items()) {
            // 技能书不进任何配方,用途是「用掉一本学会一门主动技能」(见 HomesteadService.learnCombatSkill)
            if (!item.consumable() && item.serviceSkill() == null && !used.contains(item.code())
                    && !ItemDef.CAT_BOOK.equals(item.category())) {
                throw new IllegalStateException("缺少用途: " + item.code());
            }
            if (item.rareDrop() && !item.consumable() && !crafted.contains(item.code())) {
                throw new IllegalStateException("稀有物缺少使用或装备配方: " + item.code());
            }
        }
        HomesteadDungeon.all().forEach(r -> trophies.add(r.shard()));
        trophies.removeIf(code -> household.contains(code) && crafted.contains(code));
        if (!trophies.isEmpty()) throw new IllegalStateException("怪物素材缺少生活或装备配方: " + trophies);
    }

    private static void validateWorkshopLines(HomesteadContent content, Map<String, String> lines) {
        for (var line : lines.entrySet()) {
            for (int level : HomesteadTier.LEVELS) {
                Set<String> raw = new HashSet<>();
                content.actionsOf(line.getValue()).stream().filter(a -> a.level() == level && a.inputs().isEmpty())
                        .forEach(a -> collect(raw, a.yields()));
                var jobs = content.actionsOf(line.getKey()).stream().filter(a -> a.level() == level).toList();
                boolean hasChain = jobs.stream().filter(a -> !a.inputs().isEmpty())
                        .filter(base -> base.inputs().stream().allMatch(m -> raw.contains(m.item())))
                        .anyMatch(base -> jobs.stream().anyMatch(finish -> finish != base && finish.inputs().stream()
                                .anyMatch(m -> base.yields().getFirst().item().equals(m.item()))));
                if (!hasChain) throw new IllegalStateException("缺少本线初加工或成品: " + line.getKey() + " Lv." + level);
            }
        }
    }

    private static void validateDungeons(HomesteadContent content) {
        Set<String> bestiary = new HashSet<>();
        for (var dungeon : HomesteadDungeon.all()) {
            String shardCode = dungeon.shard();
            var boss = content.action(dungeon.boss());
            if (content.item(shardCode) == null || boss == null || boss.battle() == null
                    || !ActionDef.BATTLE_BOSS.equals(boss.battle().kind())
                    || boss.rares().stream().noneMatch(r -> shardCode.equals(r.item()))) {
                throw new IllegalStateException("副本首领或碎片缺失: " + dungeon.code());
            }
            Set<String> pool = new HashSet<>(dungeon.monsters());
            if (pool.size() != 4 || !pool.add(dungeon.boss())) {
                throw new IllegalStateException("副本怪物数量有误: " + dungeon.code());
            }
            for (String code : pool) {
                var action = content.monster(code);
                if (action == null || action.battle() == null
                        || action.yields().isEmpty() || action.rares().isEmpty() || !bestiary.add(code)) {
                    throw new IllegalStateException("副本怪物来源有误: " + code);
                }
            }
        }
        if (bestiary.size() != 45) throw new IllegalStateException("图鉴应有45只不同怪物");
    }

    private static void requireTier(HomesteadContent content, String owner, List<ActionDef.ItemAmount> materials, int maxTier) {
        for (var material : materials) {
            int tier = content.tierOfItem(material.item());
            if (tier < 1 || tier > maxTier) {
                throw new IllegalStateException(owner + " T" + maxTier + " 无法取得 " + material.item());
            }
        }
    }

    private static boolean contains(List<ActionDef.ItemAmount> rows, Set<String> codes) {
        return rows.stream().anyMatch(m -> codes.contains(m.item()));
    }

    private static void collect(Set<String> target, List<ActionDef.ItemAmount> rows) {
        rows.forEach(m -> target.add(m.item()));
    }
}
