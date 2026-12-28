package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.ItemDTO;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.Item;
import com.ihomy.entity.Room;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

class ItemLocationsTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void kitchenAndMapStoreTheSameLocalTimeAndRequestDigest() {
        var space = json.readValue("{\"storedAt\":\"2026-03-01 12:00:00\"}", ItemDTO.class);
        assertThat(space.getStoredAt()).isEqualTo(java.time.LocalDateTime.of(2026, 3, 1, 12, 0));
        for (String value : List.of("2026-03-01T12:00:00", "2026-03-01T12:00:00.000", "2026-03-01T12:00")) {
            var iso = json.readValue(json.writeValueAsString(Map.of("storedAt", value)), ItemDTO.class);
            assertThat(json.writeValueAsString(iso)).isEqualTo(json.writeValueAsString(space));
        }
        assertThatThrownBy(() -> json.readValue("{\"storedAt\":\"2026-02-31T12:00:00\"}", ItemDTO.class))
                .isInstanceOf(RuntimeException.class);
    }
    private static final String NOTCH = """
        [{"x":0,"y":0},{"x":150,"y":0},{"x":150,"y":150},{"x":250,"y":150},
        {"x":250,"y":0},{"x":400,"y":0},{"x":400,"y":300},{"x":0,"y":300}]
        """;

    private Room room() {
        Room r = new Room();
        r.setId(8L); r.setGeometry(NOTCH); r.setFloor(0);
        return r;
    }

    private ItemDTO pin(String x, String y) {
        ItemDTO d = new ItemDTO();
        d.setRoomId(8L);
        d.setMarkSource("MANUAL");
        d.setRelX(x == null ? null : new BigDecimal(x));
        d.setRelY(y == null ? null : new BigDecimal(y));
        return d;
    }

    @Test
    void manualBoundaryAndCenterAreDifferentFromOldUnknownCenter() {
        Item i = new Item();
        ItemLocations.apply(json,i,pin("0","0"),null,room(),true);
        assertThat(i.getRelX()).isEqualByComparingTo("0");
        assertThat(i.getMarkSource()).isEqualTo("MANUAL");
        ItemLocations.apply(json,i,pin("0.5","0.5"),null,room(),true);
        assertThat(i.getRelY()).isEqualByComparingTo(".5");
        ItemDTO old = pin("0.5","0.5");
        old.setMarkSource(null);
        ItemLocations.apply(json,i,old,null,room(),true);
        assertThat(i.getMarkSource()).isEqualTo("NONE");
        assertThat(i.getRelY()).isNull();
    }

    @Test
    void invalidPinIncludesOneMissingAxisAndPointInConcavity() {
        for (var d : List.of(pin(".5",null),pin(null,".5"),pin("1.1","0"),pin(".5",".2")))
            assertThatThrownBy(() -> ItemLocations.apply(json,new Item(),d,null,room(),true)).isInstanceOf(BizException.class);
    }

    @Test
    void editMetadataDoesNotMoveAndReplacementClearsTheOldPoint() {
        Item item = new Item();
        ItemLocations.apply(json,item,pin("0",".725"),null,room(),true);
        item.setId(20L);
        ItemDTO update = new ItemDTO();
        update.setNote("new");
        ItemLocations.apply(json,item,update,null,room(),false);
        assertThat(item.getRelX()).isEqualByComparingTo("0");
        assertThat(item.getRelY()).isEqualByComparingTo(".725");
        update.setFurnitureId(6L);
        update.setRoomId(8L);
        ItemLocations.apply(json,item,update,null,null,true);
        assertThat(item.getFurnitureId()).isEqualTo(6);
        assertThat(item.getRoomId()).isNull();
        assertThat(item.getRelY()).isNull();
        assertThat(item.getMarkSource()).isEqualTo("NONE");
    }

    @Test
    void boxWithAllCornersInsideCanStillCrossANotch() {
        Furniture f = new Furniture();
        f.setX(BigDecimal.TEN); f.setY(BigDecimal.ZERO);
        f.setW(BigDecimal.valueOf(300)); f.setH(BigDecimal.TEN);
        assertThatThrownBy(() -> ItemLocations.validatePlacement(json,f,room())).isInstanceOf(BizException.class);
        f.setY(BigDecimal.valueOf(150));
        ItemLocations.validatePlacement(json,f,room());
    }

    @Test
    void quantizesInwardAtTopLeftAndBottomRightWithoutResizingOrCrossingWalls() {
        Room target = room();
        target.setGeometry("""
                [{"x":-65.217,"y":21.144},{"x":884.437,"y":21.144},
                 {"x":884.437,"y":782.2988891601562},{"x":-65.217,"y":782.2988891601562}]
                """);
        Furniture f = new Furniture();
        f.setX(new BigDecimal("844.437"));
        f.setY(new BigDecimal("702.2988891601562"));
        f.setW(BigDecimal.valueOf(40));
        f.setH(BigDecimal.valueOf(80));
        ItemLocations.validatePlacement(json, f, target);
        assertThat(f.getX()).isEqualByComparingTo("844.43");
        assertThat(f.getY()).isEqualByComparingTo("702.29");
        assertThat(f.getW()).isEqualByComparingTo("40");
        assertThat(f.getH()).isEqualByComparingTo("80");

        f.setX(new BigDecimal("-65.217"));
        f.setY(new BigDecimal("21.144"));
        ItemLocations.validatePlacement(json, f, target);
        assertThat(f.getX()).isEqualByComparingTo("-65.21");
        assertThat(f.getY()).isEqualByComparingTo("21.15");

        f.setY(new BigDecimal("702.30"));
        assertThatThrownBy(() -> ItemLocations.validatePlacement(json, f, target)).isInstanceOf(BizException.class);
    }

    @Test
    void versionAndFamilyMustMatch() {
        ItemLocations.requireVersion(0L,0L);
        assertThatThrownBy(() -> ItemLocations.requireVersion(0L,1L)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> ItemLocations.sameFamily(1L,2L)).isInstanceOf(BizException.class);
    }

    @Test
    void partialLayerPatchPreservesMetadataFloorZeroAndNegativeFloor() {
        var config = new LinkedHashMap<String,Object>();
        config.put("other","keep");
        config.put("-1",Map.of("rulers",List.of(),"scale",180));
        config.put("floorOrder", List.of(0,-1));
        PlanLevels.patch(config,-1,Map.of("opacity",.7));
        assertThat(PlanLevels.order(config,List.of(room()))).containsExactly(0,-1);
        assertThat(config.get("other")).isEqualTo("keep");
        assertThat(config.get("-1")).isEqualTo(Map.of("rulers",List.of(),"scale",180,"opacity",.7));
        assertThatThrownBy(() -> PlanLevels.patch(config,-1,Map.of("scale",0))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> PlanLevels.checkedJson(json,"not json")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> PlanLevels.checkedJson(json,"{\"note\":\""+"家".repeat(22000)+"\"}")).isInstanceOf(BizException.class);
    }
}
