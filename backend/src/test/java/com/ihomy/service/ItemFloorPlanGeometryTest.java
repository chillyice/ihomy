package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.FloorPlanGeometryDTO;
import com.ihomy.dto.FloorPlanGeometryDTO.FurnitureChange;
import com.ihomy.dto.FloorPlanGeometryDTO.RoomChange;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Room;
import com.ihomy.mapper.FurnitureMapper;
import com.ihomy.mapper.HouseMapper;
import com.ihomy.mapper.ItemMapper;
import com.ihomy.mapper.RoomMapper;
import com.ihomy.service.access.ContentAccessService;
import com.ihomy.service.access.ViewerScope;
import jakarta.validation.Validation;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

class ItemFloorPlanGeometryTest {
    private static final ViewerScope VIEWER = ViewerScope.of(8L, 42L, false);
    private static final String TRIANGLE = """
            [{"x":-4.25,"y":0},{"x":500,"y":0},{"x":0,"y":300}]
            """.trim();
    private static final RoomChange ROOM = new RoomChange(10L, TRIANGLE);
    private static final FurnitureChange DESK = new FurnitureChange(
            20L, new BigDecimal("-1"), new BigDecimal("0.12"), BigDecimal.ONE, BigDecimal.TEN, 11L);
    private final RoomMapper rooms = mock(RoomMapper.class);
    private final FurnitureMapper furniture = mock(FurnitureMapper.class);
    private final HouseShareService shares = mock(HouseShareService.class);
    private final ItemService service = new ItemService(mock(HouseMapper.class), rooms, furniture,
            mock(ItemMapper.class), mock(ContentAccessService.class), shares);

    @BeforeAll
    static void initMetadata() {
        var builder = new MapperBuilderAssistant(new MybatisConfiguration(), "floor-plan");
        TableInfoHelper.initTableInfo(builder, Room.class);
        TableInfoHelper.initTableInfo(builder, Furniture.class);
    }

    @BeforeEach
    void grant() {
        House house = new House();
        house.setId(1L);
        house.setFamilyId(2L);
        when(shares.requireWritable(1L, VIEWER)).thenReturn(house);
    }

    private Room room(long id, long houseId, int floor) {
        Room r = new Room();
        r.setId(id);
        r.setHouseId(houseId);
        r.setFamilyId(2L);
        r.setFloor(floor);
        r.setGeometry(TRIANGLE);
        return r;
    }

    private Furniture desk(Long roomId) {
        Furniture f = new Furniture();
        f.setId(20L);
        f.setRoomId(roomId);
        f.setFamilyId(2L);
        return f;
    }

    private void save(List<RoomChange> walls, List<FurnitureChange> objects) {
        service.saveFloorPlanGeometry(VIEWER, new FloorPlanGeometryDTO(1L, -1, walls, objects));
    }

    private void reject(List<RoomChange> walls, List<FurnitureChange> objects, ResultCode expected) {
        assertThatThrownBy(() -> save(walls, objects))
                .isInstanceOf(BizException.class)
                .extracting(t -> ((BizException) t).getCode()).isEqualTo(expected.getCode());
        verify(rooms, never()).updateById(anyCollection());
        verify(furniture, never()).updateById(anyCollection());
    }

    @Test
    void sharedHouseSavesLinkedRoomsAndFurnitureWithoutOverwritingOtherColumns() {
        when(furniture.selectList(any())).thenReturn(List.of(desk(10L)));
        when(rooms.selectList(any())).thenReturn(List.of(room(10, 1, -1), room(11, 1, -1)));
        save(List.of(ROOM, new RoomChange(11L, TRIANGLE)), List.of(DESK));

        verify(shares).requireWritable(1L, VIEWER);
        verify(rooms).selectList(any());
        verify(furniture).selectList(any());
        Room a = new Room();
        a.setId(10L);
        a.setGeometry(TRIANGLE);
        Room b = new Room();
        b.setId(11L);
        b.setGeometry(TRIANGLE);
        verify(rooms).updateById(List.of(a, b));
        Furniture patch = new Furniture();
        patch.setId(20L);
        patch.setRoomId(11L);
        patch.setX(DESK.x());
        patch.setY(DESK.y());
        patch.setW(DESK.w());
        patch.setH(DESK.h());
        verify(furniture).updateById(List.of(patch));
    }

