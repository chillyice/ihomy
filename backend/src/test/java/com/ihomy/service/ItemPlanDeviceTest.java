package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.IotPlanCommandDTO;
import com.ihomy.entity.House;
import com.ihomy.entity.IotConfig;
import com.ihomy.entity.IotDevice;
import com.ihomy.entity.Room;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.IotDeviceMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ViewerScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 覆盖户型图设备控制的服务层边界，测试不打开任何网络连接。 */
class ItemPlanDeviceTest {
    private final HouseMapper houses = mock(HouseMapper.class);
    private final RoomMapper rooms = mock(RoomMapper.class);
    private final IotDeviceMapper devices = mock(IotDeviceMapper.class);
    private final HomeAssistantService ha = mock(HomeAssistantService.class);
    private final IotLiveFeed feed = mock(IotLiveFeed.class);
    private final ObjectMapper json = new ObjectMapper();
    private final IotPlanService plans = new IotPlanService(houses, rooms, devices, ha, feed, new IotPlanUpdates(), json);
    private final ViewerScope owner = ViewerScope.of(82L, 3L, true);
    private final IotConfig source = new IotConfig();
    private final Room study = new Room();
    private final IotDevice desk = device(13, "light.desk");
    private final IotDevice group = device(14, "scene.reading");
    private final IotPlanCommandDTO on = new IotPlanCommandDTO(42L, -1, 21L, 9L, 5L, "turn_on", Map.of());

    private static IotDevice device(long id, String key) {
        IotDevice d = new IotDevice();
        d.setId(id);
        d.setFamilyId(3L);
        d.setEntityId(key);
        d.setDomain(key.substring(0, key.indexOf('.')));
        d.setName(key);
        d.setEnabled(1);
        d.setState("off");
        d.setAnchorVersion(5L);
        return d;
    }

    @BeforeEach void setUp() {
        ReflectionTestUtils.setField(plans, "planControl", true);
        ReflectionTestUtils.setField(plans, "layoutWrites", true);
        var house = new House();
        house.setId(42L);
        house.setFamilyId(3L);
        house.setPlanVersion(9L);
        study.setId(21L);
        study.setName("书房");
        study.setFamilyId(3L);
        study.setHouseId(42L);
        study.setFloor(-1);
        study.setMountVersion(4L);
        study.setGeometry("""
                [{"x":0,"y":0},{"x":400,"y":0},{"x":400,"y":300},{"x":0,"y":300}]
                """);
        desk.setPlanAnchor(json.writeValueAsString(
                new IotPlanService.Anchor(42, 21, 4, .45, .6, 2.2, "light.desk", 5L)));
        group.setState("unknown");
        group.setStateAttrs(json.writeValueAsString(Map.of("members", List.of("light.desk"))));
        when(houses.selectById(42L)).thenReturn(house);
        when(rooms.selectById(21L)).thenReturn(study);
        when(rooms.selectList(any())).thenReturn(List.of(study));
        when(devices.selectList(any())).thenReturn(List.of(desk, group));
        when(devices.selectByIds(List.of(13L))).thenReturn(List.of(desk));
        when(ha.find(3L)).thenReturn(source);
        when(ha.requireReady(3L)).thenReturn(source);
        when(ha.requireDevice(owner, 13L, null)).thenReturn(desk);
        when(ha.requireDevice(owner, 14L, null)).thenReturn(group);
        when(ha.refresh(source, group)).thenReturn(true);
        when(ha.view(desk)).thenAnswer(invocation -> new LinkedHashMap<>(Map.of("id", 13L, "state", desk.getState())));
        when(feed.follow(source)).thenReturn("live");
    }

    private Map<String, Object> snapshot() {
        return plans.snapshot(owner, 42, -1, true, true);
    }

    private Map<String, Object> scene(long version) {
        return plans.scene(owner, 14, 42, -1, List.of(13L), 9, Map.of(13L, version));
    }

