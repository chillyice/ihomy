package top.ihomy.app.nativeclient.features

import org.junit.Assert.assertEquals
import org.junit.Test
import top.ihomy.app.nativeclient.features.blog.blogColumnSplit

class BlogColumnTest {
    @Test
    fun readsDownTheFirstColumnAndBalancesShortDrafts() {
        assertEquals(0, blogColumnSplit(emptyList(), 16))
        assertEquals(1, blogColumnSplit(listOf(88), 16))
        assertEquals(3, blogColumnSplit(List(5) { 200 }, 16))
        assertEquals(2, blogColumnSplit(listOf(200, 200, 200, 200, 120), 16))
        assertEquals(1, blogColumnSplit(listOf(350, 110, 110, 110), 12))
    }
}
