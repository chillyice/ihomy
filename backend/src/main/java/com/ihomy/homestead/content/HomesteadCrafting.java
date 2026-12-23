package com.ihomy.homestead.content;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.core.HomesteadTier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Workwear and discovered patterns layered over the legacy equipment definitions. */
public final class HomesteadCrafting {
    public static final String BASIC = "BASIC";
    public static final String CRAFT = "CRAFT";
    public static final String MERGE = "MERGE";
    public static final String RIVER = "RIVER";
    public static final String TRAIL = "TRAIL";
    public static final String WILD = "WILD";
    private static final List<Integer> WORKWEAR_TIERS = List.of(1, 4, 7, 9);
    private static final Set<String> GATHERING = Set.of("WOOD", "FORAGE", "FISHING", "STONE", "RANCH", "FARM");
    private static final Set<String> WORKSHOPS = Set.of("CRAFT", "SMITH", "SEWING");

    public record File(int version, List<Workwear> workwear, List<TrailSeries> trail) {}

    public record Workwear(String skill, String slot, String workshop, String name, String nameEn,
                           String base, List<String> lines) {}

    public record TrailSeries(String skill, String slot, String workshop, int tier, List<String> process,
                              String joinLine, TrailPiece a, TrailPiece b, TrailPiece pair,
                              CombatStat patrolStat, int patrolBp, int harvestBp) {}

    public record TrailPiece(String name, String nameEn, String desc, String descEn, Map<String, Integer> stats,
                             String effect, int bp) {}

    public record Blueprint(String code, String type, String output, String name, String nameEn, String workshop,
                            int level, String source, List<String> inputs,
                            List<ActionDef.ItemAmount> materials, long coins) {}

    public record Stance(Map<String, Integer> stats, List<EquipmentDef.EffectDef> effects, Map<String, String> selections) {
        public Stance {
            selections = selections == null ? Map.of() : Map.copyOf(selections);
        }
    }

    public record Spec(int version, int tier, Map<String, String> selections, Map<String, Integer> stats,
                       List<EquipmentDef.EffectDef> effects, List<ActionDef.ItemAmount> materials,
                       String stance, Map<String, Stance> stances) {
        public Spec {
            selections = Map.copyOf(selections);
            stats = Map.copyOf(stats);
            effects = List.copyOf(effects);
            materials = List.copyOf(materials);
            stances = stances == null ? Map.of() : Map.copyOf(stances);
        }

        public Map<String, Integer> activeStats() {
            return stance == null || !stances.containsKey(stance) ? stats : stances.get(stance).stats();
        }

        public List<EquipmentDef.EffectDef> activeEffects() {
            return stance == null || !stances.containsKey(stance) ? effects : stances.get(stance).effects();
        }

        public Spec withStance(String selected) {
            return new Spec(version, tier, selections, stats, effects, materials, selected, stances);
        }
    }

    private final int version;
    private final HomesteadProductionCatalog production;
    private final Map<String, EquipmentDef> gear;
    private final Map<String, Blueprint> patterns;
    private final Map<String, Blueprint> patternByOutput;
    private final Map<String, Workwear> workwear;
    private final Map<String, TrailSeries> trail;
    private final Map<String, TrailSeries> wild;
    private record IngredientReplacement(String item, int qty) {}

    private final Map<String, IngredientReplacement> retiredIngredients;

