package com.ihomy.controller;

import com.ihomy.mapper.StoreCaseMapper;
import com.ihomy.mapper.StorePrivacyMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.FamilyPlanService;
import com.ihomy.service.FamilyVisibility;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlanControllerTest {
    private final FamilyPlanService plans = mock(FamilyPlanService.class);
    private final SecurityHelper security = mock(SecurityHelper.class);
    private final StorePrivacyMapper privacy = mock(StorePrivacyMapper.class);
    private final StoreCaseMapper cases = mock(StoreCaseMapper.class);
    private final FamilyVisibility visibility = new FamilyVisibility(security, privacy, cases);
    private final PlanController controller = new PlanController(plans, security, visibility);

    @Test
    void todayFiltersEachSourceAndUndatedTasksWithoutMutatingSharedResults() {
        when(security.current()).thenReturn(new LoginUser(1L, "a", "OWNER", 5L));
        when(privacy.hidden(1, 5)).thenReturn(List.of(2L));
        when(cases.sources(5)).thenReturn(List.of(
                Map.of("kind", "PLAN", "id", 7L, "author", 2L),
                Map.of("kind", "REMINDER", "id", 8L, "author", 2L),
                Map.of("kind", "ANNIVERSARY", "id", 9L, "author", 2L)));
        var visiblePlan = Map.of("id", 8L);
        var visibleReminder = Map.of("id", 7L);
        var sharedEvent = Map.of("id", 7L, "shared", true);
        var visibleChild = Map.of("kind", "PLAN_TASK", "id", 7L, "planId", 8L);
        Map<String,Object> today = Map.of(
                "plans", List.of(Map.of("id", 7L), visiblePlan),
                "reminders", List.of(Map.of("id", 8L), Map.of("id", 10L, "planId", 7L), visibleReminder),
                "events", List.of(Map.of("id", 9L), sharedEvent),
                "undated", List.of(Map.of("kind", "PLAN", "id", 7L),
                        Map.of("kind", "PLAN_TASK", "id", 5L, "planId", 7L), visibleChild));
        when(plans.today(5L)).thenReturn(today);

        var filtered = controller.today().getData();
        assertEquals(List.of(visiblePlan), filtered.get("plans"));
        assertEquals(List.of(visibleReminder), filtered.get("reminders"));
        assertEquals(List.of(sharedEvent), filtered.get("events"));
        assertEquals(List.of(visibleChild), filtered.get("undated"));
        verify(cases).sources(5);
        assertEquals(filtered.get("undated"), visibility.calendar(today).get("undated"));

        when(security.current()).thenReturn(new LoginUser(3L, "b", "MEMBER", 5L));
        assertSame(today, controller.today().getData());
        assertEquals(3, ((List<?>) today.get("undated")).size());
    }

    @Test
    void planListUsesCreatorAndCurrentFamilyOnly() {
        when(security.current()).thenReturn(new LoginUser(1L, "a", "MEMBER", 5L));
        when(privacy.hidden(1, 5)).thenReturn(List.of(2L));
        Map<String,Object> other = Map.of("createdBy", 3L, "tasks", List.of(Map.of("assigneeId", 2L)));
        List<Map<String,Object>> rows = List.of(Map.of("createdBy", 2L), other);
        when(plans.list(5L)).thenReturn(rows);
        when(plans.list(6L)).thenReturn(rows);
        assertEquals(List.of(other), controller.list().getData());

        when(security.current()).thenReturn(new LoginUser(1L, "a", "MEMBER", 6L));
        assertSame(rows, controller.list().getData());
        verifyNoInteractions(cases);
    }
}
