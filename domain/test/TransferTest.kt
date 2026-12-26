import com.nazrul.fxjournal.domain.csv.*
import com.nazrul.fxjournal.domain.model.AppData
import com.nazrul.fxjournal.domain.repository.DataGroup
import kotlin.test.Test
import kotlin.test.assertEquals

class TransferTest {
    @Test fun quotedCsv() {
        val rows = listOf(listOf("a", "b"), listOf("x,y", "say \"hi\"\nnow"))
        assertEquals(rows, parseCsv(writeCsv(rows)))
    }

    @Test fun datesAndNumbers() {
        assertEquals(date("2026-04-03"), parseDate("03/04/2026", DateOrder.DAY_FIRST))
        assertEquals(date("2026-03-04"), parseDate("03/04/2026", DateOrder.MONTH_FIRST))
        assertEquals(date("2026-03-05"), parseDate("5-Mar-2026", DateOrder.MONTH_FIRST))
        assertEquals(money("-1234.5"), parseNumber("(\$1,234.50)"))
    }

    @Test fun exportedTradesImportAsDuplicatesOnlyOnce() {
        val data = AppData(accounts = listOf(usd), trades = listOf(trade("5")))
        val rows = parseCsv(exportCsv(DataGroup.TRADES, data))
        val mapping = guessMapping(DataGroup.TRADES, rows.first())
        var id = 0
        fun run(target: AppData, file: List<List<String>>) =
            buildImport(DataGroup.TRADES, file, mapping, DateOrder.DAY_FIRST, target, null, 1) { "i${id++}" }

        assertEquals(1, run(data, rows).duplicates)
        assertEquals(1, run(AppData(accounts = listOf(usd)), rows).added)
        val twice = run(data, rows + listOf(rows.last()))
        assertEquals(1, twice.added)
        assertEquals(1, twice.duplicates)
    }
}
