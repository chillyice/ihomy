package com.ihomy.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.util.StdConverter;

import java.time.LocalDateTime;

/**
 * 物品参数(family_item):四级粒度第4级。aliases 逗号分隔,3期 AI 匹配用。
 */
@Data
@lombok.EqualsAndHashCode(callSuper = true)
public class ItemDTO extends ItemWriteDTO {
    @jakarta.validation.constraints.PositiveOrZero
    private Long expectedLocationVersion;
    @jakarta.validation.constraints.Pattern(regexp = "NONE|MANUAL")
    private String markSource;
    /** 位置局部更新。未显式传入的字段保留原值，clearFields 明确清空可空字段。 */
    private Boolean replaceAnchor;
    @jakarta.validation.constraints.Size(max = 16)
    private java.util.Set<String> clearFields;
    private Long furnitureId;
    private Long roomId;
    @jakarta.validation.constraints.Size(max = 100)
    private String name;
    @jakarta.validation.constraints.Size(max = 200)
    private String aliases;
    @jakarta.validation.constraints.Size(max = 50)
    private String position;
    @jakarta.validation.constraints.Size(max = 500)
    private String imageUrl;
    @jakarta.validation.constraints.Size(max = 20)
    private String type;
    /** 可见范围(PRIVATE/CIRCLE/FAMILY/PUBLIC);null=新建默认 FAMILY */
    @jakarta.validation.constraints.Size(max = 20)
    private String visibility;
    @jakarta.validation.constraints.PositiveOrZero
    @jakarta.validation.constraints.Digits(integer = 8, fraction = 2)
    private java.math.BigDecimal quantity;
    @jakarta.validation.constraints.Size(max = 20)
    private String unit;
    @jakarta.validation.constraints.Size(max = 500)
    private String note;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonDeserialize(converter = StoredTime.class)
    private LocalDateTime storedAt;
    @jakarta.validation.constraints.PositiveOrZero
    private Integer shelfLife;
    @jakarta.validation.constraints.Size(max = 10)
    private String shelfLifeUnit;
    private java.math.BigDecimal relX;
    private java.math.BigDecimal relY;

    /** 旧厨房表单传 ISO 本地时间，物品表单传空格分隔的时间。数据库精度为秒。 */
    public static final class StoredTime extends StdConverter<String, LocalDateTime> {
        @Override
        public LocalDateTime convert(String input) {
            if (input == null || input.isBlank()) return null;
            return LocalDateTime.parse(input.trim().replace(' ', 'T')).withNano(0);
        }
    }
}