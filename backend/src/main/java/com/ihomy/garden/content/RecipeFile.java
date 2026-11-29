package com.ihomy.garden.content;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 材料链与食谱整份配置(content/recipes.json):
 * family_heirloom_cooks = 做几次算「家传」(两态:食谱 → 家传);materials = 3 条材料规则;recipes = 16 道食谱。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RecipeFile(
        @JsonProperty("family_heirloom_cooks") int familyHeirloomCooks,
        @JsonProperty("materials") java.util.List<RecipeDef> materials,
        @JsonProperty("recipes") java.util.List<RecipeDef> recipes) {

    /** 按码取(材料与食谱同表;未知 → null) */
    public RecipeDef byCode(String code) {
        if (code == null) {
            return null;
        }
        for (RecipeDef r : materials == null ? java.util.List.<RecipeDef>of() : materials) {
            if (code.equals(r.code())) {
                return r;
            }
        }
        for (RecipeDef r : recipes == null ? java.util.List.<RecipeDef>of() : recipes) {
            if (code.equals(r.code())) {
                return r;
            }
        }
        return null;
    }

    public boolean isRecipe(String code) {
        if (recipes == null) {
            return false;
        }
        return recipes.stream().anyMatch(r -> r.code().equals(code));
    }
}
