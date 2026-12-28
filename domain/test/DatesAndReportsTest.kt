import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.dstRuleFor
import com.nazrul.fxjournal.domain.model.DstRule
import com.nazrul.fxjournal.domain.model.AppSettings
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
        val london = com.nazrul.fxjournal.domain.model.TimeWindow("London KZ", 780, 960, com.nazrul.fxjournal.domain.model.DstRule.US)
        assertEquals(LocalTime(13, 0), sessionTimes(london, date("2026-01-05"), 360, DstMode.AUTO).first)
        assertEquals(LocalTime(12, 0), sessionTimes(london, date("2026-07-06"), 360, DstMode.AUTO).first)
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
        assertEquals(330, parseGmtOffset("GMT+5:30"))
        assertEquals(-210, parseGmtOffset("-3.5"))
        assertEquals(null, parseGmtOffset("+15"))
        assertEquals("07/12/26", formatDate(date("2026-12-07"), DateFormat.DMY_SHORT))
        assertEquals(19 * 60, parseTime("7:00 PM"))
        assertEquals(0, parseTime("12 AM"))
        assertEquals(null, parseTime("24:00"))
    }

    @Test fun sessionTimesFollowDst() {
        val (sydney, tokyo, london, newYork) = AppSettings().marketSessions
        fun start(window: com.nazrul.fxjournal.domain.model.TimeWindow, day: String, mode: DstMode = DstMode.AUTO) =
            formatTime(sessionTimes(window, date(day), 360, mode).first, true)

        assertEquals("02:00", start(sydney, "2026-12-27"))
        assertEquals("03:00", start(sydney, "2027-06-01"))
        assertEquals("06:00", start(tokyo, "2027-06-01"))
        // US summer time has started, UK summer time has not.
        assertEquals("14:00", start(london, "2027-03-20"))
        assertEquals("18:00", start(newYork, "2027-03-20"))
        assertEquals("13:00", start(london, "2027-03-28"))
        assertEquals("18:00", start(newYork, "2026-12-27", DstMode.SUMMER))
    }

    @Test fun autoDstChangesOnTheRightDays() {
        fun shift(rule: DstRule, day: String) = dstShift(rule, date(day), DstMode.AUTO)
        assertEquals(listOf(0, -60), listOf("2027-03-13", "2027-03-14").map { shift(DstRule.US, it) })
        assertEquals(listOf(-60, 0), listOf("2027-11-06", "2027-11-07").map { shift(DstRule.US, it) })
        assertEquals(listOf(0, -60), listOf("2027-03-27", "2027-03-28").map { shift(DstRule.UK, it) })
        assertEquals(listOf(-60, 0), listOf("2027-10-30", "2027-10-31").map { shift(DstRule.UK, it) })
        assertEquals(listOf(-60, 0), listOf("2027-04-03", "2027-04-04").map { shift(DstRule.AUSTRALIA, it) })
        assertEquals(listOf(0, -60), listOf("2027-10-02", "2027-10-03").map { shift(DstRule.AUSTRALIA, it) })
        assertEquals(DstRule.UK, dstRuleFor(" london "))
        assertEquals(DstRule.NONE, dstRuleFor("Tokyo"))
    }

    @Test fun sessionOverlaps() {
        fun time(hour: Int) = LocalTime(hour, 0)
        fun on(day: String) = AppSettings().marketSessions
            .map { sessionTimes(it, date(day), 360, DstMode.AUTO) }
            .zipWithNext { a, b -> overlapTimes(a, b) }

        assertEquals(listOf(time(6) to time(11), time(14) to time(15), time(19) to time(23)), on("2026-12-28"))
        assertEquals(listOf(time(6) to time(12), time(13) to time(15), time(18) to time(22)), on("2027-06-01"))
        // Across midnight, and two sessions that never meet.
        assertEquals(time(2) to time(4), overlapTimes(time(19) to time(4), time(2) to time(11)))
        assertEquals(null, overlapTimes(time(6) to time(9), time(9) to time(12)))
    }

    @Test fun runningWindows() {
        val (sydney, tokyo, london, newYork) = AppSettings().marketSessions
        // Epoch milliseconds of a Bangladesh date and hour.
        fun at(day: String, hour: Int) = date(day).toEpochDays() * 86_400_000L + (hour - 6) * 3_600_000L
        fun running(time: Long) = listOf(sydney, tokyo, london, newYork).filter { isRunning(it, time, DstMode.AUTO) }.map { it.name }

        // Monday 2026-12-28: several sessions at once.
        assertEquals(listOf("Sydney", "Tokyo"), running(at("2026-12-28", 7)))
        assertEquals(listOf("London", "New York"), running(at("2026-12-28", 20)))
        // Sunday is closed; Friday's New York session still runs early on Saturday.
        assertEquals(emptyList<String>(), running(at("2026-12-27", 20)))
        assertEquals(listOf("New York"), running(at("2027-01-02", 2)))
        assertEquals(emptyList<String>(), running(at("2026-12-28", 1)))
    }
}