    public HomesteadCrafting(File file, HomesteadProductionCatalog production,
                             Map<String, EquipmentDef> legacy, List<ActionDef> actions, HomesteadWildCatalog wilds) {
        this.version = file.version();
        this.production = production;
        var frames = new LinkedHashMap<String, EquipmentDef>();
        var book = new LinkedHashMap<String, Blueprint>();
        var work = new LinkedHashMap<String, Workwear>();
        if (version <= 0) throw new IllegalStateException("homestead crafting version");
        for (Workwear line : file.workwear()) {
            if (!WORKSHOPS.contains(line.workshop()) || work.put(line.skill(), line) != null) {
                throw new IllegalStateException("homestead workwear " + line.skill());
            }
            for (int tier : WORKWEAR_TIERS) {
                EquipmentDef frame = buildWorkwear(line, tier, "WORK_" + line.skill() + "_" + tier,
                        line.name() + " · " + tier, line.nameEn() + " · " + tier);
                register(frames, book, frame, CRAFT, BASIC, List.of(), frame.craft());
            }
        }
        EquipmentDef sword = legacy.get("HONED_SLASH");
        if (sword == null || !sword.craftable()) throw new IllegalStateException("homestead crafting sword template");
        EquipmentDef open = cloneAs(sword, "BLADE_OPEN", "开锋刀", "Keen Edge", CRAFT, "SMITH", sword.craft());
        EquipmentDef guard = cloneAs(sword, "BLADE_GUARD", "护手刀", "Guard Blade", CRAFT, "SMITH", sword.craft());
        register(frames, book, open, CRAFT, "BATTLE", List.of(), open.craft());
        register(frames, book, guard, CRAFT, "EXPEDITION", List.of(), guard.craft());
        registerMerge(frames, book, open, "BLADE_FOLD", "折锋刀", "Folding Blade", "BATTLE_CHALLENGE", guard);

        Workwear fishing = work.get("FISHING");
        EquipmentDef reel = buildWorkwear(fishing, 4, "REEL_FAST", "收线护腕", "Quick Reel Bracer", "WRIST");
        EquipmentDef water = buildWorkwear(fishing, 4, "WATER_GUARD", "耐水护腕", "Waterguard Bracer", "WRIST");
        register(frames, book, reel, CRAFT, "QUEST", List.of(), reel.craft());
        register(frames, book, water, CRAFT, "EXPEDITION", List.of(), water.craft());
        registerMerge(frames, book, reel, "WATER_WRAP", "水泽护腕", "Marsh Bracer", "SURVEY", water);
        var series = new LinkedHashMap<String, TrailSeries>();
        for (var entry : file.trail()) {
            if (!work.containsKey(entry.skill()) || !WORKSHOPS.contains(entry.workshop())
                    || entry.tier() < 1 || entry.tier() + 2 > HomesteadTier.LEVELS.size()
                    || series.put(entry.skill(), entry) != null || entry.patrolStat().unit() != CombatStat.Unit.BP
                    || entry.patrolBp() <= 0 || entry.harvestBp() <= 0) {
                throw new IllegalStateException("homestead trail gear " + entry.skill());
            }
            registerTrail(frames, book, entry);
        }
        this.trail = Map.copyOf(series);
        var journeys = new LinkedHashMap<String, TrailSeries>();
        for (int region = 0; region < wilds.series().size(); region++) {
            var line = wilds.series().get(region);
            var base = line.base();
            if (!work.containsKey(base.skill()) || !WORKSHOPS.contains(base.workshop())
                    || !WORKSHOPS.contains(line.bossWorkshop()) || base.patrolStat().unit() != CombatStat.Unit.BP
                    || base.patrolBp() <= 0 || base.harvestBp() <= 0 || journeys.put(base.skill(), base) != null) {
                throw new IllegalStateException("homestead wild gear " + line.style());
            }
            registerWild(frames, book, wilds, region);
        }
        this.wild = Map.copyOf(journeys);
        for (var discipline : RiverDiscipline.values()) registerRiver(frames, book, discipline);
        var bracer = legacy.get("TASK_BRACER");
        book.put("BP_TASK_BRACER", new Blueprint("BP_TASK_BRACER", CRAFT, bracer.code(), bracer.name(), bracer.nameEn(),
                bracer.craftSkill(), bracer.requireLevel(), "TASK_BRACER", List.of(), bracer.craft().materials(), bracer.craft().coins()));
        for (EquipmentDef old : legacy.values()) {
            if (!HomesteadConst.SOURCE_DROP.equals(old.source())) continue;
            String workshop = equipmentWorkshop(old);
            int tier = HomesteadTier.of(old.requireLevel());
            var cost = baseCost(workshop, tier);
            String code = old.code().equals("ALL_THINGS_FLOW_PENDANT") ? "R_FLOW_PENDANT" : "R_" + old.code();
            List<ActionDef.ItemAmount> dismantle = List.of(ActionDef.ItemAmount.of(cost.materials().getFirst().item(), 1));
            EquipmentDef copy = new EquipmentDef(code, old.slot(), activeSkill(old.skill()), workshop, old.requireLevel(), CRAFT,
                    old.attackType(), old.school(), activeSkill(old.line()), null, old.stats(), null, old.name(), old.nameEn(),
                    old.desc(), old.descEn(), old.effects(), cost, dismantle, List.of());
            register(frames, book, copy, CRAFT, "REWARD:" + old.code(), List.of(), cost);
        }
        Set<String> overlap = new java.util.HashSet<>(legacy.keySet());
        overlap.retainAll(frames.keySet());
        if (!overlap.isEmpty()) throw new IllegalStateException("homestead crafting duplicate gear " + overlap);
        this.gear = java.util.Collections.unmodifiableMap(frames);
        this.patterns = java.util.Collections.unmodifiableMap(book);
        var outputs = new LinkedHashMap<String, Blueprint>();
        book.values().forEach(b -> outputs.put(b.output(), b));
        this.patternByOutput = Map.copyOf(outputs);
        this.workwear = Map.copyOf(work);
        this.retiredIngredients = retiredIngredients(production, actions);
    }

    private static Map<String, IngredientReplacement> retiredIngredients(HomesteadProductionCatalog production,
                                                                        List<ActionDef> actions) {
        Map<String, IngredientReplacement> replacements = new LinkedHashMap<>();
        Map<String, ActionDef> byCode = new LinkedHashMap<>();
        for (ActionDef action : actions) byCode.put(action.code(), action);
        // 星辉碎屑仍由探险和宝箱产出。
        Set<String> retainedRare = new java.util.HashSet<>(Set.of("STAR_SHARD"));
        for (ActionDef action : production.visibleActions(actions)) {
            for (var rare : action.rares()) retainedRare.add(rare.item());
        }
        for (var discovery : production.claimableDiscoveries().values()) retainedRare.add(discovery.item());
        for (var link : production.legacyFood()) {
            ActionDef action = production.action(link.action());
            if (action == null || action.yields().isEmpty()) continue;
            String output = action.yields().getFirst().item();
            for (String item : link.outputs()) replacements.putIfAbsent(item, new IngredientReplacement(output, 1));
            ActionDef original = byCode.get(link.legacyAction());
            if (original != null) replaceLostRare(replacements, retainedRare, original, output);
        }
        for (ActionDef action : actions) {
            if (production.action(action.code()) != null
                    || !"COOKING".equals(action.skill()) && !"BREWING".equals(action.skill())) continue;
            int tier = HomesteadTier.of(action.level());
            production.foodChains().stream().filter(chain -> chain.tier() == tier && chain.skill().equals(action.skill()))
                    .findFirst().ifPresent(chain -> {
                        for (var yield : action.yields()) {
                            replacements.putIfAbsent(yield.item(), new IngredientReplacement(chain.item(), 1));
                        }
                        replaceLostRare(replacements, retainedRare, action, chain.item());
                    });
        }
        return Map.copyOf(replacements);
    }

