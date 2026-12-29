package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.dto.FurnitureDTO;
import com.ihomy.dto.RoomDTO;
import com.ihomy.entity.Room;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.IotDevice;
import com.ihomy.entity.Item;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ItemSceneTest {
    private final ObjectMapper json = new ObjectMapper();
    private static final String ROOM = """
            [{"x":0,"y":0},{"x":400,"y":0},{"x":400,"y":150},{"x":300,"y":150},{"x":300,"y":300},{"x":0,"y":300}]
            """;

    @Test void cabinetPointRotatesInLocalCoordinatesWithoutDrift() {
        Item point = new Item();
        point.setRelX(new BigDecimal("0.0000"));
        point.setRelY(new BigDecimal("0.1234"));
        Furniture cabinet = new Furniture();
        for (int angle : new int[]{90, 180, 270, 0}) {
            cabinet.setRotation(angle);
            ItemLocations.rotatePin(point, cabinet, false);
            if (angle == 90) {
                assertEquals(new BigDecimal("0.8766"), point.getRelX());
                assertEquals(new BigDecimal("0.0000"), point.getRelY());
            }
            ItemLocations.rotatePin(point, cabinet, true);
            assertEquals(new BigDecimal("0.0000"), point.getRelX());
            assertEquals(new BigDecimal("0.1234"), point.getRelY());
        }
        assertThrows(BizException.class, () -> ItemLocations.rotation(45));
        assertNull(ItemLocations.rotation(null));
    }

    @Test void oldDetailEndpointsCannotSilentlyOverwriteDesignOrDirection() {
        var old = ItemWriteRevision.of(null);
        var room = new RoomDTO();
        room.setDesign("{}");
        assertThrows(BizException.class, () -> old.roomChange(new Room(), room));
        var cabinet = new FurnitureDTO();
        var locked = new ItemWriteScope.Locked(Map.of(), Map.of(), Map.of(14L,new Furniture()), null);
        cabinet.setName("书架");
        assertDoesNotThrow(() -> old.checkDetail("FURNITURE_EDIT", 14L, cabinet, locked));
        cabinet.setRotation(90);
        assertThrows(BizException.class, () -> old.checkDetail("FURNITURE_EDIT", 14L, cabinet, locked));
        var current = new ItemWriteRevision("q", 1L, null);
        assertThrows(BizException.class, () -> current.checkDetail("FURNITURE_EDIT", 14L, cabinet, locked));
        assertNull(current.roomChange(new Room(), room));
    }

    @Test void anchorMustBeInActualPolygonIncludingBoundary() {
        FloorPlanShape shape = new FloorPlanShape(json, ROOM);
        assertTrue(shape.containsRatio(0, 0));
        assertTrue(shape.containsRatio(.75, 1));
        assertFalse(shape.containsRatio(.8, .8));
        assertFalse(shape.containsRatio(Double.NaN, .1));
    }

    @Test void structuralEditsRequireReviewAndInvalidOpeningsAreRefused() {
        String design = """
              {"floor":"walnut","height":2.7,"openings":[
                {"type":"door","edge":0,"offset":0.0,"width":1.0,"sill":0,"height":2.0,"swing":-1},
                {"type":"window","edge":0,"offset":1.5,"width":1.2,"sill":0.8,"height":1.5,"swing":1}]}
              """;
        String output = RoomDesign.checked(json, design, ROOM, 100);
        assertTrue(json.readTree(RoomDesign.review(json, output)).path("review").asBoolean());
        assertThrows(BizException.class, () -> RoomDesign.checked(json, design, ROOM, 200));
        assertThrows(BizException.class, () -> RoomDesign.checked(json, design.replace("1.5","0.5"), ROOM, 100));
        assertThrows(BizException.class, () -> RoomDesign.checked(json, design.replace("2.7","2.1"), ROOM, 100));
        assertThrows(BizException.class, () -> RoomDesign.checked(json, design.replace("window","X"), ROOM, 100));
    }

    @Test void deviceMetadataIsAllowListedAndTimestampKeepsMicroseconds() {
        var state = json.readTree("""
                {"last_updated":"2026-01-01T10:00:00.123456+08:00","attributes":{
                 "brightness":130,"rgb_color":[25,30,40],"current_position":60,
                 "entity_picture":"private","access_token":"sensitive","entity_id":["light.other"]}}
                """);
        var light = json.readTree(IotState.attributes(json,state,"light"));
        assertEquals(130, light.path("brightness").asInt());
        assertEquals(25,light.path("rgb_color").get(0).asInt());
        assertFalse(light.has("entity_picture") || light.has("access_token") || light.has("members"));
        assertEquals(123456L, IotState.micros(state) % 1000000);
        assertNull(IotState.micros(json.createObjectNode()));
    }

    @Test void forbidRetargetAndAmbiguousSceneActions() {
        var device = new IotDevice();
        device.setDomain("light");
        var attrs = json.readTree("{\"brightness\":150}");
        assertThrows(BizException.class, () -> IotState.validate(device,"turn_on", Map.of("area_id","kitchen"),attrs,true));
        assertThrows(BizException.class, () -> IotState.validate(device,"turn_off", Map.of("entity_id","light.other"),attrs,false));
        assertThrows(BizException.class, () -> IotState.validate(device,"toggle", Map.of(),attrs,true));
        assertThrows(BizException.class, () -> IotState.validate(device,"turn_on", Map.of("brightness",256),attrs,true));
        assertDoesNotThrow(() -> IotState.validate(device,"turn_on", Map.of("brightness",150),attrs,true));
        device.setDomain("cover"); device.setDeviceClass("garage");
        assertThrows(BizException.class, () -> IotState.validate(device,"open_cover", Map.of(),attrs,true));
        device.setDeviceClass("curtain");
        assertThrows(BizException.class, () -> IotState.validate(device,"set_cover_position", Map.of("position",40),attrs,true));
    }

    @Test void neverActivatedSceneIsDistinctFromAnUnavailableDevice() {
        var scene = new IotDevice();
        scene.setDomain("scene");
        scene.setState("unknown");
        assertTrue(IotState.sceneAvailable(scene));
        assertFalse(IotState.available(scene.getState()));
        scene.setDomain("light");
        assertFalse(IotState.sceneAvailable(scene));
        scene.setDomain("scene");
        scene.setState("unavailable");
        assertFalse(IotState.sceneAvailable(scene));
        scene.setState(null);
        assertFalse(IotState.sceneAvailable(scene));
        scene.setState("2026-04-04T13:02:01.123456Z");
        assertTrue(IotState.sceneAvailable(scene));
    }

    @Test void confirmationRequiresTheRequestedValue() {
        var attrs = json.readTree("{\"temperature\":24,\"current_position\":65,\"brightness\":123}");
        assertFalse(IotState.matches("open_cover",null,"opening",attrs));
        assertFalse(IotState.matches("open_cover",null,"open",attrs));
        assertTrue(IotState.matches("set_cover_position",Map.of("position",65),"open",attrs));
        assertTrue(IotState.matches("set_temperature",Map.of("temperature",24),"cool",attrs));
        assertFalse(IotState.matches("turn_on",Map.of("brightness",120),"on",attrs));
        assertFalse(IotState.matches("turn_off",null,"unknown",attrs));
    }

    @Test void renamedOrReplacedDeviceRequiresNewAnchor() {
        var device = new IotDevice();
        device.setEntityId("light.desk");
        device.setAnchorVersion(8L);
        var anchor = new IotPlanService.Anchor(1, 2, 0, .5, .5, 1.8, "light.desk", 8L);
        assertTrue(anchor.matches(device));
        device.setEntityId("light.bed");
        assertFalse(anchor.matches(device));
        device.setEntityId("light.desk");
        device.setAnchorVersion(9L);
        assertFalse(anchor.matches(device));
        assertEquals(123456L, IotState.micros(json.readTree("{\"time_fired\":\"2026-04-04T13:02:01.123456Z\"}")) % 1000000);
    }

    @Test void eventSignalIsScopedToFamilyAndAuthorizedDevices() {
        var updates = new IotPlanUpdates();
        var result = updates.listen(1, Set.of(17L, 19L),false);
        updates.signal(2, 17L);
        updates.signal(1, 21L);
        assertFalse(result.hasResult());
        updates.signal(1, 19L);
        assertTrue(result.hasResult());
        assertTrue(updates.listen(1, Set.of(), true).hasResult());
    }
}
