package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef.ItemAmount;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.ItemDef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Each service and tier has its own sequence of eligible units. One position in each block wins. */
public enum HomesteadServiceFind {
    CONVERT("GOODS_TALLY", 200), TRADE("GUILD_VOUCHER", 200),
    ENHANCE("QUENCH_CRYSTAL", 50), SALVAGE("INTACT_PART", 100);

    private final String prefix;
    public final int interval;
    private static final Set<String> TOOL_COMPONENTS = Set.of("WOOD_PLANK", "IRON_INGOT", "LINEN_CLOTH", "ROUGH_GRIND", "WOODEN_BUCKET");
    private static final Set<String> STRUCTURAL = Set.of("TIMBER_TRUSS", "IRON_BRACKET");

    HomesteadServiceFind(String prefix, int interval) {
        this.prefix = prefix;
        this.interval = interval;
    }

    public String code(int tier) {
        return prefix + "_" + tier;
    }

    public long quantity(long user, int tier, long previous, long count) {
        if (count <= 0) return 0;
        String item = code(tier);
        return cumulative(user, item, previous + count) - cumulative(user, item, previous);
    }

    private long cumulative(long user, String item, long completed) {
        long block = completed / interval;
        long position = Long.remainderUnsigned(HomesteadLoot.base(user, item, block), interval);
        return block + (completed % interval > position ? 1 : 0);
    }

    public record Recipe(long coins, List<ItemAmount> materials) {}

    /** Optional single-token recipe. It shares all mandatory rare and structural inputs with the original. */
    public Recipe recipe(HomesteadContent content, int tier, long coins, List<ItemAmount> materials) {
        List<ItemAmount> changed = new ArrayList<>(materials);
        if (this == TRADE) {
            coins -= coins / 10;
        } else {
            int found = -1;
            for (int i = 0; i < changed.size(); i++) {
                String material = changed.get(i).item();
                ItemDef def = content.item(material);
                if (this == SALVAGE && tier >= 2 && i > 0 && TOOL_COMPONENTS.contains(material)
                        || this == ENHANCE && i > 0 && def != null && def.protectionMaterial() && !STRUCTURAL.contains(material)) {
                    found = i;
                    break;
                }
            }
            if (found < 0) return null;
            ItemAmount row = changed.remove(found);
            long rest = row.qty() - Math.min(row.qty(), tier * 2L);
            if (rest > 0) changed.add(found, ItemAmount.of(row.item(), rest));
        }
        changed.add(ItemAmount.of(code(tier), 1));
        return new Recipe(coins, List.copyOf(changed));
    }
}
