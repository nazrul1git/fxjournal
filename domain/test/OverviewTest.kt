import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.Analysis
import com.nazrul.fxjournal.domain.model.DailyPlan
import kotlin.test.Test
import kotlin.test.assertEquals

class OverviewTest {
    private val timeframes = listOf("M", "W", "D", "4H", "1H")
    private val today = date("2026-03-03")

    @Test fun newDayAddsOnlyMissingRows() {
        val existing = listOf(Analysis("a", 0, today, "XAUUSD", "D", trend = BULLISH))
        var next = 0
        val rows = newDayRows(existing, today, "XAUUSD", timeframes, 1) { "n${next++}" }
        assertEquals(listOf("M", "W", "4H", "1H"), rows.map { it.timeframe })
    }

    @Test fun overviewOfAPair() {
        val rows = listOf(
            Analysis("1", 1, date("2026-03-02"), "XAUUSD", "D", trend = BULLISH, action = "Wait"),
            Analysis("2", 2, today, "XAUUSD", "4H", trend = BULLISH, action = "Look for Buys"),
            Analysis("3", 3, today, "XAUUSD", "1H"),
        )
        val plans = listOf(DailyPlan("p", 0, date("2026-03-02"), "XAUUSD", htfBias = BULLISH, planA = "Buy the dip"))
        val overview = pairOverview(rows, plans, "XAUUSD", timeframes, today)
        assertEquals(Confluence.LEAN_BULLISH, overview.confluence)
        assertEquals("Look for Buys", overview.latestAction)
        assertEquals(today, overview.lastUpdate)
        assertEquals("Buy the dip", overview.planA)
        assertEquals(1, overview.filledToday)
    }
}
