package com.ihomy.homestead.content;

import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

/**
 * 原表完整性和引擎固定数值用例直接读取校验前的原始定义。
 * 服务测试与现行生产目录用例使用 HomesteadContent，不从这里获取工作或物品。
 */
public final class HomesteadSourceFixture extends HomesteadContent {
    @SuppressWarnings("unchecked")
    private <T> T source(String field) {
        return (T) ReflectionTestUtils.getField(this, field);
    }

    @Override public List<SkillDef> skills() { return source("skills"); }
    @Override public List<ActionDef> actions() { return source("actions"); }
    @Override public List<ItemDef> items() { return source("items"); }
    @Override public List<ActionDef> actionsOf(String skill) {
        return this.<Map<String, List<ActionDef>>>source("actionsBySkill").getOrDefault(skill, List.of());
    }
    @Override public ItemDef item(String code) {
        return code == null ? null : this.<Map<String, ItemDef>>source("itemByCode").get(code);
    }
    @Override public ActionDef action(String code) {
        if (code == null) return null;
        var action = this.<Map<String, ActionDef>>source("actionByCode").get(code);
        return action != null ? action : this.<Map<String, ActionDef>>source("zoneByCode").get(code);
    }
}
