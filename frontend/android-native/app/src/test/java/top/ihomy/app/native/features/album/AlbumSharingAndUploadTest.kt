package top.ihomy.app.nativeclient.features.album

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.io.InputStream

class AlbumSharingAndUploadTest {
    @get:Rule val folder = TemporaryFolder()

    private val photo = PhotoRow(id = 3, albumId = 12, url = "/files/pictures/a.jpg", visibility = "PUBLIC")
    private val album = AlbumRow(id = 12, visibility = "PUBLIC", shareToken = "example")

    @Test fun publicLinksKeepWebPhotoKeyAndIgnoreSignedCovers() {
        val base = albumShareBase(album)
        val card = requireNotNull(photoShareDestination(base, photo))
        assertEquals("/album/shared/example?p=" + shareId(3), card.path)
        assertEquals(base + "?p=" + shareId(3), card.publicLink)
        assertEquals(photo.url, card.cover)
        val guest = photo.copy(albumId = null, visibility = null, url = "/api/storage/file-signed?example=1")
        val publicCard = requireNotNull(photoShareDestination(base, guest))
        assertEquals(card.path, publicCard.path)
        assertEquals("", publicCard.cover)
        assertEquals(base, albumShareBase(album.copy(visibility = null, type = "public")))
    }

    @Test fun privatePhotosAndAlbumsDoNotCreateCardsEvenWithAnOldToken() {
        val privateAlbum = album.copy(visibility = "PRIVATE", type = "public")
        assertNull(photoShareDestination(albumShareBase(privateAlbum), photo))
        assertNull(photoShareDestination(albumShareBase(album), photo.copy(visibility = "PRIVATE")))
        assertNull(photoShareDestination("", photo))
        assertTrue(albumShareBase(album.copy(shareToken = "../example")).isEmpty())
    }

    @Test fun familyAndCirclePhotosOpenUnderCurrentPermissions() {
        for (visibility in listOf("FAMILY", "CIRCLE")) {
            val base = albumShareBase(album.copy(visibility = visibility))
            val restricted = photo.copy(visibility = visibility)
            for (origin in listOf(base, albumShareBase(album))) {
                val card = requireNotNull(photoShareDestination(origin, restricted))
                assertEquals("/album/12?p=" + shareId(3), card.path)
                assertNull(card.publicLink)
                assertEquals("", card.cover)
                assertFalse(card.path.contains(album.shareToken!!))
            }
            assertNull(photoShareDestination(base, photo.copy(albumId = 99L)))
        }
    }

    @Test fun resumingUsesBothAccountAndFamilyButRejectsOldResponsesAndUnownedTasks() {
        val initial = AlbumSyncOwner(8, 20, 1)
        val otherFamily = initial.copy(familyId = 21, generation = 2)
        val otherAccount = initial.copy(userId = 9)
        val returned = initial.copy(generation = 3)
        val persisted = mapOf("ihomy:syncTasks" to "91", initial.storageKey to "41,42,41,0,-3,bad")
        assertEquals(setOf(41L, 42L), pendingAlbumTasks(initial, persisted::get))
        assertTrue(pendingAlbumTasks(otherFamily, persisted::get).isEmpty())
        assertTrue(pendingAlbumTasks(otherAccount, persisted::get).isEmpty())
        assertEquals(initial.storageKey, returned.storageKey)
        assertNotEquals(initial, returned)
        assertEquals(setOf(41L, 42L), pendingAlbumTasks(returned, persisted::get))
        assertEquals("91", persisted["ihomy:syncTasks"])
    }

    @Test fun livePhotoPairsMatchTheServerWithoutCountingClipsAsPhotos() {
        val image = AlbumUploadFile("dcim/IMG_0142.HEIC", "image/heic")
        val clip = AlbumUploadFile("img_0142.MOV", "application/octet-stream")
        val other = AlbumUploadFile("flower.jpg", "image/jpeg")
        assertEquals(2, expectedAlbumPhotos(listOf(clip, image, other)))
        assertEquals(1, expectedAlbumPhotos(listOf(image, AlbumUploadFile("IMG_0142", "video/quicktime"))))
        verifyAlbumUpload(2, 2)
        assertTrue(runCatching { verifyAlbumUpload(2, 1) }.isFailure)
        assertTrue(runCatching { verifyAlbumUpload(1, 0) }.isFailure)
    }

    @Test fun videosAreNeverSilentlyDiscarded() {
        val image = AlbumUploadFile("A.jpg", "image/jpeg")
        val clip = AlbumUploadFile("a.mov", "video/quicktime")
        val orphan = AlbumUploadFile("another.mp4", null)
        for (batch in listOf(listOf(clip), listOf(image, orphan), listOf(image, clip, clip), listOf(image, image, clip))) {
            assertTrue(runCatching { expectedAlbumPhotos(batch) }.exceptionOrNull() is IllegalStateException)
        }
    }

    @Test fun oneUnreadableFileAbortsTheBatchAndRemovesOnlyItsCopies() = runBlocking {
        val original = folder.newFile("album_existing.upload").apply { writeText("original") }
        var submitted = false
        val error = runCatching {
            AlbumUploadCache(folder.root).useCopies {
                stage(0) { original.inputStream() }
                stage(1) {
                    object : InputStream() {
                        override fun read(): Int = throw IOException("unavailable")
                    }
                }
                submitted = true
            }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException && error.message.orEmpty().contains("第 2 个"))
        assertFalse(submitted)
        assertEquals(listOf(original), folder.root.listFiles()!!.toList())
        assertEquals("original", original.readText())
    }

    @Test fun cancellationAndEmptyFilesLeaveNoCacheCopies() = runBlocking {
        val ready = CompletableDeferred<Unit>()
        val upload = launch {
            AlbumUploadCache(folder.root).useCopies {
                val copy = stage(0) { "photo".byteInputStream() }
                assertEquals("photo", copy.readText())
                ready.complete(Unit)
                awaitCancellation()
            }
        }
        ready.await()
        upload.cancelAndJoin()
        assertTrue(folder.root.listFiles()!!.isEmpty())
        assertTrue(runCatching {
            AlbumUploadCache(folder.root).useCopies { stage(0) { "".byteInputStream() } }
        }.isFailure)
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }
}
