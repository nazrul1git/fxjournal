import com.nazrul.fxjournal.domain.calc.format2
import com.nazrul.fxjournal.domain.calc.toFilledTrade
import com.nazrul.fxjournal.domain.data.LocalJournalRepository
import com.nazrul.fxjournal.domain.data.LocalStore
import com.nazrul.fxjournal.domain.data.WriteOp
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.domain.repository.InputException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class MemoryStore : LocalStore {
    private val tables = mutableMapOf<String, MutableMap<String, String>>()
    var failing = false

    override suspend fun readAll(store: String) = tables[store]?.values.orEmpty().joinToString(",", "[", "]")

    override suspend fun write(ops: List<WriteOp>) {
        if (failing) error("disk full")
        for (op in ops) {
            val table = tables.getOrPut(op.store) { mutableMapOf() }
            val json = op.json
            if (json == null) table.remove(op.id) else table[op.id] = json
        }
    }
}

class RepositoryTest {
    private val plan = Plan(date("2026-03-01"), usd.id, "EURUSD", "1H", entry = money("1.08765"))
    private val order = LimitOrder("o", 0, plan, OrderType.BUY_LIMIT)

    @Test fun dataSurvivesReload() = runTest {
        val store = MemoryStore()
        val first = LocalJournalRepository(store)
        first.saveAccount(usd)
        first.saveTrade(trade("12.34"))
        first.saveSettings(AppSettings(lastPair = "EURUSD"))

        val second = LocalJournalRepository(store).apply { load() }
        assertEquals(first.data.value, second.data.value)
    }

    @Test fun fillingMovesTheOrderToTrades() = runTest {
        val repository = LocalJournalRepository(MemoryStore())
        repository.saveAccount(usd)
        repository.saveOrder(order)
        repository.fillOrder(order.id, order.toFilledTrade("t", date("2026-03-04"), 1))
        assertEquals(0, repository.data.value.orders.size)
        assertEquals(money("1.08765"), repository.data.value.trades.single().plan.entry)
    }

    @Test fun failedWriteChangesNothing() = runTest {
        val store = MemoryStore()
        val repository = LocalJournalRepository(store)
        store.failing = true
        assertFailsWith<IllegalStateException> { repository.saveAccount(usd) }
        assertEquals(0, repository.data.value.accounts.size)
    }

    @Test fun accountRules() = runTest {
        val repository = LocalJournalRepository(MemoryStore())
        repository.saveAccount(usd)
        val duplicate = assertFailsWith<InputException> { repository.saveAccount(usd.copy(id = "x")) }
        assertEquals(InputError.NAME_TAKEN, duplicate.error)
        repository.saveTrade(trade("1"))
        val used = assertFailsWith<InputException> { repository.deleteAccount(usd.id) }
        assertEquals(InputError.ACCOUNT_IN_USE, used.error)
        repeat(9) { repository.saveAccount(usd.copy(id = "a$it", name = "A$it")) }
        val full = assertFailsWith<InputException> { repository.saveAccount(usd.copy(id = "z", name = "Z")) }
        assertEquals(InputError.ACCOUNT_LIMIT, full.error)
    }

    @Test fun formatsMoney() {
        assertEquals("1,234,567.89", money("1234567.885").format2())
        assertEquals("-0.05", money("-0.05").format2())
        assertEquals("0.00", money("0").format2())
    }
}
