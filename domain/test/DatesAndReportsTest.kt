import com.nazrul.fxjournal.domain.calc.*
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatesAndReportsTest {
    @Test fun dhakaDayStartsAtEighteenUtc() {
        assertEquals(date("1970-01-01"), localDate(18 * 3_600_000L - 1))
        assertEquals(date("1970-01-02"), localDate(18 * 3_600_000L))
    }

    @Test fun usSummerTimeBoundaries() {
        assertFalse(isUsSummerTime(date("2026-03-07")))
        assertTrue(isUsSummerTime(date("2026-03-08")))
        assertTrue(isUsSummerTime(date("2026-10-31")))
        assertFalse(isUsSummerTime(date("2026-11-01")))
        assertEquals(LocalTime(13, 0), killZones(date("2026-01-05"))[1].start)
        assertEquals(LocalTime(12, 0), killZones(date("2026-07-06"))[1].start)
    }

    private val trades = closedTrades(
        listOf(
            trade("10", day = "2026-03-01"),
            trade("30", day = "2026-03-02", order = 1),
            trade("-50", day = "2026-03-02", order = 2),
            trade("40", day = "2026-03-09"),
        ),
        listOf(usd),
    )

    @Test fun weeksRunMondayToSunday() {
        val weeks = weeklyReport(trades, date("2026-03-11"))
        assertEquals(12, weeks.size)
        assertEquals(date("2026-03-09"), weeks.last().start)
        assertEquals(date("2026-03-15"), weeks.last().end)
        assertEquals(money("-20"), weeks[10].stats.netProfit)
        assertEquals(money("10"), weeks[9].stats.netProfit)
    }

    @Test fun monthsAndYears() {
        val months = monthlyReport(trades, date("2026-03-11"))
        assertEquals(date("2025-04-01"), months.first().start)
        assertEquals(date("2026-03-31"), months.last().end)
        assertEquals(4, months.last().stats.trades)
        assertEquals(5, yearlyReport(trades, date("2026-03-11")).size)
    }

    @Test fun calendarTotals() {
        val month = calendarMonth(trades, 2026, 3)
        assertEquals(3, month.tradingDays)
        assertEquals(2, month.greenDays)
        assertEquals(1, month.redDays)
        assertEquals(date("2026-03-09"), month.bestDay?.date)
        assertEquals(date("2026-03-02"), month.worstDay?.date)
        assertEquals(money("-20"), month.weekTotals[date("2026-03-02")])
    }

    @Test fun timeZonesAndFormats() {
        assertEquals(330, com.nazrul.fxjournal.domain.calc.parseGmtOffset("GMT+5:30"))
        assertEquals(-210, com.nazrul.fxjournal.domain.calc.parseGmtOffset("-3.5"))
        assertEquals(null, com.nazrul.fxjournal.domain.calc.parseGmtOffset("+15"))
        val day = date("2026-12-07")
        assertEquals("7 Dec 2026", com.nazrul.fxjournal.domain.calc.formatDate(day, com.nazrul.fxjournal.domain.calc.DateFormat.D_MON_Y))
        val london = com.nazrul.fxjournal.domain.calc.killZones(day, 0).first()
        assertEquals("1:00 AM", com.nazrul.fxjournal.domain.calc.formatTime(london.start, false))
    }
}
