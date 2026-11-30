package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.SkillDef;
import com.ihomy.homestead.content.ToolDef;

import java.util.List;

/** The three work implements reuse their trade's material progression. Rows store completed ranks 0–3. */
public enum HomesteadWorkHand {
    OFF_GATHER("SEWING", "T_FORAGE", 200),
    OFF_PROCESS("CRAFT", "T_CRAFT", 200),
    OFF_SERVICE("SMITH", "T_SMITH", 100);

    public final String trade;
    public final String recipeTool;
    public final int perRankBp;
    public static final List<Integer> LEVELS = List.of(50, 75, 100);
    public static final List<Integer> DAYS = List.of(7, 14, 30);

    HomesteadWorkHand(String trade, String recipeTool, int perRankBp) {
        this.trade = trade;
        this.recipeTool = recipeTool;
        this.perRankBp = perRankBp;
    }

    public static HomesteadWorkHand find(String code) {
        for (var def : values()) if (def.name().equals(code)) return def;
        return null;
    }

    public static HomesteadWorkHand forSkill(SkillDef skill) {
        if (skill == null) return null;
        if (java.util.Set.of("TRADE", "ENHANCE", "CONVERT", "SALVAGE").contains(skill.code())) return OFF_SERVICE;
        return switch (skill.kind()) {
            case SkillDef.KIND_GATHER -> OFF_GATHER;
            case SkillDef.KIND_PROCESS, SkillDef.KIND_REFINE -> OFF_PROCESS;
            default -> null;
        };
    }

    public ToolDef.ToolStep cost(HomesteadContent content, int rank) {
        var main = content.tool(recipeTool);
        if (rank > 0) return main.nextStep(HomesteadTier.of(LEVELS.get(rank)) - 1);
        var raw = main.nextStep(0).materials().stream()
                .map(mat -> new ActionDef.ItemAmount(mat.item(), 40L * mat.qty())).toList();
        return new ToolDef.ToolStep(24_000, raw);
    }
}
