package com.ihomy.garden.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 灾害预警纯函数(玩法稿 §8.4,补的是 §14.4 写了没定义的那一半)。
 *
 * <p>两条铁律:
 * <ul>
 *   <li><b>只给对策、不给恐慌</b>:报「几块地」+ 明码标价的解法,不报全园损失;</li>
 *   <li><b>只报玩家买得到的解法</b>——抗寒剂要薰衣草(阶段 8 起),没到阶段就不提。</li>
 * </ul>
 * 零状态位:气温取当日预报,干旱取最近浇水时间,块数现场数;「一天一条」由调用方按
 * settings.warned_date 记一次即可(不新增存储)。
 */
public final class GardenWarnings {

    public static final String FROST = "FROST";
    public static final String DROUGHT = "DROUGHT";

    private GardenWarnings() {
    }

    /**
     * 一条预警。plotCount = 会被影响的地块数;solution* = 现成的解法与单价;
     * extraHint = 附加解法(可 null,如「或用抗寒剂(薰衣草 ×1)」)。
     */
    public record Warning(String code, String level, String title, String text, int plotCount,
                          int solutionPrice, String solutionCode, String solutionName, String extraHint) {
    }

    /**
     * 霜冻预警:当日预报最低温 ≤ 0℃ + 露天地块在种 + 没盖保温棚。
     *
     * @param tempMinC       当日预报最低气温(℃);null = 无预报,不判
     * @param uncoveredPlots 露天、在种、未盖保温棚的地块数
     * @param greenhousePrice 保温棚单价(园币,按地块买)
     * @param antiHintAvailable 是否已能做出抗寒剂(薰衣草解锁);true 才在文案里提
     */
    public static Warning frost(Integer tempMinC, int uncoveredPlots, int greenhousePrice,
                                boolean antiHintAvailable) {
        if (tempMinC == null || tempMinC > 0 || uncoveredPlots <= 0) {
            return null;
        }
        int total = Math.max(0, greenhousePrice) * uncoveredPlots;
        String text = "今晚最低 " + tempMinC + "℃," + uncoveredPlots + " 块露天地块会霜冻。"
                + "盖保温棚(每块 " + greenhousePrice + " 园币,共 " + total + " 园币)";
        String hint = antiHintAvailable ? "或用抗寒剂(薰衣草 ×1)" : null;
        if (hint != null) {
            text = text + "," + hint;
        }
        return new Warning(FROST, "WARN", "今晚有霜冻", text, uncoveredPlots, total,
                "GREENHOUSE", "保温棚", hint);
    }

    /**
     * 干旱预警:距上次浇水 > 48h + 当日晴(雨天不提醒,天在浇)。
     * 只报块数,不对策报价——浇水不要钱,文案就是解法。
     */
    public static Warning drought(int thirstyPlots, boolean clearToday) {
        if (!clearToday || thirstyPlots <= 0) {
            return null;
        }
        return new Warning(DROUGHT, "INFO", "有地块缺水",
                thirstyPlots + " 块地超过 48 小时没浇水,今日晴,浇一遍就好", thirstyPlots, 0, null, null, null);
    }

    /** 合并成一条「今晚照料清单」;两条都没有返回 null */
    public static Warning merge(Warning frost, Warning drought) {
        List<Warning> all = new ArrayList<>();
        if (frost != null) {
            all.add(frost);
        }
        if (drought != null) {
            all.add(drought);
        }
        if (all.isEmpty()) {
            return null;
        }
        if (all.size() == 1) {
            return all.get(0);
        }
        StringBuilder sb = new StringBuilder(frost.text());
        sb.append(";另外 ").append(drought.plotCount()).append(" 块地超过 48 小时没浇水,今日晴,浇一遍就好");
        String code = frost.code() + "+" + drought.code();
        int plots = frost.plotCount() + drought.plotCount();
        return new Warning(code, "WARN", "今晚照料清单", sb.toString(), plots,
                frost.solutionPrice() + drought.solutionPrice(), frost.solutionCode(), frost.solutionName(),
                frost.extraHint());
    }
}