    private static void replaceLostRare(Map<String, IngredientReplacement> replacements, Set<String> retainedRare,
                                        ActionDef action, String output) {
        for (var rare : action.rares()) {
            if (!retainedRare.contains(rare.item())) replacements.putIfAbsent(rare.item(), new IngredientReplacement(output, 3));
        }
    }

    /**
     * 旧物品按材料等值改名：木盆并入木桶；附素材中间件退役后按原工序折算回收成对应原材。
     * 倍率 = ceil(旧工序消耗原材 / 旧中间件产出)，与配方替换口径一致。
     */
    private static final Map<String, IngredientReplacement> RENAMED_INGREDIENTS = Map.ofEntries(
            Map.entry("WOODEN_BASIN", new IngredientReplacement("WOODEN_BUCKET", 1)),
            Map.entry("JUTE_CLOTH", new IngredientReplacement("JUTE", 4)),
            Map.entry("KOZO_SILK", new IngredientReplacement("KOZO_BARK", 3)),
            Map.entry("SISAL_CLOTH", new IngredientReplacement("SISAL", 3)),
            Map.entry("DRAGON_BROCADE", new IngredientReplacement("DRAGON_BEARD", 3)),
            Map.entry("QINGMA_SILK", new IngredientReplacement("QINGMA", 3)),
            Map.entry("SPIDER_GAUZE", new IngredientReplacement("SPIDER_SILK", 3)),
            Map.entry("ICE_SATIN", new IngredientReplacement("ICE_SILK", 3)),
            Map.entry("HEAVEN_DAMASK", new IngredientReplacement("NINE_HEAVEN_SILK", 3)),
            Map.entry("JUJUBE_STRIP", new IngredientReplacement("JUJUBE_WOOD", 2)),
            Map.entry("CYPRESS_ROD", new IngredientReplacement("CYPRESS_WOOD", 2)),
            Map.entry("NANMU_BEAM", new IngredientReplacement("NANMU_WOOD", 2)),
            Map.entry("GINKGO_BOARD", new IngredientReplacement("GINKGO_WOOD", 2)),
            Map.entry("LINDEN_BOARD", new IngredientReplacement("BASSWOOD", 2)),
            Map.entry("SANDAL_DOWEL", new IngredientReplacement("SANDALWOOD", 2)),
            Map.entry("GOLDEN_NANMU_BOARD", new IngredientReplacement("GOLDEN_NANMU", 2)),
            Map.entry("PURPLE_SANDAL_BLANK", new IngredientReplacement("PURPLE_SANDAL", 2)),
            Map.entry("GRAPHITE_SAND", new IngredientReplacement("GRAPHITE", 2)),
            Map.entry("DOLOMITE_OIL", new IngredientReplacement("DOLOMITE", 2)),
            Map.entry("OPAL_PASTE", new IngredientReplacement("OPAL", 2)),
            Map.entry("FLUORITE_STEEL", new IngredientReplacement("FLUORITE", 2)),
            Map.entry("TOURMALINE_IRON", new IngredientReplacement("TOURMALINE", 2)),
            Map.entry("OBSIDIAN_IRON", new IngredientReplacement("OBSIDIAN", 2)),
            Map.entry("FROST_CORE", new IngredientReplacement("FROST_JADE", 2)),
            Map.entry("PRIMORDIAL_HEAVEN", new IngredientReplacement("PRIMORDIAL_STONE", 2)),
            Map.entry("CRUCIAN_PASTE", new IngredientReplacement("CRUCIAN", 3)),
            Map.entry("MANDARIN_FILLET", new IngredientReplacement("MANDARIN_FISH", 3)),
            Map.entry("BLACK_CARP_SAUCE", new IngredientReplacement("BLACK_CARP", 3)),
            Map.entry("COD_DRIED", new IngredientReplacement("COD", 3)),
            Map.entry("BUTTERFLIED_SEA_BASS", new IngredientReplacement("SEA_BASS", 3)),
            Map.entry("CURED_TUNA", new IngredientReplacement("TUNA", 3)),
            Map.entry("SAILFISH_FLAKES", new IngredientReplacement("SAILFISH", 3)),
            Map.entry("SPIRIT_EEL_ROE", new IngredientReplacement("SPIRIT_EEL", 3)),
            Map.entry("SHEEP_FAT_GHEE", new IngredientReplacement("SHEEP_TAIL_FAT", 1)),
            Map.entry("ROE_MILK_CURD", new IngredientReplacement("ROE_MILK", 1)),
            Map.entry("REINDEER_CHEESE", new IngredientReplacement("REINDEER_MILK", 1)),
            Map.entry("ALPACA_CHEESE", new IngredientReplacement("ALPACA_MILK", 1)),
            Map.entry("CAMEL_GHEE", new IngredientReplacement("CAMEL_FAT", 1)),
            Map.entry("DEER_MARROW_CURD", new IngredientReplacement("DEER_MARROW", 1)),
            Map.entry("MINK_MILK_SKIN", new IngredientReplacement("MINK_MILK", 1)),
            Map.entry("PHOENIX_MARROW_MILK", new IngredientReplacement("PHOENIX_MARROW", 1)),
            Map.entry("OAT_FLOUR", new IngredientReplacement("OAT", 3)),
            Map.entry("SORGHUM_FLOUR", new IngredientReplacement("SORGHUM", 3)),
            Map.entry("JOB_EARS_GRITS", new IngredientReplacement("JOB_EARS", 3)),
            Map.entry("GORGON_FLOUR", new IngredientReplacement("GORGON_NUT", 3)),
            Map.entry("GLUTINOUS_FLOUR", new IngredientReplacement("GLUTINOUS_RICE", 3)),
            Map.entry("PROSO_OIL", new IngredientReplacement("PROSO_MILLET", 3)),
            Map.entry("BLOOD_RICE_PASTE", new IngredientReplacement("BLOOD_RICE", 3)),
            Map.entry("SPIRIT_RICE_FLOUR", new IngredientReplacement("SPIRIT_RICE", 3)));
    private static final Set<String> REMOVED_ITEMS = Set.of(
            "DAIRY_MILK_INCENSE", "MILL_WIND_WHISTLE", "FISHERY_SALT_JAR",
            "DAIRY_RARE_PRIMER", "FISHERY_RARE_PRIMER", "MILL_RARE_PRIMER",
            "ESSENCE_DAIRY", "ESSENCE_FISHERY", "ESSENCE_MILL");

