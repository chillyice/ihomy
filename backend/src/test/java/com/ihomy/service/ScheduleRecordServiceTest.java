package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.ScheduleRecordDTO;
import com.ihomy.entity.ScheduleRecord;
import com.ihomy.mapper.ScheduleRecordMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 记一笔记录服务:幂等键与 2 秒防抖、本人独占(越权/不存在 NOT_FOUND)、
 * 时间修改校验、报表补零与事件汇总、区间上限。
 */
class ScheduleRecordServiceTest {

    private static final Long USER = 7L;
    private static final Long FAMILY = 2L;

    private final ScheduleRecordMapper mapper = mock(ScheduleRecordMapper.class);
    private final ScheduleRecordService service = new ScheduleRecordService(mapper);

    private ScheduleRecord record(long id, String itemKey, String itemName, LocalDateTime at) {
        ScheduleRecord r = new ScheduleRecord();
        r.setId(id);
        r.setUserId(USER);
        r.setFamilyId(FAMILY);
        r.setItemKey(itemKey);
        r.setItemName(itemName);
        r.setRecordedAt(at);
        return r;
    }

    private ScheduleRecordDTO dto(String itemKey, String itemName) {
        ScheduleRecordDTO dto = new ScheduleRecordDTO();
        dto.setItemKey(itemKey);
        dto.setItemName(itemName);
        return dto;
    }

    // ---------------------------------------------------------------- create:幂等与防抖

    @Test
    void createInsertsAtServerTimeAndReturnsView() {
        ArgumentCaptor<ScheduleRecord> captor = ArgumentCaptor.forClass(ScheduleRecord.class);
        when(mapper.insert(captor.capture())).thenAnswer(inv -> {
            captor.getValue().setId(101L);
            return 1;
        });

        Map<String, Object> view = service.create(USER, FAMILY, dto(" water ", " 喝水 "), "ulid-1");

        ScheduleRecord saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER);
        assertThat(saved.getFamilyId()).isEqualTo(FAMILY);
        assertThat(saved.getItemKey()).isEqualTo("water");
        assertThat(saved.getItemName()).isEqualTo("喝水");
        assertThat(saved.getClientKey()).isEqualTo("ulid-1");
        assertThat(saved.getRecordedAt()).isNotNull();
        assertThat(view).containsEntry("id", 101L).containsEntry("created", true)
                .containsEntry("itemKey", "water")
                .containsEntry("itemName", "喝水");
        assertThat((String) view.get("recordedAt")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    @Test
    void backfillKeepsOccurrenceSeparateFromCreationAndMatchesOnlyTheExactSecond() {
        LocalDateTime at = LocalDate.now().minusMonths(1).atTime(10, 15, 23);
        ScheduleRecordDTO dto = dto("water", "喝水");
        dto.setRecordedAt(at);
        ArgumentCaptor<ScheduleRecord> saved = ArgumentCaptor.forClass(ScheduleRecord.class);
        Map<String, Object> view = service.create(USER, FAMILY, dto, "past-water");

        verify(mapper).findLatestByItemBetween(USER, "water", at, at);
        verify(mapper).insert(saved.capture());
        assertThat(saved.getValue().getRecordedAt()).isEqualTo(at);
        assertThat(saved.getValue().getCreatedAt()).isAfter(at);
        assertThat(saved.getValue().getClientKey()).isEqualTo("past-water");
        assertThat(view).containsEntry("created", true);
    }

    @Test
    void backfillRecognizesExactDuplicateAndClientReplayWithoutAllowingUndo() {
        LocalDateTime at = LocalDate.now().minusDays(1).atTime(10, 15);
        ScheduleRecordDTO dto = dto("water", "喝水");
        dto.setRecordedAt(at);
        ScheduleRecord existing = record(59L, "water", "喝水", at);
        when(mapper.findLatestByItemBetween(USER, "water", at, at)).thenReturn(existing);
        when(mapper.findByClientKey(USER, "retry")).thenReturn(existing);

        assertThat(service.create(USER, FAMILY, dto, "other")).containsEntry("id", 59L).containsEntry("created", false);
        assertThat(service.create(USER, FAMILY, dto, "retry")).containsEntry("id", 59L).containsEntry("created", false);
        verify(mapper).findLatestByItemBetween(USER, "water", at, at);
        verify(mapper, never()).insert(any(ScheduleRecord.class));
    }

    @Test
    void backfillRejectsFutureAndUnsupportedDatesBeforeLookingUpAnOccurrence() {
        ScheduleRecordDTO dto = dto("water", "喝水");
        dto.setRecordedAt(LocalDateTime.now().plusMinutes(1));
        assertCode(() -> service.create(USER, FAMILY, dto, null), ResultCode.BAD_REQUEST);
        dto.setRecordedAt(LocalDateTime.of(999, 12, 31, 23, 59));
        assertCode(() -> service.create(USER, FAMILY, dto, null), ResultCode.BAD_REQUEST);
        verify(mapper, never()).findLatestByItemBetween(any(), any(), any(), any());
        verify(mapper, never()).insert(any(ScheduleRecord.class));
    }

    @Test
    void createReturnsExistingWhenClientKeyAlreadyUsed() {
        ScheduleRecord existing = record(55L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 14, 32));
        when(mapper.findByClientKey(USER, "ulid-dup")).thenReturn(existing);

        Map<String, Object> view = service.create(USER, FAMILY, dto("water", "喝水"), "ulid-dup");

        assertThat(view).containsEntry("id", 55L).containsEntry("recordedAt", "2026-10-30 14:32:00");
        verify(mapper, never()).insert(any(ScheduleRecord.class));
    }

