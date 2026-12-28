package com.ihomy.service;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ItemLocationInfoTest {
    private final Map<Long,FloorPlanShape> rooms = Map.of(2L,new FloorPlanShape(new ObjectMapper(),
            """
            [{"x":0,"y":0},{"x":300,"y":0},{"x":300,"y":150},
             {"x":400,"y":150},{"x":400,"y":300},{"x":0,"y":300}]
            """));
    private Map<String,Object> at(Object... fields) {
        Map<String,Object> data = new HashMap<>(Map.of("can_map",1,"can_edit",1,"room_id",2L));
        for (int i = 0; i < fields.length; i+=2) data.put((String)fields[i],fields[i+1]);
        return ItemLocationInfo.describe(data,rooms,Map.of(4L,2L));
    }

    @Test void distinguishesOriginAndLegacyCenterFromAnExplicitCenter() {
        for (double d : new double[]{0,.5,1}) {
            assertEquals("point",at("mark_source","MANUAL","rel_x",d,"rel_y",d).get("location_level"));
            assertEquals("room",at("rel_x",d,"rel_y",d).get("location_level"));
        }
        assertEquals("room",at("mark_source","MANUAL","rel_x",0).get("location_level"));
        assertEquals("room",at().get("location_level"));
    }

    @Test void rejectsNotchAndMarksItForReview() {
        var row = at("mark_source","MANUAL","rel_x",.88,"rel_y",.2);
        assertEquals("room",row.get("location_level"));
        assertEquals(true,row.get("check_mark"));
    }

    @Test void neverPlacesTheItemAtAnUnverifiedCabinetCenter() {
        assertEquals("text",at("furniture_id",4,"furniture_placed",0,"room_id",3).get("location_level"));
        assertEquals("furniture",at("furniture_id",4,"furniture_placed",1).get("location_level"));
        var outside = at("furniture_id",5,"furniture_placed",1);
        assertEquals("room",outside.get("location_level"));
        assertEquals(true,outside.get("outside"));
        assertEquals("room",at("furniture_id",6,"furniture_placed",0).get("location_level"));
        assertEquals("text",at("room_id",3).get("location_level"));
    }

    @Test void circleSummaryExposesNoReviewFlags() {
        var row = at("can_map",0,"can_edit",0);
        assertEquals("text",row.get("location_level"));
        assertFalse(row.containsKey("check_mark"));
        assertFalse(row.containsKey("outside"));
    }
}