    public boolean retiredItem(String code) {
        if (code == null) return false;
        var material = production.replacementMaterial(code);
        return REMOVED_ITEMS.contains(code) || RENAMED_INGREDIENTS.containsKey(code) || retiredIngredients.containsKey(code)
                || material != null && !material.item().equals(code);
    }

    /** 旧存档里被改名/折算的物品每 1 件应换成的目标物品与数量；非折算物品返回 null。 */
    public ActionDef.ItemAmount renamedStock(String code) {
        IngredientReplacement renamed = RENAMED_INGREDIENTS.get(code);
        return renamed == null ? null : ActionDef.ItemAmount.of(renamed.item(), renamed.qty());
    }

    public ActionDef.ItemAmount replacementIngredient(ActionDef.ItemAmount original) {
        IngredientReplacement renamed = RENAMED_INGREDIENTS.get(original.item());
        if (renamed != null) return ActionDef.ItemAmount.of(renamed.item(), original.qty() * renamed.qty());
        IngredientReplacement replacement = retiredIngredients.get(original.item());
        if (replacement != null) return ActionDef.ItemAmount.of(replacement.item(), original.qty() * replacement.qty());
        var source = production.replacementMaterial(original.item());
        return source == null ? original : ActionDef.ItemAmount.of(source.item(), original.qty());
    }

    public Map<String, Long> ingredientCosts(Map<String, Long> inventory, List<ActionDef.ItemAmount> inputs, int units) {
        Map<String, Long> costs = new LinkedHashMap<>();
        for (var input : inputs) {
            var need = replacementIngredient(input);
            costs.merge(need.item(), need.qty() * units, Long::sum);
        }
        return costs;
    }

    private void register(Map<String, EquipmentDef> frames, Map<String, Blueprint> book, EquipmentDef frame,
                          String type, String source, List<String> inputs, EquipmentDef.EquipmentStep cost) {
        String code = "BP_" + frame.code();
        var blueprint = new Blueprint(code, type, frame.code(), frame.name(), frame.nameEn(), frame.craftSkill(),
                frame.requireLevel(), source, inputs, cost.materials(), cost.coins());
        if (frame.code().length() > 24 || frames.put(frame.code(), frame) != null || book.put(code, blueprint) != null) {
            throw new IllegalStateException("homestead crafting duplicate or too long " + code);
        }
    }

    private void registerMerge(Map<String, EquipmentDef> frames, Map<String, Blueprint> book, EquipmentDef a,
                               String code, String name, String nameEn, String source, EquipmentDef b) {
        var merged = cloneAs(a, code, name, nameEn, MERGE, a.craftSkill(), null);
        int tier = HomesteadTier.of(a.requireLevel());
        String material = materialAt(tier, "F", null);
        register(frames, book, merged, MERGE, source, List.of(a.code(), b.code()),
                new EquipmentDef.EquipmentStep(10L * tier, List.of(ActionDef.ItemAmount.of(material, 1))));
    }

    /** 三章对应出行用品、开工用品和保养用品，合并沿用指定实例与预留校验。 */
    private void registerRiver(Map<String, EquipmentDef> frames, Map<String, Blueprint> book, RiverDiscipline d) {
        String workshop = switch (d) {
            case REEDS, STARS -> "CRAFT";
            case LOOM, HERON -> "SEWING";
            case KILN, BELL -> "SMITH";
        };
        String slot = switch (d) {
            case REEDS, BELL -> "WRIST";
            case LOOM, HERON -> "WAIST";
            case KILN -> "RING";
            case STARS -> "NECK";
        };
        var base = baseCost(workshop, d.tier);
        var materials = new ArrayList<>(base.materials());
        materials.add(ActionDef.ItemAmount.of(d.material(), 1));
        var cost = new EquipmentDef.EquipmentStep(base.coins(), List.copyOf(materials));
        var gear = new EquipmentDef(d.gear(), slot, d.gather, workshop, HomesteadTier.LEVELS.get(d.tier - 1),
                CRAFT, null, EquipmentDef.SCHOOL_COMMON, d.gather, null, Map.of(), null, d.gearName, d.gearNameEn,
                "百工渡航线委托图样，需用" + d.materialName + "制作。",
                "A ferry commission pattern made with " + d.materialNameEn + ".",
                List.of(new EquipmentDef.EffectDef(d.effect, d.gather, d.bp, 0)),
                cost, List.of(ActionDef.ItemAmount.of(materials.getFirst().item(), 1)), List.of());
        register(frames, book, gear, CRAFT, RIVER, List.of(), cost);
    }

