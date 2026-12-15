package com.ihomy.dto;

import jakarta.validation.constraints.Pattern;

import java.util.LinkedHashMap;
import java.util.Map;

/** Optional materials in the two workshop positions. */
public record HomesteadCraftSelections(
        @Pattern(regexp = "[A-Z0-9_]{1,48}") String structure,
        @Pattern(regexp = "[A-Z0-9_]{1,48}") String process) {

    public Map<String, String> materials() {
        Map<String, String> materials = new LinkedHashMap<>();
        if (structure != null) materials.put("structure", structure);
        if (process != null) materials.put("process", process);
        return materials;
    }
}
