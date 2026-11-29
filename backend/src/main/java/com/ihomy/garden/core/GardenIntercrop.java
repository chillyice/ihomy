package com.ihomy.garden.core;

import com.ihomy.garden.content.IntercropDef;

import java.util.ArrayList;
import java.util.List;

/**
 * 邻作纯函数(玩法稿 §6.1)。
 *
 * <p>四条规则,只有正负之分,没有其它隐藏项:
 * <ul>
 *   <li><b>伴生对</b>(玉米+四季豆 / 番茄+罗勒 …):每个命中的对 **+8%**,<b>双方都拿</b>;</li>
 *   <li><b>固氮</b>(甜菜 / 大豆 / 花生 / 豌豆 挨着任何非固氮作物):**+8%**,双方都拿;</li>
 *   <li><b>化感</b>(薄荷 −10 / 向日葵 −8):**只压邻居、不压自己**——种薄荷的人自己不受罚;</li>
 *   <li><b>遮荫</b>(玉米 / 向日葵 / 香蕉 / 芭蕉 紧邻矮作物):矮作物 −8;装了支架(TRELLIS)抵消这条。</li>
 * </ul>
 * 单块地的合计修正钳制在 [−20%, +15%](防止四周全好邻居叠成 +32%)。
 * 结果在播种时算一次并冻结进 garden_plot.neighbor_bp,此后邻居怎么变都不回头改这一茬。
 */
public final class GardenIntercrop {

    public static final String COMPANION = "COMPANION";
    public static final String NITROGEN = "NITROGEN";
    public static final String ALLELOPATHY = "ALLELOPATHY";
    public static final String SHADE = "SHADE";
    public static final String SHADE_RELIEF = "SHADE_RELIEF";

    private GardenIntercrop() {
    }

    /** 一个已经在种的邻居(码 + 中文名,便于直接下发) */
    public record Neighbor(String cropCode, String cropName) {
    }

    /**
     * 一条效应的可读明细(code / 标签 / 百分比)。
     * 标签里带邻居作物名,前端播种预览可以直接一列列出来(玩法稿 §6.1 的 UI 要求)。
     */
    public record Effect(String code, String label, int bp) {
    }

    /** @param rawBp 钳制前合计(100 为中性);@param neighborBp 钳制后落库值 */
    public record Result(int neighborBp, int rawBp, List<Effect> effects) {

        public int bp() {
            return neighborBp - 100;
        }
    }

    /**
     * @param facility 本格的设施码(可 null);TRELLIS = 支架,抵消遮荫这一条
     */
    public static Result evaluate(String cropCode, List<Neighbor> neighbors, IntercropDef def, String facility) {
        if (def == null || neighbors == null || neighbors.isEmpty()) {
            return new Result(100, 100, List.of());
        }
        boolean meFixer = def.isNitrogenFixer(cropCode);
        boolean meTall = def.isShadeCrop(cropCode);
        boolean relieved = def.shade() != null && def.shade().reliefFacility() != null
                && def.shade().reliefFacility().equals(facility);

        List<Effect> effects = new ArrayList<>();
        int sum = 0;
        for (Neighbor n : neighbors) {
            if (n == null || n.cropCode() == null) {
                continue;
            }
            String name = n.cropName() == null ? n.cropCode() : n.cropName();

            int comp = def.companionBp(cropCode, n.cropCode());
            if (comp != 0) {
                sum += comp;
                effects.add(new Effect(COMPANION, "伴生·" + name, comp));
            }

            boolean nbFixer = def.isNitrogenFixer(n.cropCode());
            if (nbFixer != meFixer) { // 一固氮一非固氮才互相受益;两块固氮地挨着没有额外好处
                sum += def.nitrogenBp();
                effects.add(new Effect(NITROGEN, "固氮·" + name, def.nitrogenBp()));
            }

            int allelo = def.allelopathyBp(n.cropCode());
            if (allelo != 0) {
                sum += allelo;
                effects.add(new Effect(ALLELOPATHY, "化感·" + name, allelo));
            }

            if (!meTall && def.isShadeCrop(n.cropCode())) {
                if (relieved) {
                    effects.add(new Effect(SHADE_RELIEF, "支架挡光·" + name, 0));
                } else {
                    sum += def.shadeBp();
                    effects.add(new Effect(SHADE, "遮荫·" + name, def.shadeBp()));
                }
            }
        }
        int clamped = Math.max(def.clampMinBp(), Math.min(def.clampMaxBp(), sum));
        return new Result(100 + clamped, 100 + sum, List.copyOf(effects));
    }
}
