package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.FloorPlanGeometryDTO.RoomChange;
import com.ihomy.dto.FloorPlanReshapeDTO;
import com.ihomy.dto.ItemLevelDTO;
import com.ihomy.dto.FloorPlanReshapeDTO.Target;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Item;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ViewerScope;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ItemFloorPlanReshapeTest {
    private static final ViewerScope VIEWER = ViewerScope.of(8L, 42L, false);
    private static final String WHOLE = rectangle(0, 100);
    private static final String LEFT = rectangle(0, 50);
    private static final String RIGHT = rectangle(50, 100);
    private static final RoomChange SOURCE = new RoomChange(10L, WHOLE);
    private static final FloorPlanReshapeDTO SPLIT = new FloorPlanReshapeDTO(
            1L, -1, List.of(SOURCE), List.of(new Target("A", LEFT), new Target("B", RIGHT)));
    private static final FloorPlanReshapeDTO MERGE = new FloorPlanReshapeDTO(
            1L, -1, List.of(new RoomChange(10L, LEFT), new RoomChange(11L, RIGHT)), List.of(new Target("AB", WHOLE)));

    private final RoomMapper rooms = mock(RoomMapper.class);
    private final FurnitureMapper furniture = mock(FurnitureMapper.class);
    private final ItemMapper items = mock(ItemMapper.class);
    private final HouseShareService shares = mock(HouseShareService.class);
    private final ContentAccessService access = mock(ContentAccessService.class);
    private final ItemService service = new ItemService(mock(HouseMapper.class), rooms, furniture, items, access, shares);

    private static String rectangle(int x, int end) {
        return """
                [{"x":%d,"y":0},{"x":%d,"y":0},{"x":%d,"y":100},{"x":%d,"y":100}]
                """.formatted(x, end, end, x).trim();
    }

    private static Room room(long id, String geometry) {
        Room r = new Room();
        r.setId(id);
        r.setHouseId(1L);
        r.setFloor(-1);
        r.setFamilyId(2L);
        r.setNote("keep");
        r.setGeometry(geometry);
        return r;
    }

    private static Item item(long id, long roomId, String x) {
        Item i = new Item();
        i.setId(id);
        i.setRoomId(roomId);
        i.setFamilyId(2L);
        i.setVisibility("FAMILY");
        i.setCreatedBy(7L);
        i.setNote("keep");
        if (x != null) {
            i.setRelX(new BigDecimal(x));
            i.setRelY(BigDecimal.ZERO);
        }
        return i;
    }

    @BeforeAll
    static void metadata() {
        var builder = new MapperBuilderAssistant(new MybatisConfiguration(), "reshape");
        TableInfoHelper.initTableInfo(builder, Room.class);
        TableInfoHelper.initTableInfo(builder, Furniture.class);
        TableInfoHelper.initTableInfo(builder, Item.class);
    }

    @BeforeEach
    void grant() {
        var h = new House();
        h.setId(1L);
        h.setFamilyId(2L);
        when(shares.requireWritable(eq(1L), any())).thenReturn(h);
        when(rooms.selectList(any())).thenReturn(List.of(room(10, WHOLE)));
        when(rooms.insert(any(Room.class))).thenAnswer(call -> {
            Room added = call.getArgument(0);
            added.setId(11L);
            return 1;
        });
    }

    @Test
    void singleCabinetPreviewAndLockIncludeOnlyItsRoomAndRecheckVisibility() {
        var impact = new PlanImpact(rooms, furniture, items, service, shares);
        var house = shares.requireWritable(1L, VIEWER);
        house.setPlanVersion(5L);
        var parent = room(10, LEFT);
        parent.setName("玄关");
        var other = room(11, RIGHT);
        other.setName("厨房");
        var cabinet = new Furniture();
        cabinet.setId(20L);
        cabinet.setFamilyId(2L);
        cabinet.setRoomId(10L);
        var key = item(30, 10, null);
        key.setRoomId(null);
        key.setFurnitureId(20L);
        when(furniture.selectList(any())).thenReturn(List.of(cabinet));
        when(items.selectList(any())).thenReturn(List.of(key));
        when(rooms.selectList(any())).thenReturn(List.of(parent, other))
                .thenReturn(List.of(parent, other)).thenReturn(List.of(parent))
                .thenReturn(List.of(parent, other));
        var move = new ItemLevelDTO();
        move.setHouseId(1L);
        move.setFloor(-1);
        move.setAction("LIBRARY");
        move.setFurnitureId(20L);
        move.setExpectedPlanVersion(5L);

        var affected = impact.preview(VIEWER, move);
        assertThat(affected.get("rooms")).isEqualTo(List.of(java.util.Map.of("id",10L,"name","玄关")));
        assertThat(affected.get("itemCount")).isEqualTo(1);
        assertThat(affected.get("scatterCount")).isEqualTo(0L);
        move.setPreviewId((String) affected.get("previewId"));
        assertThat(impact.check(house, VIEWER, move).roomIds()).containsExactly(10L);

        key.setVisibility("PRIVATE");
        assertThatThrownBy(() -> impact.preview(VIEWER, move)).isInstanceOf(BizException.class)
                .hasMessage("当前不能完成这一调整，请刷新后再试");
    }

    @Test
    void splitPreservesZeroAnchorAndMovesFurnitureByCenterWithAttachedItems() {
        Furniture desk = new Furniture();
        desk.setId(20L);
        desk.setRoomId(10L);
        desk.setFamilyId(2L);
        desk.setX(BigDecimal.valueOf(40));
        desk.setY(BigDecimal.TEN);
        desk.setW(BigDecimal.valueOf(40));
        desk.setH(BigDecimal.TEN);
        when(furniture.selectList(any())).thenReturn(List.of(desk));
        Item attached = item(30, 10, "0.12");
        attached.setFurnitureId(20L);
        Item right = item(31, 10, "0.75");
        Item left = item(32, 10, "0");
        Item unplaced = item(33, 10, null);
        when(items.selectList(any())).thenReturn(List.of(attached, right, left, unplaced));

        service.reshapeFloorPlan(VIEWER, SPLIT);

        verify(rooms).updateById(argThat((Room r) -> r.getId() == 10L && r.getNote() == null && LEFT.equals(r.getGeometry())));
        verify(rooms).insert(argThat((Room r) -> r.getFamilyId() == 2L && r.getCreatedBy() == 8L && RIGHT.equals(r.getGeometry())));
        Furniture moved = new Furniture();
        moved.setId(20L);
        moved.setRoomId(11L);
        verify(furniture).updateById(List.of(moved));
        verify(items).update(org.mockito.ArgumentMatchers.isNull(), any(com.baomidou.mybatisplus.core.conditions.Wrapper.class));
        verify(items).updateById(List.of(patch(31, 11, "0.5000"),
                patch(32, 10, "0.0000"), patch(33, 10, null)));
        verify(rooms, never()).deleteById(any(Long.class));
    }

    private static Item patch(long id, long roomId, String x) {
        Item i = new Item();
        i.setId(id);
        i.setRoomId(roomId);
        i.setLocationVersion(1L);
        if (x != null) {
            i.setRelX(new BigDecimal(x));
            i.setRelY(new BigDecimal("0.0000"));
        }
        return i;
    }

    @Test
    void mergeKeepsRequestOrderMovesUnplacedFurnitureAndReanchorsBothSides() {
        when(rooms.selectList(any())).thenReturn(List.of(room(11, RIGHT), room(10, LEFT)));
        Furniture unplaced = new Furniture();
        unplaced.setId(20L);
        unplaced.setFamilyId(2L);
        unplaced.setRoomId(11L);
        when(furniture.selectList(any())).thenReturn(List.of(unplaced));
        when(items.selectList(any())).thenReturn(List.of(item(30, 10, "0.5"), item(31, 11, "0.5"), item(32, 11, null)));
        service.reshapeFloorPlan(VIEWER, MERGE);
        var order = inOrder(rooms, furniture, items);
        order.verify(rooms).updateById(argThat((Room r) -> r.getId() == 10L && WHOLE.equals(r.getGeometry())));
        Furniture moved = new Furniture();
        moved.setId(20L);
        moved.setRoomId(10L);
        order.verify(furniture).updateById(List.of(moved));
        order.verify(items).updateById(List.of(patch(30, 10, "0.2500"), patch(31, 10, "0.7500"), patch(32, 10, null)));
        order.verify(rooms).deleteById(11L);
    }

    @Test
    void privateDependencyBlocksBothSharedAndUnauthorizedLocalEditorsBeforeAnyWrite() {
        Item hidden = item(30, 10, "0.7");
        hidden.setVisibility(DictConst.VIS_PRIVATE);
        when(items.selectList(any())).thenReturn(List.of(hidden));
        for (var viewer : List.of(VIEWER, ViewerScope.of(8L, 2L, false))) {
            assertThatThrownBy(() -> service.reshapeFloorPlan(viewer, SPLIT))
                    .isInstanceOf(BizException.class)
                    .extracting(t -> ((BizException) t).getCode()).isEqualTo(ResultCode.NOT_FOUND.getCode());
        }
        verify(rooms, never()).updateById(any(Room.class));
        verify(rooms, never()).insert(any(Room.class));
        verify(items, never()).updateById(anyCollection());
    }

    @Test
    void staleGeometryOrForeignFloorCannotOverwriteExistingShape() {
        Room other = room(10, WHOLE);
        other.setFloor(1);
        when(rooms.selectList(any())).thenReturn(List.of(room(10, LEFT)), List.of(other));
        reject(SPLIT, ResultCode.CONFLICT);
        reject(SPLIT, ResultCode.NOT_FOUND);
        verifyNoInteractions(items);
    }

    @Test
    void rejectsGapsOverlapsDuplicateRoomAndSelfIntersection() {
        for (String invalid : List.of(rectangle(51, 100), rectangle(40, 100),
                """
                [{"x":50,"y":0},{"x":100,"y":100},{"x":50,"y":100},{"x":100,"y":0}]
                """)) {
            reject(new FloorPlanReshapeDTO(1L, -1, List.of(SOURCE), List.of(new Target("A", LEFT), new Target("B", invalid))),
                    ResultCode.BAD_REQUEST);
        }
        reject(new FloorPlanReshapeDTO(1L, -1, List.of(SOURCE, SOURCE), MERGE.targets()), ResultCode.BAD_REQUEST);
        verifyNoInteractions(items);
    }

    @Test
    void writeFailureDoesNotReachSourceDeletion() {
        when(rooms.selectList(any())).thenReturn(List.of(room(10, LEFT), room(11, RIGHT)));
        when(items.selectList(any())).thenReturn(List.of(item(31, 11, "0.5")));
        when(items.updateById(anyCollection())).thenThrow(new IllegalStateException("write failed"));
        assertThatThrownBy(() -> service.reshapeFloorPlan(VIEWER, MERGE)).isInstanceOf(IllegalStateException.class);
        verify(rooms, never()).deleteById(any(Long.class));
    }

    private void reject(FloorPlanReshapeDTO dto, ResultCode code) {
        assertThatThrownBy(() -> service.reshapeFloorPlan(VIEWER, dto))
                .isInstanceOf(BizException.class)
                .extracting(t -> ((BizException) t).getCode()).isEqualTo(code.getCode());
        verify(rooms, never()).updateById(any(Room.class));
    }
}
