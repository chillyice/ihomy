package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.HealthIngestJson;
import com.ihomy.common.HealthTime;
import com.ihomy.dto.HealthIngestDTO;
import com.ihomy.entity.FamilyHealthSample;
import com.ihomy.entity.FamilyHealthSleep;
import com.ihomy.entity.FamilyHealthWorkout;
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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HealthIngestServiceTest {

    private static final ZoneOffset TZ = ZoneOffset.ofHours(8);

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

    @Test
    @SuppressWarnings("unchecked")
    void duplicateSamplesAndWorkoutsDoNotConsumeDailyQuota() {
        FamilyHealthSampleMapper samples = mock(FamilyHealthSampleMapper.class);
        FamilyHealthWorkoutMapper workouts = mock(FamilyHealthWorkoutMapper.class);
        FamilyHealthSleepMapper sleeps = mock(FamilyHealthSleepMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(samples.selectExistingKeys(eq(1L), anyList())).thenReturn(List.of(
                existingSample("STEPS", "2026-01-03T00:00:00", "APPLE_HEALTH")));
        when(workouts.selectExistingKeys(eq(1L), any(), any())).thenReturn(List.of(
                existingWorkout("2026-01-03T07:00:00", "APPLE_HEALTH")));
        HealthIngestService service = new HealthIngestService(samples, sleeps,
                mock(FamilyHealthSleepStageMapper.class), workouts, mock(HealthPrivacyService.class),
                mock(HealthTokenService.class), mock(AuthGuardService.class), redis);

        HealthIngestDTO dto = HealthIngestJson.parse(new ObjectMapper(), """
                {"provider":"SHORTCUT","timezone":"+08:00",
                 "samples":[{"metric":"STEPS","period":"DAY","date":"2026-01-03","value":8000}],
                 "workouts":[{"type":"RUNNING","start":"2026-01-03T07:00:00+08:00",
                              "end":"2026-01-03T07:30:00+08:00","distanceKm":5}]}
                """);

        Map<String, Object> result = service.ingest(dto, 1L, 2L, null, null, "127.0.0.1");

        assertThat(result).containsEntry("accepted", 2);
        verify(samples).upsertBatch(anyList());
        verify(workouts).upsertBatch(anyList());
        verify(values, never()).increment(anyString(), anyLong());
    }

    @Test
    @SuppressWarnings("unchecked")
    void dailyQuotaCountsOnlyNewDistinctRows() {
        FamilyHealthSampleMapper samples = mock(FamilyHealthSampleMapper.class);
        FamilyHealthWorkoutMapper workouts = mock(FamilyHealthWorkoutMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(samples.selectExistingKeys(eq(1L), anyList())).thenReturn(List.of());
        when(workouts.selectExistingKeys(eq(1L), any(), any())).thenReturn(List.of());
        when(values.increment(anyString(), anyLong())).thenReturn(3L);
        HealthIngestService service = new HealthIngestService(samples, mock(FamilyHealthSleepMapper.class),
                mock(FamilyHealthSleepStageMapper.class), workouts, mock(HealthPrivacyService.class),
                mock(HealthTokenService.class), mock(AuthGuardService.class), redis);

        HealthIngestDTO dto = HealthIngestJson.parse(new ObjectMapper(), """
                {"provider":"SHORTCUT","timezone":"+08:00",
                 "samples":[
                   {"metric":"STEPS","period":"DAY","date":"2026-01-03","value":8000},
                   {"metric":"STEPS","period":"DAY","date":"2026-01-03","value":8001},
                   {"metric":"STEPS","period":"DAY","date":"2026-01-04","value":9000}
                 ],
                 "workouts":[
                   {"type":"RUNNING","start":"2026-01-03T07:00:00+08:00",
                    "end":"2026-01-03T07:30:00+08:00","distanceKm":5},
                   {"type":"RUNNING","start":"2026-01-03T07:00:00+08:00",
                    "end":"2026-01-03T07:35:00+08:00","distanceKm":5.2}
                 ]}
                """);

        service.ingest(dto, 1L, 2L, null, null, "127.0.0.1");

        // 两天样本 + 一条训练:批内重复各算一次,2 + 1 = 3。
        verify(values).increment(startsWith("ihomy:health:rows:1:"), eq(3L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void dailyQuotaRejectsAndDoesNotWriteWhenNewRowsExceedCap() {
        FamilyHealthSampleMapper samples = mock(FamilyHealthSampleMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(samples.selectExistingKeys(eq(1L), anyList())).thenReturn(List.of());
        when(values.increment(anyString(), anyLong())).thenReturn(50001L);
        HealthIngestService service = new HealthIngestService(samples, mock(FamilyHealthSleepMapper.class),
                mock(FamilyHealthSleepStageMapper.class), mock(FamilyHealthWorkoutMapper.class),
                mock(HealthPrivacyService.class), mock(HealthTokenService.class),
                mock(AuthGuardService.class), redis);

        HealthIngestDTO dto = HealthIngestJson.parse(new ObjectMapper(), """
                {"provider":"SHORTCUT","timezone":"+08:00",
                 "samples":[{"metric":"STEPS","period":"DAY","date":"2026-01-03","value":8000}]}
                """);

        assertThatThrownBy(() -> service.ingest(dto, 1L, 2L, null, null, "127.0.0.1"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("今日健康数据入库量已达上限");
        verify(values).decrement(startsWith("ihomy:health:rows:1:"), eq(1L));
        verify(samples, never()).upsertBatch(anyList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void reimportingSameSleepDoesNotConsumeDailyQuota() {
        FamilyHealthSampleMapper samples = mock(FamilyHealthSampleMapper.class);
        FamilyHealthSleepMapper sleeps = mock(FamilyHealthSleepMapper.class);
        FamilyHealthSleepStageMapper stages = mock(FamilyHealthSleepStageMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(sleeps.selectOverlappingIds(eq(1L), eq("APPLE_HEALTH"), any(), any())).thenReturn(List.of(42L));
        when(sleeps.deleteByIds(List.of(42L))).thenReturn(1);
        when(sleeps.insert(any(FamilyHealthSleep.class))).thenReturn(1);
        HealthIngestService service = new HealthIngestService(samples, sleeps, stages,
                mock(FamilyHealthWorkoutMapper.class), mock(HealthPrivacyService.class),
                mock(HealthTokenService.class), mock(AuthGuardService.class), redis);

        HealthIngestDTO dto = HealthIngestJson.parse(new ObjectMapper(), """
                {"provider":"SHORTCUT","timezone":"+08:00",
                 "sleep":[{"stage":"DEEP","start":"2026-01-02T23:00:00+08:00",
                           "end":"2026-01-03T07:00:00+08:00","source":"APPLE"}]}
                """);

        Map<String, Object> result = service.ingest(dto, 1L, 2L, null, null, "127.0.0.1");

        assertThat(result).containsEntry("accepted", 1).containsEntry("duplicated", 1);
        verify(stages).deleteBySleepIds(List.of(42L));
        verify(sleeps).insert(any(FamilyHealthSleep.class));
        verify(values, never()).increment(anyString(), anyLong());
        verifyNoInteractions(samples);
    }

    @Test
    @SuppressWarnings("unchecked")
    void newSleepSessionCountsAgainstDailyQuota() {
        FamilyHealthSleepMapper sleeps = mock(FamilyHealthSleepMapper.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(sleeps.selectOverlappingIds(eq(1L), eq("APPLE_HEALTH"), any(), any())).thenReturn(List.of());
        when(sleeps.insert(any(FamilyHealthSleep.class))).thenReturn(1);
        when(values.increment(anyString(), anyLong())).thenReturn(1L);
        HealthIngestService service = new HealthIngestService(mock(FamilyHealthSampleMapper.class), sleeps,
                mock(FamilyHealthSleepStageMapper.class), mock(FamilyHealthWorkoutMapper.class),
                mock(HealthPrivacyService.class), mock(HealthTokenService.class),
                mock(AuthGuardService.class), redis);

        HealthIngestDTO dto = HealthIngestJson.parse(new ObjectMapper(), """
                {"provider":"SHORTCUT","timezone":"+08:00",
                 "sleep":[{"stage":"DEEP","start":"2026-01-02T23:00:00+08:00",
                           "end":"2026-01-03T07:00:00+08:00","source":"APPLE"}]}
                """);

        service.ingest(dto, 1L, 2L, null, null, "127.0.0.1");

        verify(values).increment(startsWith("ihomy:health:rows:1:"), eq(1L));
        verify(sleeps).insert(any(FamilyHealthSleep.class));
    }

    private static FamilyHealthSample existingSample(String metric, String serverTime, String sourceApp) {
        FamilyHealthSample row = new FamilyHealthSample();
        row.setMetric(metric);
        row.setStartTime(LocalDateTime.parse(serverTime));
        row.setSourceApp(sourceApp);
        return row;
    }

    private static FamilyHealthWorkout existingWorkout(String wallTime, String sourceApp) {
        FamilyHealthWorkout row = new FamilyHealthWorkout();
        row.setStartTime(serverTime(wallTime));
        row.setSourceApp(sourceApp);
        return row;
    }

    private static LocalDateTime serverTime(String wallTime) {
        return HealthTime.toServerZone(LocalDateTime.parse(wallTime), TZ);
    }
}
