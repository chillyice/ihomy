package com.ihomy.garden.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 生效中的短效增益(games.garden_buff):由食谱/材料产出,到期自动失效(读时过滤 expire_at)。
 * buff_code = 食谱或材料码(种类/范围/数值回 recipes.json 查),
 * magnitude = 整数效果量:BP 类存基点(120 = ×1.2),COOLDOWN_MIN 存分钟(30),
 * source = RECIPE(ITEM/COMPETING 留给后续批次)。
 *
 * <p>这一列原设计是 DECIMAL(4,2) 倍率(1.15),存不下 120 也存不下 600 分钟;
 * 2026-11-29 第五批随 P3 食谱改成 INT(schema / migrations 双文件 + 实库已迁)。
 * 字段类型保持 BigDecimal:MyBatis 从 INT 读出 120 会映射成 120,读写两向都无损。
 */
@Data
@TableName("games.garden_buff")
public class GardenBuff {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long familyId;
    private String buffCode;
    private BigDecimal magnitude;
    private String source;
    private LocalDateTime expireAt;
    private String createdBy;
    private LocalDateTime createdAt;
}
