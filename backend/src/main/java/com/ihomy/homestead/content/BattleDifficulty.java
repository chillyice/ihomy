package com.ihomy.homestead.content;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ihomy.homestead.core.HomesteadEngine;

/** Combat and reward multipliers are independent and use 10,000 basis points. */
public record BattleDifficulty(String code, @JsonProperty("hp_bp") int hpBp, @JsonProperty("atk_bp") int atkBp,
                              @JsonProperty("coin_bp") int coinBp, @JsonProperty("xp_bp") int xpBp,
                              @JsonProperty("loot_bp") int lootBp, @JsonProperty("rare_bp") int rareBp) {
    public BattleDifficulty {
        for (int bp : new int[]{hpBp, atkBp, coinBp, xpBp, lootBp, rareBp}) {
            if (bp < 10000 || bp > 50000) throw new IllegalArgumentException("Invalid difficulty multiplier: " + code);
        }
    }

    public long quantity(long base, long seed) {
        long scaled = base * lootBp;
        return scaled / 10000 + (Long.remainderUnsigned(HomesteadEngine.mix64(seed), 10000) < scaled % 10000 ? 1 : 0);
    }
}
