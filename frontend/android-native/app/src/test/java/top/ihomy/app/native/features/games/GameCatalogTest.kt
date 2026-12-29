package top.ihomy.app.nativeclient.features.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.features.main.NativeRoute
import top.ihomy.app.nativeclient.features.main.NativeRoutes
import top.ihomy.app.nativeclient.features.settings.FeatureGates
import top.ihomy.app.nativeclient.features.settings.isPathEnabled

class GameCatalogTest {
    @Test fun onlyExplicitFeaturesOpenTheWebView() {
        val stack = mutableListOf<NativeRoute>()
        fun open(path: String) = NativeRoutes.push(stack, NativeRoutes.routeFor(path, ""))
        open("/games/")
        open("/games?category=PUZZLE")
        open("/games/2048")
        assertEquals(NativeRoute.Web("/games/2048", ""), stack.removeAt(stack.lastIndex))
        assertEquals(NativeRoute.Games("PUZZLE"), stack.removeAt(stack.lastIndex))
        assertEquals(listOf(NativeRoute.Games()), stack)
        for (path in listOf("/games?manage=1", "/games/room/8", "/games/2048?match=1", "/games/embed/bubble", "/games/homestead")) {
            assertEquals(NativeRoute.Web(path, ""), NativeRoutes.routeFor(path, ""))
        }
        assertEquals(NativeRoute.Web("/ops", "运维管理"), NativeRoutes.routeFor("/games", "", pureOps = true))
    }

    @Test fun childAndModuleGatesMatchTheCatalog() {
        val gates = FeatureGates(mapOf("game:homestead" to "adult", "game:embermoon" to "off"), "child")
        assertFalse(isPathEnabled(gates, "/games/embermoon"))
        assertFalse(isPathEnabled(gates, "/games/homestead"))
        assertTrue(isPathEnabled(gates, "/games/2048"))
        assertEquals(BUILTIN_GAMES.size, BUILTIN_GAMES.distinctBy { it.path }.size)
        val hidden = FeatureGates(mapOf("games" to "off"), "normal")
        for (game in BUILTIN_GAMES) assertFalse(isPathEnabled(hidden, game.path))
    }

    @Test fun importedGamesAlwaysUseInternalPlayerPaths() {
        val game = ApiEnvelopeParser.json.decodeFromString<LibraryGame>(
            """{"id":7,"name":"家庭游戏","type":"LINK","linkUrl":"https://example.invalid","category":" puzzle "}""",
        )
        assertEquals("/games/web/7?category=PUZZLE", game.card()?.path)
        assertEquals("/games/play/7?category=OTHER", game.copy(type = "DESKTOP", category = "???").card()?.path)
        assertNull(game.copy(id = 0).card())
        val room = GameRoom(3, "配对", "WAITING")
        assertEquals("/games/room/3", room.path)
        assertTrue(room.active)
        assertTrue(room.copy(status = "PLAYING").active)
        assertFalse(room.copy(status = "ENDED").active)
    }
}
