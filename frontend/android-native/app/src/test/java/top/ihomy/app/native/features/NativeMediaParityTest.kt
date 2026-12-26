package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.ihomy.app.nativeclient.features.album.albumDateTime
import top.ihomy.app.nativeclient.features.album.photoShareUrl
import top.ihomy.app.nativeclient.features.album.shareId
import top.ihomy.app.nativeclient.features.chat.ChatPickItem
import top.ihomy.app.nativeclient.features.chat.buildChatCardPayload
import top.ihomy.app.nativeclient.features.cinema.CinemaMediaWork
import top.ihomy.app.nativeclient.features.cinema.CinemaSeason
import top.ihomy.app.nativeclient.features.cinema.resumeSeason

class NativeMediaParityTest {
    private val series = CinemaMediaWork(
        type = "Series",
        seasons = listOf(CinemaSeason(seasonNumber = 1), CinemaSeason(seasonNumber = 2)),
        episodes = listOf(
            CinemaMediaWork(id = "4", seasonNumber = 1),
            CinemaMediaWork(id = "a".repeat(32), seasonNumber = 2),
        ),
    )

    @Test fun resumeSelectsEpisodeSeasonButDoesNotOverrideManualChanges() {
        assertEquals(2, series.resumeSeason("a".repeat(32), null))
        assertEquals(1, series.resumeSeason("a".repeat(32), 1))
        assertEquals(1, series.resumeSeason("missing", 99))
        assertNull(CinemaMediaWork(type = "Movie").resumeSeason("unknown", null))
    }

    @Test fun photoCardsUseSiteRelativeLinksWithTheWebPhotoKey() {
        val link = photoShareUrl("/album/shared/sample", 3)
        assertEquals("/album/shared/sample?p=" + shareId(3), link)
        val card = ChatPickItem(objType = "PHOTO", objId = "3", title = "照片", sub = "", url = link, cover = "")
        val payload = checkNotNull(buildChatCardPayload(card))
        assertEquals("\"$link\"", payload["url"].toString())
        assertNull(buildChatCardPayload(card.copy(url = "https://invalid.example$link")))
    }

    @Test fun localAlbumTimestampKeepsSeconds() {
        assertEquals("2026/1/5 08:04:03", albumDateTime("2026-01-05T08:04:03"))
        assertEquals("", albumDateTime(null))
        assertEquals("", albumDateTime("unknown"))
    }
}
