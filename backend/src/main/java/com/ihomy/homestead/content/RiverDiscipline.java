package com.ihomy.homestead.content;

/** 每条航线一份装具图样、一份加工技法。首次完成委托后，还可用渡贝兑换该航线素材。 */
public enum RiverDiscipline {
    REEDS("WOOD", "CRAFT", 1, "灯芯木", "Lantern heartwood", "芦灯护腕", "Reedlight cuffs",
            "SPEED", 400, "顺纹开榫", "Grainwise joinery", "SPEED", 300, 1),
    LOOM("RANCH", "SEWING", 2, "潮蓝丝", "Tidal silk", "染潮腰带", "Indigo sash",
            "YIELD", 450, "回梭藏线", "Return weave", "SAVE", 300, 3),
    KILN("STONE", "SMITH", 4, "窑心砂", "Kiln sand", "听岩指环", "Stonechime ring",
            "SPEED", 500, "听火淬锋", "Resonant tempering", "XP", 800, 6),
    HERON("FORAGE", "ALCHEMY", 5, "鹭羽露", "Heron dew", "白鹭药囊", "Heron sachet",
            "YIELD", 550, "凝露分药", "Dew distillation", "SAVE", 400, 2),
    STARS("FISHING", "BREWING", 7, "星汐珠", "Star pearl", "引星坠", "Starfinder pendant",
            "SPEED", 600, "星潮候酿", "Tidal fermentation", "SPEED", 500, 2),
    BELL("FARM", "COOKING", 8, "钟纹铜", "Bell bronze", "报时铜镯", "Bellwatch bangle",
            "YIELD", 650, "鸣钟掌火", "Bell-timed cooking", "XP", 1200, 2);

    public final String gather, process, materialName, materialNameEn, gearName, gearNameEn, effect, art, artEn, bonus;
    public final int tier, bp, bonusBp, goal;

    RiverDiscipline(String gather, String process, int tier, String materialName, String materialNameEn,
                    String gearName, String gearNameEn, String effect, int bp, String art, String artEn,
                    String bonus, int bonusBp, int goal) {
        this.gather = gather;
        this.process = process;
        this.tier = tier;
        this.materialName = materialName;
        this.materialNameEn = materialNameEn;
        this.gearName = gearName;
        this.gearNameEn = gearNameEn;
        this.effect = effect;
        this.bp = bp;
        this.art = art;
        this.artEn = artEn;
        this.bonus = bonus;
        this.bonusBp = bonusBp;
        this.goal = goal;
    }

    public String material() { return "RIVER_MAT_" + name(); }
    public String gear() { return "RIVER_" + name(); }
    public String blueprint() { return "BP_" + gear(); }
    public String completed() { return "VOY_TASK_" + name(); }
    public String studied() { return "VOY_ART_" + name(); }

    ItemDef item() {
        return new ItemDef(material(), materialName, materialNameEn, ItemDef.CAT_MATERIAL, 0,
                null, null, null, null, null, false, null, null);
    }
}
