package top.ihomy.app.nativeclient.features.tools

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapSaveQueueTest {
    @Test fun openingAndApplyingFamilyDataDoNotWrite() = runBlocking {
        val queue = MindMapSaveQueue()
        queue.acceptRemote()
        assertTrue(queue.flush { error("读取远端不应保存") })
        queue.edit()
        assertTrue(queue.dirty)
        queue.acceptRemote()
        assertFalse(queue.dirty)
    }

    @Test fun backAndSaveWaitForTheLastEditWithoutDuplicateOverwrite() = runBlocking {
        val queue = MindMapSaveQueue()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val sent = mutableListOf<Pair<Long, Boolean>>()
        queue.edit()
        val save = async {
            queue.flush(overwrite = true) { force ->
                sent += queue.revision to force
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        queue.edit()
        queue.edit()
        val back = async { queue.flush { error("不能并发写入") } }
        yield()
        assertFalse(back.isCompleted)
        release.complete(Unit)
        assertTrue(save.await())
        assertTrue(back.await())
        assertEquals(listOf(1L to true, 3L to false), sent)
        assertFalse(queue.dirty)
    }

    @Test fun failedWriteKeepsTheDraftAndDoesNotPermitLeaving() = runBlocking {
        val queue = MindMapSaveQueue()
        queue.edit()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val save = async {
            runCatching {
                queue.flush {
                    entered.complete(Unit)
                    release.await()
                    error("409")
                }
            }.isFailure
        }
        entered.await()
        val back = async { queue.flush { error("不能隐式覆盖冲突") } }
        yield()
        release.complete(Unit)
        assertTrue(save.await())
        assertFalse(back.await())
        assertTrue(queue.dirty)
        assertTrue(queue.flush { assertFalse(it) })
        assertFalse(queue.dirty)
    }
}
