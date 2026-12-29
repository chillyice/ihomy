package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.entity.AiFeature;
import com.ihomy.entity.AiModel;
import com.ihomy.mapper.AiFeatureMapper;
import com.ihomy.mapper.AiModelMapper;
import com.ihomy.service.AiConsentCatalog.Slot;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AiConsentCatalogTest {
    @BeforeAll
    static void initializeMappings() {
        for (Class<?> type : List.of(AiFeature.class, AiModel.class)) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), type);
        }
    }

    private static AiModel model(long id, long family, String type) {
        var value = new AiModel();
        value.setId(id);
        value.setType(type);
        value.setFamilyId(family);
        value.setBaseUrl("https://models.invalid:8443/path");
        value.setName("家庭模型");
        value.setModel("sample");
        return value;
    }

    private static AiFeature binding(String feature, long primary, Long fallback) {
        var value = new AiFeature();
        value.setFamilyId(2L);
        value.setFeatureCode(feature);
        value.setModelId(primary);
        value.setFallbackModelId(fallback);
        return value;
    }

    @Test
    void localModelForeignBindingAndDuplicateDestinationDoNotCreateExtraRecipients() {
        var features = mock(AiFeatureMapper.class);
        var models = mock(AiModelMapper.class);
        when(features.selectList(any())).thenReturn(List.of(binding("CHAT", 1, 2L),
                binding("ITEM_FIND", 3, 1L), binding("ASSISTANT", 4, null), binding("IMAGE", 1, null)));
        when(models.selectList(any())).thenReturn(List.of(model(1,2,"LLM"), model(2,2,"LLM"),
                model(3,2,"LOCAL"), model(4,3,"LLM")));
        var entries = new AiConsentCatalog(features, models).load(2L, null);
        assertThat(entries).containsOnlyKeys(new Slot("CHAT", false), new Slot("ITEM_FIND", true));
        assertThat(entries.get(new Slot("CHAT", false)).origin()).isEqualTo("https://models.invalid:8443");
        verify(models, times(1)).selectList(any());
    }

    @Test
    void safeOriginSupportsUserHostedModelsAndDoesNotExposePathsQueriesOrUserInfo() {
        assertThat(AiConsentCatalog.origin("http://server.home:8080/a?private=query"))
                .isEqualTo("http://server.home:8080");
        for (String invalid : List.of("file:/tmp/test", "https://a@b.invalid", "//a.invalid",
                "https://b.invalid:99999", "https://b.invalid#fragment", "bad url")) {
            assertThat(AiConsentCatalog.origin(invalid)).isEmpty();
        }
    }
}
