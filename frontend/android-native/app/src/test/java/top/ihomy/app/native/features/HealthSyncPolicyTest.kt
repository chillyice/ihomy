package top.ihomy.app.nativeclient.features

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.features.health.HealthConnectReader
import top.ihomy.app.nativeclient.features.health.HealthDataManager

class HealthSyncPolicyTest {
    @Test fun manifestDeclaresEveryRequestedReadPermission() {
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        HealthDataManager.permissionsFor(HealthConnectReader.GROUPS, true).forEach { permission ->
            assertTrue(permission, manifest.contains('"' + permission + '"'))
        }
    }

    @Test fun backgroundIsRequestedSeparately() {
        val background = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        val groups = listOf("ACTIVITY")
        assertFalse(background in HealthDataManager.permissionsFor(groups))
        assertTrue(background in HealthDataManager.permissionsFor(groups, true))
        assertEquals(setOf(background), HealthDataManager.permissionsFor(emptyList(), true))
    }

    @Test fun partialGrantsOnlyEnableMatchingGroups() {
        val groups = listOf("ACTIVITY", "SLEEP", "BODY")
        val steps = HealthPermission.getReadPermission(StepsRecord::class)
        assertEquals(listOf("ACTIVITY"), HealthConnectReader.readableGroups(groups, setOf(steps)))
        assertTrue(HealthConnectReader.readableGroups(groups, emptySet()).isEmpty())
        assertTrue(HealthConnectReader.readableGroups(groups, setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)).isEmpty())
    }

    @Test fun automaticRefreshRequiresSameAccountAndWaitsAnHour() {
        val last = 1000L
        assertFalse(HealthDataManager.refreshDue("1", "2", 0, last))
        assertFalse(HealthDataManager.refreshDue("", "", 0, last))
        assertFalse(HealthDataManager.refreshDue("1", "1", last, last + 3599999))
        assertTrue(HealthDataManager.refreshDue("1", "1", last, last + 3600000))
        assertTrue(HealthDataManager.refreshDue("1", "1", 0, last))
    }
}
