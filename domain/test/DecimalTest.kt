import com.nazrul.fxjournal.domain.calc.toUsd
import com.nazrul.fxjournal.domain.calc.total
import com.nazrul.fxjournal.domain.model.AccountType
import com.nazrul.fxjournal.domain.model.Decimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DecimalTest {
    @Test fun parsesAndPrints() {
        for (text in listOf("0", "12.5", "-0.05", "1.23456789", "100000")) assertEquals(text, money(text).toString())
        assertEquals("1.5", money("+1.50").toString())
    }

    @Test fun rejectsBadInput() {
        for (text in listOf("", "-", "abc", "1,5", "1.123456789", "99999999999")) assertNull(Decimal.parse(text), text)
    }

    @Test fun addsWithoutFloatingError() {
        assertEquals(money("0.3"), listOf(money("0.1"), money("0.2")).total())
    }

    @Test fun convertsCentsToDollars() {
        assertEquals(money("12.3456"), money("1234.56").toUsd(AccountType.CENT))
        assertEquals(money("-0.01"), money("-1").toUsd(AccountType.CENT))
        assertEquals(money("7"), money("7").toUsd(AccountType.USD))
    }
}
