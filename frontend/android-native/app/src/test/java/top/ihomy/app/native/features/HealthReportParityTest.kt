package top.ihomy.app.nativeclient.features

import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.ihomy.app.nativeclient.core.net.ApiEnvelopeParser
import top.ihomy.app.nativeclient.core.net.ApiError
import top.ihomy.app.nativeclient.features.health.isExpiredHealthShare
import top.ihomy.app.nativeclient.features.health.HealthReport
import top.ihomy.app.nativeclient.features.health.HealthSharedResponse
import top.ihomy.app.nativeclient.features.health.HealthSleepListResponse
import top.ihomy.app.nativeclient.features.health.HealthSleepStagesResponse
import top.ihomy.app.nativeclient.features.health.hasSyncedData
import top.ihomy.app.nativeclient.features.health.seriesItems

class HealthReportParityTest {
    @Test
    fun onlyMissingShareIsExpired() {
        assertTrue(isExpiredHealthShare(ApiError.Business(404, "not found")))
        assertTrue(isExpiredHealthShare(ApiError.Http(404, "not found")))
        assertFalse(isExpiredHealthShare(ApiError.Transport()))
        assertFalse(isExpiredHealthShare(ApiError.Http(503, "unavailable")))
        assertFalse(isExpiredHealthShare(ApiError.Decoding()))
    }

    private val json = ApiEnvelopeParser.json
    private val night = """{"id":1,"stageLevel":"FULL","sleepDate":"2024-08-03","totalMin":435,"remMin":null}"""
    private val report = """
        {
          "latestDate":"2024-08-03",
          "anchorDate":"2024-08-03",
          "cards":[
            {"id":"sleep_last","hasData":true,"sleep":$night,"stages":[{"stage":"REM","durationMin":35}]},
            {"id":"steps_7d","hasData":true,"items":[{"date":"2024-08-03","value":1325.0}]}
          ]
        }
    """.trimIndent()

    @Test
    fun sleepStageLevelIsTextAndDoesNotDiscardOtherReportCards() {
        val data = json.decodeFromString<HealthReport>(report)
        assertTrue(data.hasSyncedData())
        assertEquals("FULL", data.cards.first().sleep?.stageLevel)
        assertEquals(435, data.cards.first().sleep?.totalMin)
        assertEquals("REM", data.cards.first().stages.single().stage)
        assertEquals(1325.0, data.cards.last().seriesItems().single().value!!, 0.001)
    }

    @Test
    fun sleepListAndDetailsUseSameStageContract() {
        val data = json.decodeFromString<HealthSleepListResponse>("""{"items":[$night,{"id":2,"stageLevel":"NONE"}]}""")
        assertEquals(listOf("FULL", "NONE"), data.items.map { it.stageLevel })
        val stages = json.decodeFromString<HealthSleepStagesResponse>("""{"sleep":$night,"stages":[]}""")
        assertEquals(data.items.first(), stages.sleep)
    }

    @Test
    fun sharedSnapshotKeepsSleepAndActivityCards() {
        val data = json.decodeFromString<HealthSharedResponse>("""{"report":$report,"share":{"includeSensitive":false}}""")
        assertEquals(2, data.report?.cards?.size)
        assertEquals("FULL", data.report?.cards?.first()?.sleep?.stageLevel)
        assertFalse(data.share!!.includeSensitive)
    }

    @Test
    fun emptyDayDoesNotEraseSynchronizationHistory() {
        assertFalse(HealthReport(anchorDate = "2024-08-01").hasSyncedData())
        assertTrue(HealthReport(latestDate = "2024-08-03", anchorDate = "2024-07-30").hasSyncedData())
        assertTrue(json.decodeFromString<HealthReport>("""{"cards":[{"id":"steps_7d","hasData":true}]}""").hasSyncedData())
    }
}
