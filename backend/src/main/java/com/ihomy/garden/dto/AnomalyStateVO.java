package com.ihomy.garden.dto;

import lombok.Data;

/**
 * 作物状态异常徽章(玩法稿 §8.2)。同一株可以同时挂多项(如连阴 + 高温),
 * 但成长链只取最重的一项负向——徽章负责「让玩家看见」,乘子负责「不叠乘打死」。
 */
@Data
public class AnomalyStateVO {
    /** ETIOLE / SCORCH / ROOT_ROT / PEST / CHIMERA */
    private String code;
    private String name;
    /** NEGATIVE 负向 / POSITIVE 正向(锦化) */
    private String tone;
    /** 玩家可读的解法(一句话,面板直接显示) */
    private String solverText;
    /** 单项成长乘子基点(负向 <100,锦化 >100) */
    private Integer growthBp;
    /** 单项产量乘子基点 */
    private Integer yieldBp;
}
