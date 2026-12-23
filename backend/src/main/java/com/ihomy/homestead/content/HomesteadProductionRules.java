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
    private static final Map<String, Set<String>> MATERIAL_LINES = Map.of(
            "WOOD", Set.of("MAIN", "A", "B"), "STONE", Set.of("MAIN", "C", "D"),
            "RANCH", Set.of("MAIN", "E", "G"), "FORAGE", Set.of("MAIN", "F", "H"),
            "FISHING", Set.of("MAIN", "I", "J"), "FARM", Set.of("MAIN", "K", "L"));

    private static final List<String> MULTI_LINE_SKILLS = List.of("COOKING", "BREWING", "ALCHEMY");

    private HomesteadProductionRules() {}

    static void validate(HomesteadContent content) {
        // 灶台、酿坊和炼丹跨采集线用料，只有原六座工坊各自绑定一门采集技能。
        Map<String, String> lines = content.skills().stream()
                .filter(s -> "process".equals(s.group()) && !MULTI_LINE_SKILLS.contains(s.code()) && s.line() != null)
                .collect(Collectors.toMap(SkillDef::code, SkillDef::line));
        Set<String> gatheringSkills = content.skills().stream().filter(s -> SkillDef.KIND_GATHER.equals(s.kind()))
                .map(SkillDef::code).collect(Collectors.toSet());
        if (lines.size() != 6 || !gatheringSkills.equals(new HashSet<>(lines.values()))) {
            throw new IllegalStateException("采集与加工必须逐线对应");
        }
        validateWorkshopLines(content, lines);
        validateDungeons(content);
        validateProductionCatalog(content);

        Set<String> raw = new HashSet<>();
        Set<String> prepared = new HashSet<>();
        Set<String> trophies = new HashSet<>();
        Set<String> household = new HashSet<>();
        Set<String> crafted = new HashSet<>();
        Set<String> used = new HashSet<>(Set.of(HomesteadConst.ITEM_REPAIR_STONE, HomesteadConst.RARE_SHARD_ITEM,
                HomesteadConst.REFINE_ITEM, HomesteadConst.ASCEND_ITEM, "FORGE_CHARM", QuestDef.TASK_CRYSTAL));
        used.addAll(HomesteadStarRoutes.providedItemCodes());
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
        for (String skill : MULTI_LINE_SKILLS) {
            var jobs = content.actionsOf(skill).stream().filter(action -> content.production().action(action.code()) == null).toList();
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
                // 附素材版的工坊部件就是首料附素材原材；中间件退役后不再额外要求成品部件。
                if (!gear.code().endsWith("_ALT") && !contains(materials, prepared)) {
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
        // 奇境及航线图样在独立的制造目录，合并图的用料也要纳入用途和可达阶位校验。
        for (var pattern : content.crafting().blueprints()) {
            if (!HomesteadCrafting.WILD.equals(pattern.source()) && !HomesteadCrafting.RIVER.equals(pattern.source())) continue;
            requireTier(content, pattern.code(), pattern.materials(), HomesteadTier.of(pattern.level()));
            collect(used, pattern.materials());
            collect(crafted, pattern.materials());
        }
        for (ItemDef item : content.items()) {
            // 只保留旧存档映射的别名物品不再暴露给现行配方,不要求有现行用途。
            var replacement = content.production().replacementMaterial(item.code());
            if (replacement != null && !replacement.item().equals(item.code())) continue;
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

    /** Check the public work grid separately from persisted compatibility action aliases. */
    private static void validateProductionCatalog(HomesteadContent content) {
        var catalog = content.production();
        if (catalog.version() != 2 || catalog.gatheringJobs().size() != 108 || catalog.materials().size() != 162
                || catalog.foodChains().size() != HomesteadTier.LEVELS.size() * 12 || catalog.legacyFood().size() != 111) {
            throw new IllegalStateException("新版生产目录数量有误");
        }
        Set<String> allTargets = new HashSet<>();
        for (String skill : MATERIAL_LINES.keySet()) {
            for (int level : HomesteadTier.LEVELS) {
                List<HomesteadProductionCatalog.GatheringJob> jobs = catalog.gatheringJobs().stream()
                        .filter(job -> skill.equals(job.skill()) && job.level() == level).toList();
                if (!jobs.stream().map(job -> job.targets().size()).sorted().toList().equals(List.of(1, 2))) {
                    throw new IllegalStateException("采集工作需要定向主料和两种辅材: " + skill + " Lv." + level);
                }
                Set<String> lines = new HashSet<>();
                Set<String> materials = new HashSet<>();
                for (var job : jobs) {
                    for (var target : job.targets()) {
                        var material = catalog.material(target.item());
                        ActionDef action = content.action(target.action());
                        if (material == null || !skill.equals(material.skill()) || material.tier() != HomesteadTier.of(level)
                                || ("MAIN".equals(material.line()) != (job.targets().size() == 1))
                                || !lines.add(material.line()) || !allTargets.add(target.item()) || !materials.add(target.item())
                                || action == null || !skill.equals(action.skill()) || action.level() != level
                                || !action.inputs().isEmpty() || !action.rares().isEmpty() || action.byproduct() != null
                                || action.yields().size() != 1 || !action.yields().getFirst().ranged()
                                || !action.yields().getFirst().item().equals(target.item())
                                || !ItemDef.CAT_MATERIAL.equals(content.item(target.item()).category())) {
                            throw new IllegalStateException("采集产出与材料线不符: " + job.code() + " / " + target.item());
                        }
                    }
                }
                String zoneCode = "ZONE_" + skill + "_T" + HomesteadTier.of(level);
                var site = content.zone(zoneCode);
                var together = catalog.action("G2_" + skill + "_T" + HomesteadTier.of(level) + "_ALL");
                if (site == null || together == null || !catalog.gatherAll(together.code())
                        || !skill.equals(together.skill()) || together.level() != level || !site.name().equals(together.name())
                        || !together.inputs().isEmpty() || !together.rares().isEmpty() || together.byproduct() != null
                        || together.yields().size() != 3 || !together.yields().stream().allMatch(ActionDef.ItemAmount::ranged)
                        || !materials.equals(together.yields().stream().map(ActionDef.ItemAmount::item).collect(Collectors.toSet()))) {
                    throw new IllegalStateException("场景同采应包含本阶全部三种素材: " + zoneCode);
                }
                if (!MATERIAL_LINES.get(skill).equals(lines)) {
                    throw new IllegalStateException("辅材增益线跨阶变化: " + skill + " Lv." + level);
                }
            }
        }
        Map<String, Set<String>> purposes = new java.util.HashMap<>();
        for (var usage : catalog.usages()) {
            ActionDef action = catalog.action(usage.action());
            if (action == null || !content.item(action.yields().getFirst().item()).consumable()) {
                throw new IllegalStateException("材料用途没有对应的可消耗成品: " + usage.action());
            }
            for (var item : action.inputs()) {
                purposes.computeIfAbsent(item.item(), ignored -> new HashSet<>()).add(usage.purpose());
            }
        }
        for (var material : catalog.materials()) {
            if (purposes.getOrDefault(material.item(), Set.of()).size() < 3) {
                throw new IllegalStateException("材料缺少三种可重复用途: " + material.item());
            }
        }
        validateFoodChains(content, catalog);
    }

    private static void validateFoodChains(HomesteadContent content, HomesteadProductionCatalog catalog) {
        Set<String> outputItems = new HashSet<>();
        for (var chain : catalog.foodChains()) {
            String category = switch (chain.skill()) {
                case "COOKING" -> ItemDef.CAT_FOOD;
                case "BREWING" -> ItemDef.CAT_DRINK;
                default -> throw new IllegalStateException("食饮工坊有误: " + chain.skill());
            };
            if (chain.actions().size() != 2 + (chain.tier() - 1) / 3 || !outputItems.add(chain.item())) {
                throw new IllegalStateException("食饮成品工序数或编码有误: " + chain.item());
            }
            String previous = null;
            Set<String> outputs = new HashSet<>();
            for (String code : chain.actions()) {
                var action = catalog.action(code);
                if (action == null || !chain.skill().equals(action.skill()) || HomesteadTier.of(action.level()) != chain.tier()
                        || action.inputs().isEmpty() || action.yields().size() != 1
                        || (previous != null && !contains(action.inputs(), Set.of(previous)))
                        || !outputs.add(action.yields().getFirst().item())) {
                    throw new IllegalStateException("食饮工序无法串联: " + chain.item() + " / " + code);
                }
                previous = action.yields().getFirst().item();
            }
            if (!chain.item().equals(previous) || !category.equals(content.item(previous).category())
                    || !content.item(previous).carryable()) {
                throw new IllegalStateException("食饮末道工序不出对应的随身成品: " + chain.item());
            }
        }
        for (int tier = 1; tier <= HomesteadTier.LEVELS.size(); tier++) {
            int band = tier;
            var meals = catalog.foodChains().stream().filter(chain -> chain.tier() == band).toList();
            var effects = meals.stream().map(chain -> content.item(chain.item()).buff().kind()).collect(Collectors.toSet());
            if (meals.size() != 12 || meals.stream().filter(chain -> "COOKING".equals(chain.skill())).count() != 5
                    || !effects.containsAll(Set.of(EffectKind.HEAL, EffectKind.REGEN_HP, EffectKind.RESTORE_MP, EffectKind.REGEN_MP,
                    EffectKind.EFFICIENCY, EffectKind.GATHER_PROCESS, EffectKind.YIELD, EffectKind.SAVE,
                    EffectKind.SPEED, EffectKind.XP, EffectKind.RARE))) {
                throw new IllegalStateException("食饮缺少同阶用途: " + tier);
            }
        }
        Set<String> legacyCodes = new HashSet<>();
        for (var entry : catalog.legacyFood()) {
            var old = content.action(entry.legacyAction());
            var chain = catalog.foodChain(entry.recipe());
            if (chain == null || !legacyCodes.add(entry.legacyAction())
                    || !entry.station().equals(chain.skill()) || entry.tier() != chain.tier()
                    || entry.step() < 1 || entry.step() > chain.actions().size()
                    || !chain.actions().get(entry.step() - 1).equals(entry.action())) {
                throw new IllegalStateException("旧食品工作缺少有效映射: " + entry.legacyAction());
            }
            if (old == null) {
                // 附素材旧工序已退役，只保留 legacyFood 映射供旧存档清理。
                if (!entry.legacyAction().contains("_ALT_")) {
                    throw new IllegalStateException("旧食品工作缺少有效映射: " + entry.legacyAction());
                }
                continue;
            }
            if (!entry.legacySkill().equals(old.skill())) {
                throw new IllegalStateException("旧食品工作缺少有效映射: " + entry.legacyAction());
            }
        }
        for (String skill : List.of("FISHERY", "DAIRY", "MILL")) {
            var old = content.actionsOf(skill);
            if (old.size() != 28 || old.stream().anyMatch(action -> !legacyCodes.contains(action.code()))) {
                throw new IllegalStateException("旧食品工坊未完整映射: " + skill);
            }
        }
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
