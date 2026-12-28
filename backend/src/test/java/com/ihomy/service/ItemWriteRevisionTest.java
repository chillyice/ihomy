package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.HouseShareDTO;
import com.ihomy.dto.RoomDTO;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Room;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class ItemWriteRevisionTest {
    private final String requestId = UUID.randomUUID().toString();
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void stopOldClientsAtTheFirstStepButKeepSingleStockWrites() {
        var old = ItemWriteRevision.of(null);
        for (String action : List.of("ROOM_NEW", "FURNITURE_NEW", "DRAW", "PLACE", "CONFIG", "LEVELS",
                "ROOM_DELETE", "FURNITURE_DELETE", "GEOMETRY", "RESHAPE", "UNDO", "PLACEMENT", "LOCATIONS")) {
            assertThatThrownBy(() -> old.requireSupported(action, true)).isInstanceOf(BizException.class)
                    .hasMessageContaining("升级");
        }
        for (String action : List.of("ITEM_NEW", "ITEM_EDIT", "ITEM_DELETE", "TAKE")) old.requireSupported(action, false);
        assertThatThrownBy(() -> old.requireSupported("HOUSE_NEW", false)).isInstanceOf(BizException.class);
        var current = new ItemWriteRevision(requestId, 7L, null);
        assertThatThrownBy(() -> current.requireSupported("ITEM_NEW", false)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> current.requireSupported("CONFIG", true)).isInstanceOf(BizException.class);
        current.requireSupported("PLACEMENT", true);
    }

    @Test
    void houseSharesUseTheVersionOfTheHouseThatWasOpened() {
        House h = new House();
        h.setId(41L);
        h.setPlanVersion(8L);
        var intent = new HouseShareDTO();
        intent.setFamilyIds(List.of());
        intent.setRequestId(requestId);
        intent.setExpectedPlanVersions(Map.of(41L, 7L));
        var revision = ItemWriteRevision.of(intent);
        revision.requireSupported("HOUSE_SHARES", true);
        assertThatThrownBy(() -> revision.check(List.of(h))).isInstanceOf(BizException.class);
        h.setPlanVersion(7L);
        revision.check(List.of(h));
    }

    @Test
    void equalRevisionOfDifferentHouseIsNotASubstitute() {
        House h = new House();
        h.setId(41L);
        h.setPlanVersion(7L);
        var known = new ItemWriteRevision(requestId, 7L, Map.of(42L, 7L));
        assertThatThrownBy(() -> known.check(List.of(h))).isInstanceOf(BizException.class);
        new ItemWriteRevision(requestId, 7L, null).check(List.of(h));
        new ItemWriteRevision(requestId, null, Map.of(41L, 7L)).check(List.of(h));
        h.setPlanVersion(8L);
        assertThatThrownBy(() -> new ItemWriteRevision(requestId, 7L, null).check(List.of(h)))
                .isInstanceOf(BizException.class);
    }

    @Test
    void metadataCannotReplaceGeometryOrBypassFloorPreview() {
        var old = ItemWriteRevision.of(null);
        var dto = new RoomDTO();
        Room source = new Room();
        source.setId(100L);
        source.setHouseId(2L);
        source.setFloor(-1);
        assertThat(old.roomChange(source, dto)).isNull();
        dto.setFloor(0);
        assertThatThrownBy(() -> old.roomChange(source, dto)).isInstanceOf(BizException.class);
        dto.setPreviewId("proof");
        var current = new ItemWriteRevision(requestId, 0L, null);
        var change = current.roomChange(source, dto);
        assertThat(change.getAction()).isEqualTo("MOVE_ROOMS");
        assertThat(change.getTargetFloor()).isZero();
        assertThat(change.getFloor()).isEqualTo(-1);
        assertThat(change.getRoomIds()).containsExactly(100L);
        assertThat(change.getPreviewId()).isEqualTo("proof");
        dto.setGeometry("[]");
        assertThatThrownBy(() -> current.roomChange(source, dto)).isInstanceOf(BizException.class);
        dto.setGeometry(null);
        dto.setHouseId(3L);
        assertThatThrownBy(() -> current.roomChange(source, dto)).isInstanceOf(BizException.class);
    }

    @Test
    void roomAndFurnitureKeepTheirPhysicalSizeWhenMovingAcrossScales() {
        House house = new House();
        house.setFloorPlans("{\"0\":{\"scale\":150},\"-1\":{\"scale\":100}}");
        Room a = new Room();
        a.setId(11L);
        a.setGeometry("[{\"x\":0,\"y\":0},{\"x\":200,\"y\":0},{\"x\":0,\"y\":100}]");
        Furniture f = new Furniture();
        f.setId(1L);
        f.setX(BigDecimal.TEN);
        f.setY(BigDecimal.ZERO);
        f.setW(BigDecimal.valueOf(120));
        f.setH(BigDecimal.valueOf(30));
        var state = new PlanImpact.Relations(List.of(a), List.of(f, new Furniture()), List.of());
        var transfer = PlanTransfer.project(json, house, -1, 0, state);
        assertThat(json.readTree(transfer.outlines().get(11L)).get(1).path("x").asDouble()).isEqualTo(300);
        assertThat(transfer.furniture()).hasSize(1);
        var moved = transfer.furniture().getFirst();
        assertThat(moved.getW()).isEqualByComparingTo("180");
        assertThat(moved.getH()).isEqualByComparingTo("45");
        assertThat(moved.getX()).isEqualByComparingTo("15");
        assertThat(moved.getY()).isZero();
        assertThat(f.getW()).isEqualByComparingTo("120");
        Room b = new Room();
        b.setName("卧室");
        b.setGeometry("[{\"x\":300,\"y\":0},{\"x\":500,\"y\":0},{\"x\":300,\"y\":100}]");
        a.setName("书房");
        assertThat(transfer.overlaps(json, List.of(a, b))).containsExactly("书房");
        house.setFloorPlans("{\"0\":{\"scale\":0.0001}}");
        assertThatThrownBy(() -> PlanTransfer.project(json, house, -1, 0, state)).isInstanceOf(BizException.class);
    }

    @Test
    void fullSignedFloorRangeAndUnknownSettingsArePreserved() {
        var levels = PlanLevels.parse(json, "{\"-2147483648\":{},\"2147483647\":{},\"2147483648\":\"extra\",\"foo\":false}");
        assertThat(PlanLevels.order(levels,List.of())).containsExactly(Integer.MAX_VALUE, Integer.MIN_VALUE);
        PlanLevels.patch(levels, Integer.MAX_VALUE, Map.of("opacity", .7));
        assertThat(levels).containsEntry("foo",false).containsEntry("2147483648","extra");
    }
}
