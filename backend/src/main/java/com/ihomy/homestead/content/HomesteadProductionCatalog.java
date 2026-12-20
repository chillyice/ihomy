package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.core.HomesteadPace;
import com.ihomy.homestead.core.HomesteadTier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Versioned production definitions. Existing item and action codes remain readable from the legacy content. */
public final class HomesteadProductionCatalog {
    public static final String FILE = "production-v2.json";
    public static final int DISCOVERY_POINTS_PER_ACTION = 10_000;

    private final int version;
    private final List<Material> materials;
    private final List<GatheringJob> gatheringJobs;
    private final List<ItemDef> items;
    private final List<ActionDef> baseActions;
    private final List<ActionDef> actions;
    private final List<FoodChain> foodChains;
    private final List<LegacyFood> legacyFood;
    private final Map<String, String> legacyGather;
    private final Map<String, String> workAliases;
    private final List<Usage> usages;
    private final Map<String, List<Discovery>> discoveries;
    private final Map<String, Material> byItem;
    private final Map<String, Material> byLegacyItem;
    private final Map<String, GatheringJob> byJob;
    private final Map<String, ActionDef> byAction;
    private final Map<String, FoodChain> byFood;
    private final Map<String, DeliveryGroup> deliveries;
    private final Map<String, FieldSupply> fieldSupplies;
    private final Map<String, Discovery> claimableDiscoveries;

    @JsonCreator
    public HomesteadProductionCatalog(
            @JsonProperty("version") int version,
            @JsonProperty("materials") List<Material> materials,
            @JsonProperty("gatheringJobs") List<GatheringJob> gatheringJobs,
            @JsonProperty("items") List<ItemDef> items,
            @JsonProperty("actions") List<ActionDef> actions,
            @JsonProperty("foodChains") List<FoodChain> foodChains,
            @JsonProperty("legacyFood") List<LegacyFood> legacyFood,
            @JsonProperty("legacyGather") Map<String, String> legacyGather,
            @JsonProperty("legacyStation") Map<String, String> legacyStation,
            @JsonProperty("usages") List<Usage> usages,
            @JsonProperty("discoveries") Map<String, List<Discovery>> discoveries) {
        this.version = version;
        this.materials = List.copyOf(materials);
        this.gatheringJobs = List.copyOf(gatheringJobs);
        this.items = List.copyOf(items);
        this.baseActions = List.copyOf(actions);
        this.actions = actions.stream().map(HomesteadPace::timed).toList();
        this.foodChains = List.copyOf(foodChains);
        this.legacyFood = List.copyOf(legacyFood);
        this.legacyGather = Map.copyOf(legacyGather);
        Map<String, String> aliases = new LinkedHashMap<>(legacyGather);
        aliases.putAll(legacyStation);
        legacyFood.forEach(row -> aliases.put(row.legacyAction(), row.action()));
        this.workAliases = Map.copyOf(aliases);
        this.usages = List.copyOf(usages);
        this.discoveries = discoveries.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
        this.byItem = index(materials, Material::item);
        this.byLegacyItem = index(materials, Material::legacyItem);
        this.byJob = index(gatheringJobs, GatheringJob::code);
        this.byAction = index(this.actions, ActionDef::code);
        this.byFood = index(foodChains, FoodChain::item);
        Map<DeliveryBand, List<String>> alternatives = new LinkedHashMap<>();
        for (Usage usage : usages) {
            ActionDef recipe = byAction.get(usage.action());
            DeliveryBand band = new DeliveryBand(usage.purpose(), HomesteadTier.of(recipe.level()));
            alternatives.computeIfAbsent(band, ignored -> new ArrayList<>()).add(recipe.yields().getFirst().item());
        }
        Map<String, DeliveryGroup> deliveryIndex = new LinkedHashMap<>();
        alternatives.forEach((band, codes) -> {
            DeliveryGroup group = new DeliveryGroup(band.purpose(), band.tier(), List.copyOf(codes));
            for (String item : codes) deliveryIndex.put(item, group);
        });
        this.deliveries = Map.copyOf(deliveryIndex);
        Map<String, FieldSupply> kits = new LinkedHashMap<>();
        for (Usage usage : usages) {
            if (!"FIELD_SUPPLY".equals(usage.purpose())) continue;
            ActionDef recipe = byAction.get(usage.action());
            Material main = byItem.get(recipe.inputs().getFirst().item());
            String eventKind = switch (main.skill()) {
                case "WOOD", "FORAGE" -> "SCOUT";
                case "STONE", "FARM" -> "TRAP";
                case "RANCH", "FISHING" -> "FIGHT";
                default -> throw new IllegalStateException("缺少行囊补给的事件类型: " + main.skill());
            };
            String item = recipe.yields().getFirst().item();
            kits.put(item, new FieldSupply(item, eventKind, Math.min(18, main.tier() * 2)));
        }
        this.fieldSupplies = Map.copyOf(kits);
        Map<String, Discovery> rewards = new LinkedHashMap<>();
        this.discoveries.forEach((action, entries) -> entries.forEach(reward -> {
            Discovery previous = rewards.putIfAbsent(discoveryKey(action, reward.item()), reward);
            if (previous != null && !previous.equals(reward)) {
                throw new IllegalStateException("采集发现的进度键重复: " + action + " / " + reward.item());
            }
        }));
        this.claimableDiscoveries = Map.copyOf(rewards);
    }

