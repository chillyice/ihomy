package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.models.IotDevice
import top.ihomy.app.nativeclient.features.health.shareableCards
import top.ihomy.app.nativeclient.features.iot.iotCanControl
import top.ihomy.app.nativeclient.features.iot.iotNumOf
import top.ihomy.app.nativeclient.features.iot.iotVisibleDevices
import top.ihomy.app.nativeclient.features.vault.vaultWebAddress

class DevicePrivacyParityTest {
    private val light = IotDevice(id = 1, name = "灯", entityId = "light.a", room = "Room A", controllable = true)

    @Test
    fun hiddenDevicesRemainInManagementOnly() {
        val rows = listOf(light, light.copy(id = 2, enabled = false))
        assertEquals(listOf(light), iotVisibleDevices(rows, " ROOM a "))
        assertEquals(listOf(light), iotVisibleDevices(rows, "灯"))
        assertEquals(listOf(light), iotVisibleDevices(rows, ""))
    }

    @Test
    fun commandsRequirePermissionAndDeviceSupport() {
        assertTrue(iotCanControl(light, true))
        assertFalse(iotCanControl(light, false))
        assertFalse(iotCanControl(light.copy(controllable = false), true))
        assertFalse(iotCanControl(light.copy(enabled = false), true))
        assertFalse(iotCanControl(light.copy(entityId = ""), true))
    }

    @Test
    fun historyKeepsBooleanAndMeasurementValuesButRejectsNonFinite() {
        assertEquals(1.0, iotNumOf("open"))
        assertEquals(0.0, iotNumOf("idle"))
        assertEquals(-2.5, iotNumOf(" -2.5 ℃"))
        assertNull(iotNumOf("1e900"))
        assertNull(iotNumOf("unknown"))
    }

    @Test
    fun vaultOpensWebPagesOnly() {
        assertEquals("https://example.test/a", vaultWebAddress(" example.test/a "))
        assertEquals("http://example.test", vaultWebAddress("http://example.test"))
        assertNull(vaultWebAddress("intent://example.test"))
        assertNull(vaultWebAddress("file:///example"))
        assertNull(vaultWebAddress("https://a@example.test"))
    }

    @Test
    fun shareNeverExpandsAnEmptySelectionToDefaultMetrics() {
        val sensitive = listOf("menstrual_7d")
        assertEquals(emptyList<String>(), shareableCards(sensitive, false))
        assertEquals(sensitive, shareableCards(sensitive, true))
        assertEquals(listOf("steps_7d"), shareableCards(sensitive + listOf("steps_7d", "unknown", "steps_7d"), false))
    }
}
