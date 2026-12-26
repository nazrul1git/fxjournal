import com.nazrul.fxjournal.domain.model.*
import kotlinx.datetime.LocalDate

fun money(text: String): Decimal = Decimal.parse(text) ?: error("bad number: $text")
fun date(text: String): LocalDate = LocalDate.parse(text)

val usd = Account("usd", 0, "Main", money("1000"), AccountType.USD)
val cent = Account("cent", 0, "Cent", money("50000"), AccountType.CENT)

fun trade(
    profit: String?,
    day: String = "2026-03-02",
    order: Long = 0,
    account: Account = usd,
    pair: String = "XAUUSD",
) = Trade(
    id = "$day-$order-$profit",
    updatedAt = order,
    plan = Plan(date = date(day), accountId = account.id, pair = pair, timeframe = "1H"),
    direction = Direction.BUY,
    createdAt = order,
    profitLoss = profit?.let(::money),
)
