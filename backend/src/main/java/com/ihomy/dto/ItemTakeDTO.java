package com.ihomy.dto;

import lombok.Data;

/**
 * 取出食材参数:amount 取出数量(正数,库存不足时后端拒绝)。
 */
@Data
@lombok.EqualsAndHashCode(callSuper = true)
public class ItemTakeDTO extends ItemWriteDTO {
    @jakarta.validation.constraints.PositiveOrZero
    private Long expectedLocationVersion;
    @jakarta.validation.constraints.Digits(integer = 8, fraction = 2)
    private java.math.BigDecimal amount;
}