    private static <T> Map<String, T> index(List<T> rows, Function<T, String> identity) {
        return rows.stream().collect(Collectors.toUnmodifiableMap(identity, Function.identity()));
    }

    public int version() { return version; }
    public List<Material> materials() { return materials; }
    public List<GatheringJob> gatheringJobs() { return gatheringJobs; }
    public List<ItemDef> items() { return items; }
    List<ActionDef> baseActions() { return baseActions; }
    public List<ActionDef> actions() { return actions; }
    public List<FoodChain> foodChains() { return foodChains; }
    public List<LegacyFood> legacyFood() { return legacyFood; }
    public Map<String, String> legacyGather() { return legacyGather; }
    /** Redirect new orders from old clients while already saved orders retain their original definitions. */
    public String currentWork(String code) { return code == null ? null : workAliases.getOrDefault(code, code); }
    public Map<String, String> workAliases() { return workAliases; }
    public List<Usage> usages() { return usages; }

    public Material material(String item) { return item == null ? null : byItem.get(item); }
    public Material replacementMaterial(String legacyItem) { return legacyItem == null ? null : byLegacyItem.get(legacyItem); }
    public GatheringJob gatheringJob(String job) { return job == null ? null : byJob.get(job); }
    public ActionDef action(String code) { return code == null ? null : byAction.get(code); }
    public FoodChain foodChain(String item) { return item == null ? null : byFood.get(item); }
    public DeliveryGroup deliveryGroup(String item) { return item == null ? null : deliveries.get(item); }
    public FieldSupply fieldSupply(String item) { return item == null ? null : fieldSupplies.get(item); }
    public boolean gatheringAction(String code) { return code != null && discoveries.containsKey(code); }

    /** 场景动作保留已入队的 _ALL 编码，结算从本阶三种素材中等权取一种。 */
    public boolean gatherAll(String code) { return gatheringAction(code) && code.endsWith("_ALL"); }

    /** A selected target is a concrete normal action code, so current queues can persist it directly. */
    public ActionDef resolveGather(String job, String targetItem) {
        GatheringJob row = gatheringJob(job);
        if (row == null) {
            return null;
        }
        for (Target choice : row.targets()) {
            if (choice.item().equals(targetItem) || (targetItem == null && row.targets().size() == 1)) {
                return action(choice.action());
            }
        }
        return null;
    }

    public List<Discovery> discoveries(String actionCode) {
        return actionCode == null ? List.of() : discoveries.getOrDefault(actionCode, List.of());
    }

    /** Different raw targets at the same site accumulate the same discoveries. */
    public String discoveryKey(String actionCode, String item) {
        ActionDef concrete = action(actionCode);
        // 精修(M120/M140)沿用九阶进度带,但各精修点有不同的 300 小时稀有与耗时,必须按等级单列;
        // 普通动作仍按技能+阶共享,旧存档里的发现进度键不变。
        String band = concrete.level() > 100 ? "M" + concrete.level() : String.valueOf(HomesteadTier.of(concrete.level()));
        // The legacy rare-stat key column holds 24 characters. Validate compressed ids when loading.
        return "D2_" + concrete.skill() + "_" + band + "_"
                + Integer.toUnsignedString(item.hashCode(), 36);
    }

