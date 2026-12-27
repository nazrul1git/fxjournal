import com.nazrul.fxjournal.domain.calc.CleanupSchedule
import com.nazrul.fxjournal.domain.calc.balance
import com.nazrul.fxjournal.domain.calc.cleanedBefore
import com.nazrul.fxjournal.domain.data.LocalJournalRepository
import com.nazrul.fxjournal.domain.model.*
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class CleanupTest {
    private val data = AppData(
        accounts = listOf(usd, cent),
        trades = listOf(
            trade("100", "2026-11-10"),
            trade("-500", "2026-11-20", account = cent),
            trade(null, "2026-11-25", order = 1),
            trade("7", "2026-12-01", order = 2),
        ),
        cashFlows = listOf(CashFlow("c", 0, date("2026-11-05"), usd.id, CashFlowType.WITHDRAWAL, money("30"))),
    )

    @Test fun balanceStaysTheSame() {
        val next = data.cleanedBefore(date("2026-12-01"), 1)
        assertEquals(balance(data.accounts, data.trades, data.cashFlows), balance(next.accounts, next.trades, next.cashFlows))
        assertEquals(money("1070"), next.accounts.first().startingBalance)
        assertEquals(money("49500"), next.accounts.last().startingBalance)
        // The open trade and this month's trade stay.
        assertEquals(2, next.trades.size)
        assertEquals(next, next.cleanedBefore(date("2026-12-01"), 2))
    }

    @Test fun schedule() {
        val first = CleanupSchedule()
        assertEquals(date("2027-01-01"), first.nextAfter(date("2026-12-27")))
        assertEquals(date("2026-12-01"), first.cutoff(date("2026-12-27")))
        assertEquals(date("2026-12-28"), CleanupSchedule(28).nextAfter(date("2026-12-27")))
        assertEquals(date("2026-11-28"), CleanupSchedule(28).cutoff(date("2026-12-27")))
        assertEquals(date("2027-02-28"), CleanupSchedule(31).nextAfter(date("2027-01-31")))
        assertEquals(date("2027-04-01"), CleanupSchedule(1, 3).nextAfter(date("2027-01-01")))
    }

    @Test fun cleanupIsSaved() = runTest {
        val store = MemoryStore()
        val repository = LocalJournalRepository(store)
        repository.replaceAll(data)
        repository.cleanBefore(date("2026-12-01"), 1)
        val reloaded = LocalJournalRepository(store).apply { load() }.data.value
        assertEquals(2, reloaded.trades.size)
        assertEquals(0, reloaded.cashFlows.size)
        assertEquals(money("1070"), reloaded.accounts.first { it.id == usd.id }.startingBalance)
    }
}
