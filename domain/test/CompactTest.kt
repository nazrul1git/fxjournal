import com.nazrul.fxjournal.domain.calc.compact
import kotlin.test.Test
import kotlin.test.assertEquals

class CompactTest {
    @Test fun shortensAmounts() {
        assertEquals("0", money("0").compact())
        assertEquals("+85", money("85.4").compact())
        assertEquals("+0.40", money("0.4").compact())
        assertEquals("-1.2k", money("-1234").compact())
        assertEquals("+3.4M", money("3400000").compact())
    }
}