    @Test
    void rejectsUnsharedHouseBeforeLookingUpObjects() {
        when(shares.requireWritable(1L, VIEWER)).thenThrow(new BizException(ResultCode.NOT_FOUND));
        reject(List.of(ROOM), List.of(DESK), ResultCode.NOT_FOUND);
        verifyNoInteractions(rooms, furniture);
    }

    @Test
    void rejectsMissingOrForeignRoom() {
        when(rooms.selectList(any())).thenReturn(List.of(), List.of(room(10, 3, -1)), List.of(room(10, 1, 0)));
        for (int i = 0; i < 3; i++) reject(List.of(ROOM), null, ResultCode.NOT_FOUND);
    }

    @Test
    void rejectsCrossFloorMoveForBothSourceAndDestinationBeforeUpdatingWalls() {
        when(furniture.selectList(any())).thenReturn(List.of(desk(10L)));
        when(rooms.selectList(any())).thenReturn(
                List.of(room(10, 1, -1), room(11, 1, 1)),
                List.of(room(10, 1, 0), room(11, 1, -1)));
        reject(List.of(ROOM), List.of(DESK), ResultCode.NOT_FOUND);
        reject(null, List.of(DESK), ResultCode.NOT_FOUND);
    }

    @Test
    void rejectsMissingUnplacedOrOtherFamilyFurniture() {
        Furniture foreign = desk(10L);
        foreign.setFamilyId(7L);
        when(furniture.selectList(any())).thenReturn(List.of(), List.of(desk(null)), List.of(foreign));
        for (int i = 0; i < 3; i++) reject(List.of(ROOM), List.of(DESK), ResultCode.NOT_FOUND);
    }

    @Test
    void rejectsDuplicatesEmptyRequestsAndInvalidGeometry() {
        reject(null, null, ResultCode.BAD_REQUEST);
        reject(List.of(ROOM, ROOM), null, ResultCode.BAD_REQUEST);
        reject(null, List.of(DESK, DESK), ResultCode.BAD_REQUEST);
        for (String invalid : List.of("not json", "[]", "[{}, {}, {}]", "null")) {
            reject(List.of(new RoomChange(10L, invalid)), null, ResultCode.BAD_REQUEST);
        }
    }

    @Test
    void controllerValidationRejectsInvalidIdsAndDimensionsButAllowsNegativeCoordinates() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(new FloorPlanGeometryDTO(1L, -1, List.of(ROOM), List.of(DESK)))).isEmpty();
            FurnitureChange invalid = new FurnitureChange(-2L, null, DESK.y(), BigDecimal.ZERO, DESK.h(), 0L);
            assertThat(validator.validate(new FloorPlanGeometryDTO(1L, -1,
                    List.of(new RoomChange(0L, TRIANGLE)), List.of(invalid)))).hasSize(5);
        }
    }

    @Test
    void aPieceCrossingOutsideTheTargetMustNotBeSaved() {
        when(furniture.selectList(any())).thenReturn(List.of(desk(10L)));
        when(rooms.selectList(any())).thenReturn(List.of(room(10, 1, -1), room(11, 1, -1)));
        var invalid = new FurnitureChange(20L, DESK.x(), new BigDecimal("-0.123"), DESK.w(), DESK.h(), 11L);
        reject(List.of(ROOM), List.of(invalid),ResultCode.BAD_REQUEST);
    }

    @Test
    void storageFailurePropagatesForTransactionRollback() {
        when(furniture.selectList(any())).thenReturn(List.of(desk(10L)));
        when(rooms.selectList(any())).thenReturn(List.of(room(10, 1, -1), room(11, 1, -1)));
        when(furniture.updateById(anyCollection())).thenThrow(new IllegalStateException("write failed"));
        assertThatThrownBy(() -> save(List.of(ROOM), List.of(DESK))).isInstanceOf(IllegalStateException.class);
        verify(rooms).updateById(anyCollection());
    }
}