    @Test
    void createReturnsRecentRecordWithinTwoSeconds() {
        ScheduleRecord recent = record(56L, "water", "喝水", LocalDateTime.now());
        when(mapper.findLatestByItemBetween(eq(USER), eq("water"), any(), any())).thenReturn(recent);

        Map<String, Object> view = service.create(USER, FAMILY, dto("water", "喝水"), "ulid-new");

        assertThat(view).containsEntry("id", 56L).containsEntry("created", false);
        verify(mapper, never()).insert(any(ScheduleRecord.class));
    }

    @Test
    void createFallsBackToExistingOnConcurrentDuplicateKey() {
        ScheduleRecord existing = record(57L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 14, 32));
        when(mapper.findByClientKey(USER, "ulid-race"))
                .thenReturn(null)   // 第一次查无
                .thenReturn(existing); // 冲突后回查命中
        when(mapper.insert(any(ScheduleRecord.class))).thenThrow(new DuplicateKeyException("uk_sched_rec_client"));

        Map<String, Object> view = service.create(USER, FAMILY, dto("water", "喝水"), "ulid-race");

        assertThat(view).containsEntry("id", 57L).containsEntry("created", false);
    }

    @Test
    void createValidatesPayload() {
        assertCode(() -> service.create(USER, FAMILY, dto("water", " "), null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.create(USER, FAMILY, dto(" ", "喝水"), null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.create(USER, FAMILY, dto("water", "名".repeat(51)), null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.create(USER, FAMILY, dto("k".repeat(65), "喝水"), null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.create(USER, FAMILY, dto("water", "喝水"), "c".repeat(65)), ResultCode.BAD_REQUEST);
        assertCode(() -> service.create(USER, FAMILY, null, null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.create(null, FAMILY, dto("water", "喝水"), null), ResultCode.UNAUTHORIZED);
        verify(mapper, never()).insert(any(ScheduleRecord.class));
    }

    // ---------------------------------------------------------------- updateTime / delete:本人独占

    @Test
    void updateTimeRejectsOthersRecordAsNotFound() {
        when(mapper.selectOwned(9L, USER)).thenReturn(null);

        assertCode(() -> service.updateTime(USER, 9L, LocalDateTime.now().minusHours(1)), ResultCode.NOT_FOUND);
        verify(mapper, never()).updateRecordedAt(any(), any(), any());
    }

    @Test
    void updateTimeRejectsFutureAndNull() {
        assertCode(() -> service.updateTime(USER, 1L, null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.updateTime(USER, 1L, LocalDateTime.now().plusMinutes(10)), ResultCode.BAD_REQUEST);
        verify(mapper, never()).selectOwned(any(), any());
    }

    @Test
    void updateTimeWritesAndReturnsNewTime() {
        ScheduleRecord existing = record(9L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 14, 32));
        when(mapper.selectOwned(9L, USER)).thenReturn(existing);
        LocalDateTime target = LocalDateTime.of(2026, 10, 30, 8, 5, 0);

        Map<String, Object> view = service.updateTime(USER, 9L, target);

        verify(mapper).updateRecordedAt(9L, USER, target);
        assertThat(view).containsEntry("id", 9L).containsEntry("recordedAt", "2026-10-30 08:05:00");
    }

    @Test
    void deleteOnlyDeletesOwnRecord() {
        when(mapper.selectOwned(9L, USER)).thenReturn(null);
        assertCode(() -> service.delete(USER, 9L), ResultCode.NOT_FOUND);
        verify(mapper, never()).deleteOwned(any(), any());

        when(mapper.selectOwned(10L, USER)).thenReturn(record(10L, "water", "喝水", LocalDateTime.now()));
        service.delete(USER, 10L);
        verify(mapper).deleteOwned(10L, USER);
    }

    // ---------------------------------------------------------------- list / report

    @Test
    void listDefaultsToLastSevenDaysAndNormalizesBlankItemKey() {
        LocalDate today = LocalDate.now();
        when(mapper.selectRange(eq(USER), eq(today.minusDays(6).atStartOfDay()),
                eq(today.plusDays(1).atStartOfDay()), eq(null))).thenReturn(List.of());

        List<Map<String, Object>> result = service.list(USER, null, null, "  ");

        assertThat(result).isEmpty();
        verify(mapper).selectRange(USER, today.minusDays(6).atStartOfDay(), today.plusDays(1).atStartOfDay(), null);
    }

    @Test
    void reportZeroFillsDaysAndAggregatesItemsByCountWithLatestName() {
        LocalDate from = LocalDate.of(2026, 10, 28);
        LocalDate to = LocalDate.of(2026, 10, 31);
        when(mapper.selectRange(USER, from.atStartOfDay(), to.plusDays(1).atStartOfDay(), null)).thenReturn(List.of(
                record(5L, "water", "喝水", LocalDateTime.of(2026, 10, 31, 15, 0)),
                record(4L, "water", "多喝水", LocalDateTime.of(2026, 10, 30, 10, 0)),
                record(3L, "walk", "散步", LocalDateTime.of(2026, 10, 30, 9, 0)),
                record(2L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 8, 0))));

        Map<String, Object> report = service.report(USER, from, to, null);

        assertThat(report).containsEntry("from", "2026-10-28")
                .containsEntry("to", "2026-10-31")
                .containsEntry("total", 4)
                .containsEntry("activeDays", 2)
                .containsEntry("lastRecordedAt", "2026-10-31 15:00:00");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> days = (List<Map<String, Object>>) report.get("days");
        assertThat(days).hasSize(4);
        assertThat(days).extracting(m -> m.get("date"))
                .containsExactly("2026-10-28", "2026-10-29", "2026-10-30", "2026-10-31");
        assertThat(days).extracting(m -> m.get("count")).containsExactly(0, 0, 3, 1);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) report.get("items");
        assertThat(items).hasSize(2);
        // 次数多的在前;名称取最新一条记录的快照(喝水 15:00 晚于 多喝水 10:00)
        assertThat(items.get(0)).containsEntry("itemKey", "water")
                .containsEntry("itemName", "喝水")
                .containsEntry("count", 3)
                .containsEntry("lastRecordedAt", "2026-10-31 15:00:00");
        assertThat(items.get(1)).containsEntry("itemKey", "walk")
                .containsEntry("itemName", "散步").containsEntry("count", 1);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> records = (List<Map<String, Object>>) report.get("records");
        assertThat(records).extracting(m -> m.get("id")).containsExactly(5L, 4L, 3L, 2L);
    }

    @Test
    void reportPassesItemKeyFilterToQuery() {
        LocalDate day = LocalDate.of(2026, 10, 30);
        when(mapper.selectRange(USER, day.atStartOfDay(), day.plusDays(1).atStartOfDay(), "water"))
                .thenReturn(List.of(record(3L, "water", "喝水", LocalDateTime.of(2026, 10, 30, 14, 32))));

        Map<String, Object> report = service.report(USER, day, day, " water ");

        assertThat(report).containsEntry("total", 1).containsEntry("activeDays", 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) report.get("items");
        assertThat(items).hasSize(1);
    }

    @Test
    void reportOnEmptyRangeStillReturnsZeroFilledDays() {
        LocalDate day = LocalDate.of(2026, 10, 30);
        when(mapper.selectRange(USER, day.atStartOfDay(), day.plusDays(1).atStartOfDay(), null)).thenReturn(List.of());

        Map<String, Object> report = service.report(USER, day, day, null);

        assertThat(report).containsEntry("total", 0)
                .containsEntry("activeDays", 0)
                .containsEntry("lastRecordedAt", null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> days = (List<Map<String, Object>>) report.get("days");
        assertThat(days).hasSize(1);
        assertThat(days.get(0)).containsEntry("date", "2026-10-30").containsEntry("count", 0);
    }

    @Test
    void rangeValidation() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        when(mapper.selectRange(any(), any(), any(), any())).thenReturn(List.of());
        assertCode(() -> service.report(USER, from, from.plusDays(366), null), ResultCode.BAD_REQUEST);
        assertThat(service.report(USER, from, from.plusDays(365), null)).containsKey("days");
        assertCode(() -> service.report(USER, from, from.minusDays(1), null), ResultCode.BAD_REQUEST);
        assertCode(() -> service.report(USER, from, null, null), ResultCode.BAD_REQUEST);
    }

    private void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ResultCode expected) {
        assertThatThrownBy(call).isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(expected.getCode()));
    }
}
