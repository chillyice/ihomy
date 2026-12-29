package top.ihomy.app.nativeclient.features.web

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HostedPageWatchTest {
    @Test fun onlyGameChildrenAndLightLabCanAskToClose() {
        for (page in listOf("/games/2048", "/games/room/2", "/games/web/18", "/tools/light-lab")) {
            assertEquals(page, true, canReturnFromHostedPage(page))
        }
        for (page in listOf("/games", "/games/", "/games-extra/2048", "/login", "/other", "/tools/light-lab/x")) {
            assertEquals(page, false, canReturnFromHostedPage(page))
        }
    }

    @Test fun missingCallbackOffersRetryThenFailsOnce() = runTest {
        val events = mutableListOf<String>()
        launch { watchHostedPage({ true }, { events += "retry" }, { events += "timeout" }) }
        advanceTimeBy(12_000)
        assertEquals(emptyList<String>(), events)
        runCurrent()
        assertEquals(listOf("retry"), events)
        advanceTimeBy(63_000)
        assertEquals(listOf("retry"), events)
        advanceUntilIdle()
        assertEquals(listOf("retry", "timeout"), events)
    }

    @Test fun completedPageIsNeverReplacedByTimeout() = runTest {
        var loading = true
        var offered = false
        launch { watchHostedPage({ loading }, { offered = true }, { error("不应覆盖已绘制的页面") }) }
        advanceTimeBy(33_000)
        loading = false
        advanceUntilIdle()
        assertEquals(true, offered)
    }

    @Test fun retryAndNavigationInvalidatePendingCallbacks() = runTest {
        var navigation = 1
        val old = launch {
            watchHostedPage({ navigation == 1 }, { error("已换页") }, { error("已换页") })
        }
        runCurrent()
        navigation = 2
        val replacement = launch {
            watchHostedPage({ true }, { error("已退出") }, { error("已退出") })
        }
        runCurrent()
        replacement.cancel()
        advanceUntilIdle()
        assertEquals(true, old.isCompleted)
    }
}
