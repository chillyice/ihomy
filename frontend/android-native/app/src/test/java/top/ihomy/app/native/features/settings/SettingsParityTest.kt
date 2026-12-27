package top.ihomy.app.nativeclient.features.settings

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.weather.SolarSlot
import top.ihomy.app.nativeclient.features.weather.SunInfo

class SettingsParityTest {
    @Test
    fun featureGatesUseDeviceModeAndPathBoundaries() {
        val rules = mapOf("blog" to "adult", "weather" to "off", "settings" to "off", "ops" to "off")
        val gates = FeatureGates(rules, "child")
        assertFalse(isPathEnabled(gates, "/blog/23?tab=read#content"))
        assertTrue(isPathEnabled(gates.copy(displayMode = "normal"), "/blog"))
        assertFalse(isPathEnabled(gates, "/weather?city=current"))
        assertTrue(isPathEnabled(gates, "/weathering"))
        assertTrue(isPathEnabled(gates, "/settings?tab=features"))
        assertTrue(isPathEnabled(gates, "/ops"))
    }

    @Test
    fun individualGamesUseTheirActualRoutesAndAlsoHonorParent() {
        val gates = FeatureGates(mapOf(
            "game:solitaire" to "off", "game:eight_ball" to "off", "game:trex" to "adult",
        ), "child")
        assertFalse(isPathEnabled(gates, "/games/cards/klondike"))
        assertFalse(isPathEnabled(gates, "/games/eight-ball"))
        assertFalse(isPathEnabled(gates, "/games/embed/trex"))
        assertTrue(isPathEnabled(gates, "/games/embed/xiangqi"))
        assertTrue(isPathEnabled(gates, "/games"))
        assertFalse(isPathEnabled(gates.copy(values = mapOf("games" to "off")), "/games/embed/xiangqi"))
    }

    @Test
    fun homeAndDisplayLinksKeepPanelAnchors() {
        listOf("weather", "daily").forEach { assertEquals("content", settingsPanelId(it)) }
        listOf("theme", "display", "light", "screensaver").forEach {
            assertEquals("appearance", settingsPanelId(it))
        }
        assertEquals("privacy", settingsPanelId("privacy"))
    }

    @Test
    fun inactivityOnlyCountsFromLastInteractionOrActivation() {
        assertEquals(60_000L, screensaverDelay(80_000L, 0, 80_000L, 1))
        assertEquals(20_000L, screensaverDelay(1L, 40_000L, 80_000L, 1))
        assertEquals(0L, screensaverDelay(1L, 2L, 120_000L, 1))
        assertFalse(protectedStandbyRoute("/settings?tab=appearance"))
        assertTrue(protectedStandbyRoute("/games/cards/spider"))
        assertTrue(protectedStandbyRoute("/blog/18"))
        assertTrue(protectedStandbyRoute("/tools/mindmap/edit?file=17"))
        assertTrue(protectedStandbyRoute("/chat"))
    }

    @Test
    fun privacyRequiresCurrentPolicyAndMatchingUserAndFamily() {
        val policy = buildJsonObject { put("version", POLICY_VERSION); put("dedicated", false) }
        val profile = buildJsonObject { put("userId", 13L); put("familyId", 27L) }
        assertTrue(privacyDataMatches(policy, profile, 13, 27))
        assertFalse(privacyDataMatches(policy, profile, 13, 28))
        assertFalse(privacyDataMatches(policy, profile, 14, 27))
        assertFalse(privacyDataMatches(policy, null, 13, 27))
        val stale = buildJsonObject { put("version", "old"); put("dedicated", false) }
        val wrongMode = buildJsonObject { put("version", POLICY_VERSION); put("dedicated", true) }
        assertFalse(privacyDataMatches(stale, profile, 13, 27))
        assertFalse(privacyDataMatches(wrongMode, profile, 13, 27))
    }

    @Test
    fun receiptSurvivesUncertainServerOutcome() {
        assertTrue(shouldRestoreReceipt(ApiError.Business(400, "invalid password")))
        assertTrue(shouldRestoreReceipt(ApiError.Http(403, "denied")))
        assertFalse(shouldRestoreReceipt(ApiError.Http(408, "timeout")))
        assertFalse(shouldRestoreReceipt(ApiError.Http(502, "gateway")))
        assertFalse(shouldRestoreReceipt(ApiError.Transport()))
        assertFalse(shouldRestoreReceipt(ApiError.Decoding()))
    }

    @Test
    fun tabletEditorsKeepLightWithoutStartingTheScreensaver() {
        for (path in listOf(
            "/library/new", "/library/edit/7", "/blog/edit", "/blog/edit/18", "/diary/edit/2?day=1",
            "/kitchen/recipe/new", "/kitchen/recipe/9/edit", "/share", "/tools/mindmap/edit?file=17",
        )) {
            assertTrue(path, protectedStandbyRoute(path))
            assertTrue(path, ambientAvailable(true, false, false, path))
            assertFalse(path, ambientAvailable(false, false, false, path))
        }
        for (path in listOf(
            "/kitchen/recipe/9", "/blog/18#comments", "/library/4/read/", "/library/read/4",
            "/cinema/19", "/diary/book/4", "/vault", "/chat/9", "/tools/gba", "/games/ludo",
        )) {
            assertTrue(path, protectedStandbyRoute(path))
            assertFalse(path, ambientAvailable(true, false, false, path))
        }
        assertFalse(ambientAvailable(true, false, false, "/tools/light-lab"))
    }

    @Test
    fun ambientEffectsRespectDeviceStateAndRestoreSavedPreferences() {
        assertFalse(ambientAvailable(false, false, false, "/"))
        assertTrue(ambientAvailable(true, false, false, "/"))
        assertTrue(ambientAvailable(false, true, false, "/"))
        assertFalse(ambientAvailable(true, true, true, "/"))
        assertFalse(ambientAvailable(true, false, false, "/cinema/play"))
        assertFalse(ambientAvailable(true, false, false, "/tools/color"))
        assertFalse(ambientAvailable(false, true, false, "/tools/color/?value=red#result"))
        assertTrue(ambientAvailable(true, false, false, "/tools/unit"))
        val prefs = LightPrefs(lampTemp = 23, lampMode = "off", weatherEffectEnabled = false)
        val off = prefs.withEffects(false)
        assertFalse(off.enabled)
        assertEquals(prefs, off.withEffects(true))
        assertTrue(off.copy(shadowEnabled = false, glassEnabled = false, blobsEnabled = false).withEffects(true).enabled)
    }

    @Test
    fun ambientReadsMostRecentSolarSampleByEpoch() {
        val info = SunInfo(slots = listOf(
            SolarSlot(epochMillis = 100L, altitude = -7.0),
            SolarSlot(epochMillis = 300_100L, altitude = 2.0),
        ))
        assertEquals(-7.0, info.positionAt(300_099L)!!.altitude, 0.0001)
        assertEquals(2.0, info.positionAt(300_100L)!!.altitude, 0.0001)
    }
}
