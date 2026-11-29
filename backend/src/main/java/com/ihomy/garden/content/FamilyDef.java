package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 科属表(content/families.json,玩法稿 §6.1)。
 * 作物侧只存 family 码,中文名与口径说明在这里——UI 展示「同科连茬」时用得上。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FamilyDef(
        @JsonProperty("families") List<Family> families) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Family(
            @JsonProperty("code") String code,
            @JsonProperty("name") String name,
            @JsonProperty("count") int count,
            @JsonProperty("note") String note) {
    }

    public String nameOf(String code) {
        if (code != null && families != null) {
            for (Family f : families) {
                if (f.code().equals(code)) {
                    return f.name();
                }
            }
        }
        return code;
    }

    public boolean contains(String code) {
        if (code != null && families != null) {
            for (Family f : families) {
                if (f.code().equals(code)) {
                    return true;
                }
            }
        }
        return false;
    }
}