    private void registerTrail(Map<String, EquipmentDef> frames, Map<String, Blueprint> book, TrailSeries line) {
        String prefix = "TRAIL_" + line.skill() + "_";
        var pieces = List.of(line.a(), line.b(), line.pair());
        var parts = List.of("A", "B", "PAIR");
        var supplies = List.of("FIELD", "WORK", "CARE");
        for (int i = 0; i < pieces.size(); i++) {
            var piece = pieces.get(i);
            int tier = line.tier() + i;
            String supply = "P2_" + line.skill() + "_T" + tier + "_" + supplies.get(i) + "_ITEM";
            if (production.deliveryGroup(supply) == null) {
                throw new IllegalStateException("homestead trail gear " + prefix + parts.get(i));
            }
            registerPiece(frames, book, line, piece, prefix + parts.get(i), TRAIL, tier, line.slot(),
                    line.workshop(), supply, i == 2 ? List.of(prefix + "A", prefix + "B") : List.of());
        }
    }

    /** 每张图的两件岔路原件可配对；首领遗物单独制作，精英遗物留给合并。 */
    private void registerWild(Map<String, EquipmentDef> frames, Map<String, Blueprint> book,
                              HomesteadWildCatalog wilds, int region) {
        var line = wilds.series().get(region);
        var base = line.base();
        int start = region * 4;
        var pieces = List.of(base.a(), base.b(), line.boss(), base.pair());
        var sources = List.of(0, 1, 3, 2);
        var originals = List.of("WILD_GEAR_" + start, "WILD_GEAR_" + (start + 1));
        for (int i = 0; i < pieces.size(); i++) {
            String drop = wilds.enemy(start + sources.get(i)).yields().getFirst().item();
            registerPiece(frames, book, base, pieces.get(i), "WILD_GEAR_" + (start + i), WILD, base.tier(),
                    i == 2 ? line.bossSlot() : base.slot(), i == 2 ? line.bossWorkshop() : base.workshop(),
                    drop, i == 3 ? originals : List.of());
        }
    }

    private void registerPiece(Map<String, EquipmentDef> frames, Map<String, Blueprint> book, TrailSeries line,
                               TrailPiece piece, String code, String source, int tier, String slot, String workshop,
                               String special, List<String> inputs) {
        if (piece.stats().isEmpty()
                || piece.stats().entrySet().stream().anyMatch(e -> CombatStat.of(e.getKey()) == null || e.getValue() <= 0)
                || !Set.of(EffectKind.SPEED, EffectKind.YIELD, EffectKind.RARE, EffectKind.EFFICIENCY, EffectKind.XP)
                .contains(piece.effect()) || piece.bp() <= 0) {
            throw new IllegalStateException("homestead equipment " + code);
        }
        boolean merge = !inputs.isEmpty();
        String type = merge ? MERGE : CRAFT;
        var base = baseCost(workshop, tier);
        var materials = new ArrayList<ActionDef.ItemAmount>();
        if (merge) materials.add(ActionDef.ItemAmount.of(materialAt(tier, line.joinLine(), line.skill()), 2L * tier * tier));
        else materials.addAll(base.materials());
        materials.add(ActionDef.ItemAmount.of(special, 1));
        var cost = new EquipmentDef.EquipmentStep(base.coins(), materials);
        var gear = new EquipmentDef(code, slot, line.skill(), workshop, HomesteadTier.LEVELS.get(tier - 1),
                type, null, EquipmentDef.SCHOOL_COMMON, line.skill(), null, piece.stats(), null,
                piece.name(), piece.nameEn(), piece.desc(), piece.descEn(),
                List.of(new EquipmentDef.EffectDef(piece.effect(), line.skill(), piece.bp(), 0)),
                merge ? null : cost, List.of(ActionDef.ItemAmount.of(materials.getFirst().item(), 1)), List.of());
        register(frames, book, gear, type, source, inputs, cost);
    }

    private TrailSeries trailSeries(EquipmentDef gear) {
        // 旧版山行束衣也叫 TRAIL_TUNIC，只认本次图样的来源。
        Blueprint blueprint = gear == null ? null : blueprintFor(gear.code());
        if (blueprint != null && WILD.equals(blueprint.source())) return wild.get(gear.line());
        return blueprint != null && TRAIL.equals(blueprint.source()) ? trail.get(gear.line()) : null;
    }

    private EquipmentDef buildWorkwear(Workwear line, int tier, String code, String name, String nameEn) {
        return buildWorkwear(line, tier, code, name, nameEn, line.slot());
    }

    private EquipmentDef buildWorkwear(Workwear line, int tier, String code, String name, String nameEn, String slot) {
        var cost = baseCost(line.workshop(), tier);
        return new EquipmentDef(code, slot, line.skill(), line.workshop(), HomesteadTier.LEVELS.get(tier - 1),
                CRAFT, null, EquipmentDef.SCHOOL_COMMON, line.skill(), null, Map.of(), null, name, nameEn,
                "用于专注一门工作的装备。", "Gear dedicated to a single profession.",
                List.of(new EquipmentDef.EffectDef(line.base(), line.skill(), 150 + tier * 20, 0)),
                cost, List.of(ActionDef.ItemAmount.of(cost.materials().getFirst().item(), 1)), List.of());
    }