    @Test void collaborationAndGuestCannotSubscribeToAnotherFamily() {
        var collaborator = ViewerScope.of(91L, 7L, true);
        assertThrows(BizException.class, () -> plans.snapshot(collaborator, 42, -1, true, true));
        assertThrows(BizException.class, () -> plans.watch(collaborator, 42, -1, "", true, true));
        assertThrows(BizException.class, () -> plans.snapshot(ViewerScope.guest(3L), 42, -1, false, false));
        verifyNoInteractions(feed, devices);
    }

    @Test void renamingTheRoomKeepsTheAnchorButAReshapedRoomRequiresReview() {
        study.setName("工作室");
        var before = snapshot();
        assertTrue(before.get("devices").toString().contains("工作室"));
        assertEquals(1, ((List<?>) before.get("scenes")).size());
        study.setMountVersion(5L);
        var after = snapshot();
        assertEquals(List.of(), after.get("devices"));
        assertEquals(List.of(), after.get("scenes"));
        assertTrue(after.get("choices").toString().contains("review=true"));
        assertNotEquals(before.get("stamp"), after.get("stamp"));
        assertThrows(BizException.class, () -> plans.command(owner, 13, on));
        verify(ha, never()).invoke(any(), any(), any(), any(), any());
    }

    @Test void verifyPerformsOneReadAndDoesNotConfirmOldCachedStateOnFailure() {
        desk.setState("on");
        when(ha.refresh(source, desk)).thenReturn(false, true);
        var first = plans.verify(owner, 13, on);
        assertEquals(false, first.get("confirmed"));
        assertEquals(false, first.get("observed"));
        verify(ha).refresh(source, desk);
        assertEquals(true, plans.verify(owner, 13, on).get("confirmed"));
        verify(ha, never()).invoke(any(), any(), any(), any(), any());
    }

    @Test void failedCommandReleasesItsClaimAndRejectsADuplicateWhileInFlight() {
        when(ha.invoke(owner, source, desk, "turn_on", Map.of())).thenAnswer(invocation -> {
            assertThrows(BizException.class, () -> plans.command(owner, 13, on));
            throw new IllegalStateException("test service interrupted");
        }).thenReturn(Map.of("confirmed", true));
        assertThrows(IllegalStateException.class, () -> plans.command(owner, 13, on));
        assertEquals(true, plans.command(owner, 13, on).get("confirmed"));
        verify(ha, times(2)).invoke(owner, source, desk, "turn_on", Map.of());
    }

    @Test void firstSceneActivationRequiresCurrentMembersAndAnOwner() {
        assertThrows(BizException.class, () -> plans.scene(ViewerScope.of(27L, 3L, false),
                14, 42, -1, List.of(13L), 9L, Map.of(13L, 5L)));
        assertThrows(BizException.class, () -> scene(4L));
        var accepted = scene(5L);
        assertEquals(true, accepted.get("invoked"));
        assertNotEquals(true, accepted.get("confirmed"));
        group.setStateAttrs(json.writeValueAsString(Map.of("members", List.of("light.desk", "light.another"))));
        assertEquals(List.of(), snapshot().get("scenes"));
        assertThrows(BizException.class, () -> scene(5L));
        verify(ha, times(1)).invoke(owner, source, group, "turn_on", Map.of());
    }

    @Test void controlSwitchRetainsTheDrawingAndDeviceReadout() {
        ReflectionTestUtils.setField(plans, "planControl", false);
        var result = snapshot();
        assertEquals(1, ((List<?>) result.get("devices")).size());
        assertEquals(false, result.get("control"));
        assertEquals(List.of(), result.get("scenes"));
        assertThrows(BizException.class, () -> plans.command(owner, 13, on));
        assertThrows(BizException.class, () -> plans.verify(owner, 13, on));
        assertThrows(BizException.class, () -> scene(5L));
        verify(ha, never()).invoke(any(), any(), any(), any(), any());
        verify(ha, never()).refresh(any(), any());
    }
}
