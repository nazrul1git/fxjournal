import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatisticsTest {
    private val trades = listOf(
        trade("100", order = 1),
        trade("-40", order = 2),
        trade("-80", order = 3),
        trade("0", order = 4),
        trade("50", order = 5),
        trade("20", order = 6),
        trade(null, order = 7),
    )

    @Test fun summarisesClosedTrades() {
        val stats = statistics(closedTrades(trades.shuffled(), listOf(usd)))
        assertEquals(6, stats.trades)
        assertEquals(3, stats.wins)
        assertEquals(2, stats.losses)
        assertEquals(1, stats.breakevens)
        assertEquals(money("50"), stats.netProfit)
        assertEquals(0.5, stats.winRate)
        assertEquals(170.0 / 120.0, stats.profitFactor)
        assertEquals(money("120"), stats.maxDrawdown)
        assertEquals(2, stats.maxWinStreak)
        assertEquals(2, stats.maxLossStreak)
        assertEquals(money("56.66666667"), stats.averageWin)
        assertEquals(money("-60"), stats.averageLoss)
    }

    @Test fun drawdownCountsAFirstLossFromZero() {
        assertEquals(money("30"), maxDrawdown(listOf(money("-30"), money("10"))))
    }

    @Test fun emptyAndNoLossCases() {
        val empty = statistics(emptyList())
        assertNull(empty.winRate)
        assertNull(empty.profitFactor)
        assertNull(statistics(closedTrades(listOf(trade("10")), listOf(usd))).profitFactor)
    }

    @Test fun balanceMixesUsdAndCentAccounts() {
        val flows = listOf(
            CashFlow("1", 0, date("2026-03-01"), usd.id, CashFlowType.DEPOSIT, money("200")),
            CashFlow("2", 0, date("2026-03-05"), cent.id, CashFlowType.WITHDRAWAL, money("10000")),
        )
        val all = listOf(trade("100"), trade("500", account = cent))
        // 1000 + 500 start, 100 + 5 profit, +200 - 100 flows
        assertEquals(money("1705"), balance(listOf(usd, cent), all, flows))
        assertEquals(money("1805"), balance(listOf(usd, cent), all, flows, upTo = date("2026-03-04")))
        assertEquals(money("1300"), balance(listOf(usd), all, flows))
        assertEquals(0.07, returnOnStart(money("105"), listOf(usd, cent)))
    }

    @Test fun riskRewardAndFill() {
        assertEquals(3.0, plannedRiskReward(money("100"), money("95"), money("115")))
        assertNull(plannedRiskReward(money("100"), money("100"), money("115")))
        assertNull(plannedRiskReward(money("100"), null, money("115")))

        val plan = Plan(date("2026-03-01"), usd.id, "EURUSD", "1H", session = "London KZ")
        val order = LimitOrder("o", 0, plan, OrderType.SELL_LIMIT)
        val filled = order.toFilledTrade("t", date("2026-03-04"), 9)
        assertEquals(Direction.SELL, filled.direction)
        assertEquals(date("2026-03-04"), filled.plan.date)
        assertEquals("London KZ", filled.plan.session)
        assertNull(filled.profitLoss)
    }
}
