import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.Analysis
import com.nazrul.fxjournal.domain.model.DailyPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AnalysisRulesTest {
    private val up = BULLISH
    private val down = BEARISH

    @Test fun confluenceLevels() {
        assertEquals(Confluence.STRONG_BULLISH, confluence(listOf(up, up, up, up, down)))
        assertEquals(Confluence.STRONG_BEARISH, confluence(listOf(down, down, down, down, null)))
        assertEquals(Confluence.LEAN_BULLISH, confluence(listOf(up, up, down, "Range", null)))
        assertEquals(Confluence.LEAN_BEARISH, confluence(listOf(down, null, null, null, null)))
        assertEquals(Confluence.MIXED, confluence(listOf(up, down, "Range", null, null)))
        assertEquals(Confluence.NONE, confluence(listOf(null, null, null, null, null)))
    }

    private fun analysis(day: String, timeframe: String, trend: String?) =
        Analysis("$day$timeframe", 0, date(day), "XAUUSD", timeframe, trend = trend)

    @Test fun latestTrendAndAlignment() {
        val rows = listOf(
            analysis("2026-03-02", "D", up),
            analysis("2026-03-03", "D", down),
            analysis("2026-03-03", "4H", up),
            analysis("2026-03-04", "D", null),
        )
        assertEquals(mapOf("D" to down, "4H" to up, "1H" to null), latestTrends(rows, "XAUUSD", listOf("D", "4H", "1H")))
        assertEquals("Bull 1 / Bear 1", timeframeAlignment(rows, "XAUUSD", date("2026-03-03")))
    }

    private fun plan(day: String, review: String?, bias: String?) =
        DailyPlan(day, 0, date(day), "XAUUSD", htfBias = bias, review = review)

    @Test fun accuracyCountsPartialAsHalf() {
        val plans = listOf(
            plan("2026-03-02", "Yes", up),
            plan("2026-03-03", "Partial", down),
            plan("2026-03-04", "No", up),
            plan("2026-03-05", null, null),
        )
        val summary = planSummary(plans, "XAUUSD", date("2026-03-02"), date("2026-03-08"))
        assertEquals(4, summary.daysPlanned)
        assertEquals(0.5, summary.accuracy)
        assertEquals(2, summary.bullishDays)
        assertEquals(1, summary.bearishDays)
        assertNull(planSummary(plans, "EURUSD", date("2026-03-02"), date("2026-03-08")).accuracy)
    }
}
