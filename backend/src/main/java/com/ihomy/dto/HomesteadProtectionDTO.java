package com.ihomy.dto;

import com.ihomy.homestead.content.ActionDef;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class HomesteadProtectionDTO {
    private Boolean charm;

    @Size(max = 3, message = "一次最多使用 3 份保护材料")
    private List<@NotNull @Valid Material> materials;

    public List<ActionDef.ItemAmount> amounts() {
        return materials == null ? List.of() : materials.stream()
                .map(material -> new ActionDef.ItemAmount(material.code(), material.qty())).toList();
    }

    public record Material(@NotBlank @Size(max = 24) String code, @Min(1) @Max(3) int qty) {
    }
}
