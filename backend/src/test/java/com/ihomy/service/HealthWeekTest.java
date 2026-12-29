package com.ihomy.service;

import com.ihomy.entity.FamilyHealthSample;
import com.ihomy.entity.FamilyHealthSleep;
import com.ihomy.mapper.FamilyHealthSampleMapper;
import com.ihomy.mapper.FamilyHealthSleepMapper;
import com.ihomy.mapper.FamilyHealthSleepStageMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthWeekTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 27);

    private FamilyHealthSleep sleep(long id, String app, Integer minutes) {
        var row = new FamilyHealthSleep();
        row.setId(id);
        row.setSource("APPLE");
        row.setSourceApp(app);
        row.setSleepDate(DATE);
        row.setTotalMin(minutes);
        return row;
    }

    private FamilyHealthSample sample(long id, String app, Integer value) {
        var row = new FamilyHealthSample();
        row.setId(id);
        row.setSource("APPLE");
        row.setSourceApp(app);
        row.setMetric("STEPS");
        row.setStartTime(DATE.atStartOfDay());
        if (value != null) row.setValueNum(BigDecimal.valueOf(value));
        return row;
    }

    @Test
    void countsNapsButNotTheSameNightFromTwoApps() {
        var day = HealthWeek.sleep(List.of(sleep(1, "one", 400), sleep(2, "one", 35),
                sleep(3, "two", 420), sleep(4, "empty", null))).get(DATE);
        assertThat(day).isEqualTo(new HealthWeek.Day(435, "APPLE", 2));
        assertThat(HealthWeek.sleep(List.of(sleep(1, "one", null)))).isEmpty();
    }

    @Test
    void activitySelectionIsStableAndKeepsRealZero() {
        var old = sample(10, "one", 2112);
        var latest = sample(12, "two", 0);
        var missing = sample(13, "three", null);
        assertThat(HealthWeek.activity(List.of(latest, old, missing)).get(DATE))
                .isEqualTo(new HealthWeek.Day(0, "APPLE", 2));
        assertThat(HealthWeek.activity(List.of(old, latest))).isEqualTo(HealthWeek.activity(List.of(latest, old)));
    }

    @SuppressWarnings("unchecked")
    @Test
    void onlyPersonalReportIncludesSourceHintsAndMissingDaysStayNull() {
        var samples = mock(FamilyHealthSampleMapper.class);
        var sleeps = mock(FamilyHealthSleepMapper.class);
        var service = new HealthReportService(samples, sleeps, mock(FamilyHealthSleepStageMapper.class));
        when(sleeps.selectList(any())).thenReturn(List.of(sleep(1, "hidden-app", 400), sleep(2, "watch", 415)));
        when(samples.selectList(any())).thenReturn(List.of(sample(1, "hidden-app", 800)));
        var cards = List.of("sleep_7d", "steps_7d");
        var self = service.buildForSelf(10L, cards, false, DATE);
        var shared = service.build(10L, cards, true, DATE);
        assertThat(self.toString()).contains("selectedSource=APPLE", "sourceCount=2").doesNotContain("hidden-app");
        assertThat(shared.toString()).doesNotContain("selectedSource", "sourceCount", "hidden-app");
        var list = (List<Map<String, Object>>) self.get("cards");
        var days = (List<Map<String, Object>>) list.getFirst().get("items");
        assertThat(days).hasSize(7);
        assertThat(days.getFirst()).containsEntry("value", null).doesNotContainKey("selectedSource");
        assertThat(days.getLast()).containsEntry("value", 415.0);
    }
}
