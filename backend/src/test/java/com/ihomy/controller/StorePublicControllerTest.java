package com.ihomy.controller;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StorePublicControllerTest {
    @Test void filingMetadataIsOptionalAndIndependentOfAgreement() {
        var agreement = Map.of("version", "unchanged");
        Map<String,Object> source = Map.of("agreement", agreement);
        assertEquals(source, StorePublicController.publicDetails(source, "", ""));
        assertEquals(source, StorePublicController.publicDetails(source, "鲁ICP备00000000号-1", "<invalid>"));
        var result = StorePublicController.publicDetails(source, " 鲁ICP备00000000号-2A ", "鲁公网安备00000000000000号");
        assertEquals("鲁ICP备00000000号-2A", result.get("appIcp"));
        assertEquals("鲁公网安备00000000000000号", result.get("appPolice"));
        assertSame(agreement, result.get("agreement"));
        assertEquals(1, source.size());
    }
}