    private EquipmentDef.EquipmentStep baseCost(String workshop, int tier) {
        String first = switch (workshop) {
            case "SMITH" -> materialAt(tier, "MAIN", "STONE");
            case "SEWING" -> materialAt(tier, "F", null);
            default -> materialAt(tier, "MAIN", "WOOD");
        };
        String second = materialAt(tier, workshop.equals("SEWING") ? "E" : "F", null);
        return new EquipmentDef.EquipmentStep(15L * tier * tier,
                List.of(ActionDef.ItemAmount.of(first, 3L * tier * tier), ActionDef.ItemAmount.of(second, 2L * tier * tier)));
    }

    private String materialAt(int tier, String line, String skill) {
        return production.materials().stream()
                .filter(m -> m.tier() == tier && line.equals(m.line()) && (skill == null || skill.equals(m.skill())))
                .findFirst().orElseThrow(() -> new IllegalStateException("homestead crafting material " + line + " T" + tier))
                .item();
    }

    private static EquipmentDef cloneAs(EquipmentDef base, String code, String name, String nameEn, String source,
                                        String workshop, EquipmentDef.EquipmentStep cost) {
        return new EquipmentDef(code, base.slot(), base.skill(), workshop, base.requireLevel(), source,
                base.attackType(), base.school(), base.line(), null, base.stats(), null, name, nameEn,
                base.desc(), base.descEn(), base.effects(), cost, base.dismantle(), base.steps());
    }

    public static String equipmentWorkshop(EquipmentDef gear) {
        if (WORKSHOPS.contains(gear.craftSkill() == null ? "" : gear.craftSkill())) return gear.craftSkill();
        if ("WEAPON".equals(gear.slot())) return gear.attackType() == AttackType.FIRE ? "SEWING" : "SMITH";
        return switch (gear.slot()) {
            case "HEAD", "BODY", "HANDS", "FEET", "CLOAK", "WAIST" -> "SEWING";
            case "WRIST", "CHARM" -> "CRAFT";
            default -> "SMITH";
        };
    }

    public static String toolWorkshop(ToolDef tool) {
        return WORKSHOPS.contains(tool.craftSkill() == null ? "" : tool.craftSkill()) ? tool.craftSkill() : "SMITH";
    }

    private static String activeSkill(String skill) {
        return switch (skill == null ? "" : skill) {
            case "FISHERY", "DAIRY", "MILL" -> "COOKING";
            case "CONVERT" -> "TRADE";
            case "SALVAGE" -> "ENHANCE";
            default -> skill;
        };
    }

    public List<EquipmentDef> gear() { return List.copyOf(gear.values()); }

    public EquipmentDef gear(String code) { return code == null ? null : gear.get(code); }

    public List<Blueprint> blueprints() { return List.copyOf(patterns.values()); }

    public Blueprint blueprint(String code) { return code == null ? null : patterns.get(code); }

    public Blueprint blueprintFor(String code) { return code == null ? null : patternByOutput.get(code); }

    /** 单件只有两条辅料线；同线可选较低阶的原料。巡山、奇境保留采集和战斗两种用途。 */
    public Map<String, List<HomesteadProductionCatalog.Material>> options(EquipmentDef gear, ToolDef tool, int tier) {
        if (gear != null && HomesteadConst.SOURCE_TASK.equals(gear.source())) return Map.of();
        String skill = activeSkill(gear == null ? tool.skill() : gear.line());
        String workshop = gear == null ? toolWorkshop(tool) : equipmentWorkshop(gear);
        List<String> lines = switch (workshop) {
            case "SMITH" -> List.of("C", "D");
            case "SEWING" -> List.of("E", "F");
            default -> List.of("A", "B");
        };
        if (skill != null && workwear.containsKey(skill)) lines = workwear.get(skill).lines();
        if (tool != null && GATHERING.contains(skill)) {
            lines = production.materials().stream().filter(m -> m.tier() == tier && skill.equals(m.skill())
                    && !"MAIN".equals(m.line())).map(HomesteadProductionCatalog.Material::line).toList();
        }
        String signature = signatureLine(gear);
        if (signature != null) {
            String alternative = switch (signature) {
                case "A" -> "FISHING".equals(skill) ? "H" : "C";
                case "C" -> "A";
                default -> "A";
            };
            lines = List.of(signature, alternative);
        }
        var choices = new LinkedHashMap<String, List<HomesteadProductionCatalog.Material>>();
        TrailSeries series = trailSeries(gear);
        if (series == null) {
            choices.put("structure", available(lines, tier));
            choices.put("process", List.of());
        } else {
            // 同系两件原件分摊两条战斗线，合并时各自的选料随姿态保留。
            int part = gear.code().endsWith("_B") ? 1 : 0;
            if (gear.code().startsWith("WILD_GEAR_")) {
                part = Integer.parseInt(gear.code().substring("WILD_GEAR_".length())) % 4;
            }
            String battle = series.process().get(part % series.process().size());
            String life = lines.get(1 - part % 2);
            if (life.equals(battle)) life = lines.get(part % 2);
            choices.put("structure", available(List.of(life), tier));
            choices.put("process", available(List.of(battle), tier));
        }
        return choices;
    }

    private List<HomesteadProductionCatalog.Material> available(List<String> lines, int tier) {
        return production.materials().stream().filter(m -> m.tier() <= tier && lines.contains(m.line())).toList();
    }

