package com.ihomy.service;

import com.ihomy.common.HealthIngestJson;
import com.ihomy.dto.HealthIngestDTO;
import com.ihomy.entity.FamilyHealthSample;
import com.ihomy.mapper.FamilyHealthSampleMapper;
import com.ihomy.mapper.FamilyHealthSleepMapper;
import com.ihomy.mapper.FamilyHealthSleepStageMapper;
import com.ihomy.mapper.FamilyHealthWorkoutMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HealthIngestServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void acceptsRunningAndStandingDaySamplesWithoutInventingAWorkout() {
        FamilyHealthSampleMapper samples = mock(FamilyHealthSampleMapper.class);
        FamilyHealthWorkoutMapper workouts = mock(FamilyHealthWorkoutMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        HealthIngestService service = new HealthIngestService(samples, mock(FamilyHealthSleepMapper.class),
                mock(FamilyHealthSleepStageMapper.class), workouts, mock(HealthPrivacyService.class),
                mock(HealthTokenService.class), mock(AuthGuardService.class), redis);

        HealthIngestDTO dto = HealthIngestJson.parse(new ObjectMapper(), """
                {"provider":"SHORTCUT","timezone":"+08:00","samples":[
                  {"metric":"RUNNING_SPEED","period":"DAY","date":"2026-01-03","value":10.25},
                  {"metric":"RUNNING_POWER","period":"DAY","date":"2026-01-03","value":215},
                  {"metric":"RUNNING_STRIDE_LENGTH","period":"DAY","date":"2026-01-03","value":1.12},
                  {"metric":"RUNNING_GROUND_CONTACT_TIME","period":"DAY","date":"2026-01-03","value":245},
                  {"metric":"RUNNING_VERTICAL_OSCILLATION","period":"DAY","date":"2026-01-03","value":8.4},
                  {"metric":"RUNNING_CADENCE","period":"DAY","date":"2026-01-03","value":173},
                  {"metric":"HEART_RATE_RECOVERY","period":"DAY","date":"2026-01-03","value":29},
                  {"metric":"STAND_TIME_MIN","period":"DAY","date":"2026-01-03","value":82},
                  {"metric":"STAND_HOUR","period":"DAY","date":"2026-01-03","value":8},
                  {"metric":"RUNNING_STRIDE_LENGTH","period":"DAY","date":"2026-01-03","value":112},
                  {"metric":"RUNNING_SPEED","period":"POINT","at":"2026-01-03T08:30:07","value":10}
                ]}
                """);

        Map<String, Object> result = service.ingest(dto, 1L, 2L, null, null, "127.0.0.1");

        // 步长误传厘米、跑速误传单点，仅拒收这两条。
        assertThat(result).containsEntry("accepted", 9).containsEntry("rejected", 2);
        ArgumentCaptor<List<FamilyHealthSample>> rows = ArgumentCaptor.captor();
        verify(samples).upsertBatch(rows.capture());
        verifyNoInteractions(workouts);
        assertThat(rows.getValue())
                .extracting(FamilyHealthSample::getMetric, FamilyHealthSample::getUnit)
                .containsExactlyInAnyOrder(
                        tuple("RUNNING_SPEED", "km/h"), tuple("RUNNING_POWER", "W"),
                        tuple("RUNNING_STRIDE_LENGTH", "m"), tuple("RUNNING_GROUND_CONTACT_TIME", "ms"),
                        tuple("RUNNING_VERTICAL_OSCILLATION", "cm"), tuple("RUNNING_CADENCE", "步/分"),
                        tuple("HEART_RATE_RECOVERY", "bpm"), tuple("STAND_TIME_MIN", "min"), tuple("STAND_HOUR", "h"));
    }
}