    public Map<String, Discovery> claimableDiscoveries() {
        return claimableDiscoveries;
    }

    /** 普通发现按每次实际产出累积，工作预览与结算走同一换算。 */
    public static long discoveryPoints(Discovery reward, int rareBp, boolean guaranteed) {
        return guaranteed ? reward.points() : DISCOVERY_POINTS_PER_ACTION + Math.clamp(rareBp, 0, 5_000);
    }

    /** 学徒按整段期望累积发现进度，不同时取得玩家的随机精华。 */
    public void addApprenticeDiscoveries(Map<String, Long> counters, String action, long completed) {
        for (Discovery reward : discoveries(action)) {
            counters.merge(discoveryKey(action, reward.item()), DISCOVERY_POINTS_PER_ACTION * completed, Long::sum);
        }
    }

    /**
     * 玩家精华按单次实际掉率结算；旧存档及学徒的零头只保底下一件。
     * 首次命中或攒满时直接发一件并清除零头，已经攒满而未领取的整份不动。
     */
    public boolean advanceDiscoveries(Map<String, Long> counters, String action, int rareBp,
                                      int essenceBp, boolean guaranteed, boolean essenceHit) {
        for (Discovery reward : discoveries(action)) {
            String key = discoveryKey(action, reward.item());
            if (!reward.item().startsWith("ESSENCE_")) {
                long points = discoveryPoints(reward, rareBp, guaranteed);
                counters.merge(key, points, Long::sum);
                continue;
            }
            long saved = counters.getOrDefault(key, 0L);
            long partial = saved % reward.points();
            if (partial == 0) continue;
            long step = DISCOVERY_POINTS_PER_ACTION + Math.clamp(essenceBp, 0, 5_000);
            if (partial + step >= reward.points()) essenceHit = true;
            counters.put(key, essenceHit ? saved - partial : saved + step);
        }
        return essenceHit;
    }

    /** Old wearable and recipe inventories continue to own their original ids. */
    public ItemDef itemNames(ItemDef item) {
        Material current = material(item.code());
        if (current == null || (current.name().equals(item.name()) && current.nameEn().equals(item.nameEn()))) {
            return item;
        }
        return new ItemDef(item.code(), current.name(), current.nameEn(), item.category(), item.sellPrice(), item.buff(),
                item.rarity(), item.minLevel(), item.expectedHours(), item.uses(), item.carry(), item.serviceSkill(),
                item.serviceTier());
    }

    public List<ActionDef> visibleActions(List<ActionDef> persistedActions) {
        // 直接下发三个定向动作和一个同采动作，目标名称、数量及工作码与结算一致。
        return persistedActions.stream().filter(action -> !hide(action)).toList();
    }

    private boolean hide(ActionDef action) {
        return legacyGather.containsKey(action.code())
                || switch (action.skill()) {
                    case "FISHERY", "DAIRY", "MILL" -> true;
                    case "COOKING", "BREWING" -> action(action.code()) == null;
                    default -> false;
                };
    }

    public boolean availableForNewWork(ActionDef action) {
        return gatheringAction(action.code()) || !hide(action);
    }

    public record Material(String item, String legacyItem, String skill, int tier, String line, String name, String nameEn) {}
    public record Target(String item, String action) {}
    public record GatheringJob(String code, String skill, int tier, int level, String name, String nameEn, List<Target> targets) {
        public GatheringJob { targets = List.copyOf(targets); }
    }

    public record FoodChain(String item, String skill, int tier, List<String> actions) {
        public FoodChain { actions = List.copyOf(actions); }
    }

    /** 仅供旧存档的食饮订单继续结算。 */
    public record FoodStage(String action, int runs) {}

    public record LegacyFood(String legacyAction, String legacySkill, String station, int tier, String recipe, int step,
                             String action, List<String> outputs) {
        public LegacyFood { outputs = List.copyOf(outputs); }
    }

    public record Usage(String action, String purpose) {}
    private record DeliveryBand(String purpose, int tier) {}
    public record DeliveryGroup(String purpose, int tier, List<String> items) {}
    public record FieldSupply(String item, String eventKind, int score) {}
    public record Discovery(String item, long points, long qty) {}
}