    public Spec resolve(EquipmentDef gear, ToolDef tool, int tier, Map<String, String> requested) {
        Map<String, List<HomesteadProductionCatalog.Material>> options = options(gear, tool, tier);
        var stats = new LinkedHashMap<String, Integer>();
        var effects = new ArrayList<EquipmentDef.EffectDef>();
        var materials = new ArrayList<ActionDef.ItemAmount>();
        var choices = new LinkedHashMap<>(requested);
        String signature = signatureLine(gear);
        if (signature != null && choices.isEmpty()) choices.put("structure", materialAt(tier, signature, null));
        if (choices.size() > 1) {
            throw new IllegalArgumentException("每件只能选一种辅材");
        }
        for (var entry : choices.entrySet()) {
            var material = production.material(entry.getValue());
            if (material == null || !options.getOrDefault(entry.getKey(), List.of()).contains(material)) {
                throw new IllegalArgumentException("该材料不适用于这个工位");
            }
            materials.add(ActionDef.ItemAmount.of(material.item(), 1));
            // 巡山与奇境装备的结构辅材强化采集，工艺辅材强化战斗。所有阶都只能二选一。
            String skill = gear == null ? tool.skill() : gear.line();
            if (trailSeries(gear) != null && "process".equals(entry.getKey())) skill = null;
            int weight = "structure".equals(entry.getKey()) ? 100 : 60;
            int value = (TIER_BUDGET.get(tier - 1) + 2 * TIER_BUDGET.get(material.tier() - 1)) / 3 * weight / 100;
            boolean split = tier >= 7 && material.tier() >= 7;
            String main = stat(material.line(), skill, false);
            if ("WATER_GUARD".equals(gear == null ? null : gear.code()) && "H".equals(material.line())) {
                main = EffectKind.WEAR_GUARD;
                value *= 10;
            }
            String side = split ? stat(material.line(), skill, true) : main;
            int secondary = main.equals(side) ? 0 : value / 4;
            String target = workTarget(skill, material.line(), tier);
            add(stats, effects, target, main, secondary == 0 ? value : value * 3 / 4);
            if (secondary > 0) add(stats, effects, target, side, secondary);
        }
        return new Spec(version, tier, choices, stats, effects, materials, null, Map.of());
    }

    /** 固定耗材与可替换辅料分开冻结在工单中。首项本体、主材、加工件和稀有掉落均不能被换掉。 */
    public record Plan(List<ActionDef.ItemAmount> fixed, Spec spec, String currentMaterial, boolean doubled, boolean same) {
        public List<ActionDef.ItemAmount> ingredients() {
            if (spec == null || spec.materials().isEmpty()) return fixed;
            var combined = new LinkedHashMap<String, Long>();
            fixed.forEach(m -> combined.merge(m.item(), m.qty(), Long::sum));
            spec.materials().forEach(m -> combined.merge(m.item(), m.qty(), Long::sum));
            return combined.entrySet().stream().map(m -> ActionDef.ItemAmount.of(m.getKey(), m.getValue())).toList();
        }
    }

    public Plan plan(EquipmentDef gear, ToolDef tool, int tier, Map<String, String> requested, Spec current, boolean replace) {
        if (replace && tool == null) throw new IllegalArgumentException("只有工具可以换料");
        var raw = tool != null ? tool.nextStep(tier - 1).materials() : gear.craft().materials();
        if (gear != null && gear.code().endsWith("_ALT")) {
            if (!requested.isEmpty()) throw new IllegalArgumentException("旧材质图样请按原配方打造");
            return new Plan(raw, null, "", false, false);
        }
        String previous = current == null ? "" : current.selections().getOrDefault("structure",
                current.selections().getOrDefault("process", ""));
        var old = production.material(previous);
        Map<String, String> choices = requested;
        if (tool != null && requested.isEmpty()) {
            var allowed = options(null, tool, tier).get("structure");
            String line = old == null ? "" : old.line();
            var defaults = allowed.stream().filter(m -> m.tier() == tier).toList();
            var material = defaults.stream().filter(m -> m.line().equals(line)).findFirst().orElse(defaults.getFirst());
            choices = Map.of("structure", material.item());
        }
        var result = resolve(gear, tool, tier, choices);
        if (result.selections().isEmpty()) return new Plan(raw, result, previous, false, false);
        var selected = production.material(result.materials().getFirst().item());
        boolean same = current != null && previous.equals(selected.item()) && current.selections().size() == 1;
        boolean doubled = replace || (old != null && !old.line().equals(selected.line()));
        var fixed = new ArrayList<>(raw);
        if (tool != null && GATHERING.contains(tool.skill())) {
            // 旧采集工具把低一阶甚至其他工种的辅石、木料放在首项，统一采用本阶段本工种主产物。
            fixed.set(0, ActionDef.ItemAmount.of(materialAt(tier, "MAIN", tool.skill()), raw.getFirst().qty()));
        }
        long amount = tool == null ? tier : 2L * tier;
        for (int i = 1; i < fixed.size(); i++) {
            var ingredient = fixed.get(i);
            var material = production.material(ingredient.item());
            if (material == null || "MAIN".equals(material.line())) continue;
            amount = fixed.remove(i).qty();
            break;
        }
        var inputs = List.of(ActionDef.ItemAmount.of(selected.item(), doubled ? 2 * amount : amount));
        var spec = new Spec(result.version(), tier, result.selections(), result.stats(), result.effects(), inputs, null, Map.of());
        return new Plan(List.copyOf(fixed), spec, previous, doubled, same);
    }

    private static final List<Integer> TIER_BUDGET = List.of(100, 130, 160, 200, 240, 280, 320, 360, 400);

    public boolean optionalMaterial(EquipmentDef gear) {
        return gear != null && signatureLine(gear) == null && !gear.code().endsWith("_ALT")
                && !HomesteadConst.SOURCE_TASK.equals(gear.source());
    }

    private static String signatureLine(EquipmentDef gear) {
        if (gear == null) return null;
        return switch (gear.code()) {
            case "BLADE_OPEN", "REEL_FAST" -> "A";
            case "BLADE_GUARD" -> "C";
            case "WATER_GUARD" -> "H";
            default -> null;
        };
    }

    public Spec merge(EquipmentDef product, Spec first, Spec second) {
        TrailSeries series = trailSeries(product);
        if (series != null) {
            // 姿态的固有加成与输入实例当时的选料分别保存，日后改配方不追溯存档。
            var stats = new LinkedHashMap<>(first.activeStats());
            stats.merge(series.patrolStat().name(), series.patrolBp(), Integer::sum);
            var effects = new ArrayList<>(second.activeEffects());
            effects.add(new EquipmentDef.EffectDef(series.b().effect(), series.skill(), series.harvestBp(), 0));
            return new Spec(version, HomesteadTier.of(product.requireLevel()), Map.of(), Map.of(), List.of(), List.of(),
                    "PATROL", Map.of("PATROL", new Stance(Map.copyOf(stats), first.activeEffects(), first.selections()),
                            "HARVEST", new Stance(second.activeStats(), List.copyOf(effects), second.selections())));
        }
        String fast = "BLADE_FOLD".equals(product.code()) ? "FAST" : "REEL";
        String guard = "BLADE_FOLD".equals(product.code()) ? "PIERCE" : "GUARD";
        return new Spec(version, HomesteadTier.of(product.requireLevel()), Map.of(), Map.of(), List.of(), List.of(),
                fast, Map.of(fast, new Stance(first.activeStats(), first.activeEffects(), first.selections()),
                        guard, new Stance(second.activeStats(), second.activeEffects(), second.selections())));
    }

    private static String workTarget(String skill, String line, int tier) {
        if ("COOKING".equals(skill) || "BREWING".equals(skill)) {
            String phase = switch (line) {
                case "A" -> "PREP";
                case "F" -> tier < 4 ? "FINISH" : tier >= 7 && skill.equals("BREWING") ? "MATURE" : "MIX";
                default -> null;
            };
            if (phase != null) return skill + "_" + phase;
        }
        return skill;
    }

    public static String workTarget(ActionDef action) {
        if (action == null || action.code() == null) return null;
        if (!action.code().startsWith("P2_FOOD_") && !action.code().startsWith("P2_DRINK_")) return null;
        for (String phase : List.of("PREP", "MIX", "MATURE", "FINISH")) {
            if (action.code().contains("_" + phase)) return action.skill() + "_" + phase;
        }
        return null;
    }

    public static boolean matchesRetiredStage(String skill, String stage) {
        if (skill == null || stage == null) return false;
        return switch (skill) {
            case "FISHERY" -> stage.equals("COOKING_PREP");
            case "DAIRY" -> stage.equals("COOKING_MIX") || stage.equals("BREWING_MIX");
            case "MILL" -> stage.equals("COOKING_PREP") || stage.equals("BREWING_PREP");
            default -> false;
        };
    }

    private static void add(Map<String, Integer> stats, List<EquipmentDef.EffectDef> effects,
                            String skill, String kind, int value) {
        if (skill == null) {
            stats.merge(kind, value, Math::max);
            return;
        }
        for (int i = 0; i < effects.size(); i++) {
            var old = effects.get(i);
            if (old.kind().equals(kind) && old.target().equals(skill)) {
                if (old.bp() < value) effects.set(i, new EquipmentDef.EffectDef(kind, skill, value, 0));
                return;
            }
        }
        effects.add(new EquipmentDef.EffectDef(kind, skill, value, 0));
    }

    private String stat(String line, String skill, boolean secondary) {
        if (skill != null) {
            boolean gathering = GATHERING.contains(skill);
            String primary = switch (line) {
                case "A", "C" -> EffectKind.SPEED;
                case "B", "D", "G", "J" -> gathering ? EffectKind.YIELD : EffectKind.SAVE;
                case "I", "K" -> gathering ? EffectKind.SPEED : EffectKind.SAVE;
                case "H" -> gathering ? EffectKind.RARE : EffectKind.XP;
                case "L" -> "TRADE".equals(skill) ? EffectKind.SELL_BONUS : EffectKind.XP;
                default -> gathering ? EffectKind.XP : EffectKind.SAVE;
            };
            if (!secondary) return primary;
            return EffectKind.XP.equals(primary) ? EffectKind.SPEED : EffectKind.XP;
        }
        return switch (line) {
            case "A" -> secondary ? "CDR" : "ATK_SPEED";
            case "B" -> secondary ? "CRIT_DMG" : "SKILL_DMG";
            case "C" -> secondary ? "ACCURACY" : "PIERCE";
            case "D" -> secondary ? "TENACITY" : "BLOCK";
            case "E" -> secondary ? "CRIT_RESIST" : "TENACITY";
            case "F" -> secondary ? "ATK_SPEED" : "ACCURACY";
            case "G" -> secondary ? "TENACITY" : "HEAL_BONUS";
            case "H" -> secondary ? "MP_COST" : "CDR";
            case "I" -> secondary ? "BLOCK" : "CRIT_RESIST";
            case "J" -> secondary ? "CDR" : "MP_COST";
            case "K" -> secondary ? "HEAL_BONUS" : "LIFESTEAL";
            case "L" -> secondary ? "COIN_BONUS" : "XP_BONUS";
            default -> throw new IllegalArgumentException("未知的工艺线 " + line);
        };
    }
}
