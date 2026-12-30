package com.nazrul.fxjournal.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nazrul.fxjournal.domain.calc.localDate
import com.nazrul.fxjournal.domain.calc.newDayRows
import com.nazrul.fxjournal.domain.calc.toFilledTrade
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.domain.repository.InputException
import com.nazrul.fxjournal.domain.repository.JournalRepository
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

fun now(): Long = Clock.System.now().toEpochMilliseconds()

fun today(): LocalDate = localDate(now(), TimeDisplay.offsetMinutes)

@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

data class Status(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    /** null means all accounts. */
    val accountFilter: String? = null,
    /** A removed limit order that can still be brought back. */
    val removedOrder: LimitOrder? = null,
    val actionError: InputError? = null,
)

data class JournalState(val status: Status = Status(), val data: AppData = AppData())

class JournalViewModel(private val repository: JournalRepository) : ViewModel() {
    private val status = MutableStateFlow(Status())
    val state: StateFlow<JournalState> = combine(status, repository.data, ::JournalState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, JournalState())

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            status.update { it.copy(loading = true, loadFailed = false) }
            val failed = attempt { repository.load() } != null
            status.update { it.copy(loading = false, loadFailed = failed) }
        }
    }

    fun filterByAccount(id: String?) = status.update { it.copy(accountFilter = id) }

    fun clearError() = status.update { it.copy(actionError = null) }

    fun saveAccount(account: Account, onResult: (InputError?) -> Unit) =
        submit(onResult) { repository.saveAccount(account) }

    fun saveTrade(trade: Trade, onResult: (InputError?) -> Unit) = submit(onResult) {
        repository.saveTrade(trade)
        remember(trade.plan)
    }

    fun saveOrder(order: LimitOrder, onResult: (InputError?) -> Unit) = submit(onResult) {
        repository.saveOrder(order)
        remember(order.plan)
    }

    fun saveCashFlow(cashFlow: CashFlow, onResult: (InputError?) -> Unit) =
        submit(onResult) { repository.saveCashFlow(cashFlow) }

    fun saveSettings(settings: AppSettings, onResult: (InputError?) -> Unit) =
        submit(onResult) { repository.saveSettings(settings) }

    fun deleteAccount(id: String) = act {
        repository.deleteAccount(id)
        status.update { if (it.accountFilter == id) it.copy(accountFilter = null) else it }
    }

    fun deleteTrade(id: String) = act { repository.deleteTrade(id) }

    fun deleteCashFlow(id: String) = act { repository.deleteCashFlow(id) }

    /** Returns the id of the trade the order turns into. */
    fun fillOrder(order: LimitOrder): String {
        val id = newId()
        act { repository.fillOrder(order.id, order.toFilledTrade(id, today(), now())) }
        return id
    }

    /** For cancelled and expired orders. */
    fun removeOrder(order: LimitOrder) = act {
        repository.deleteOrder(order.id)
        status.update { it.copy(removedOrder = order) }
    }

    fun undoRemove(order: LimitOrder) = act { repository.saveOrder(order) }

    fun forgetRemoved() = status.update { it.copy(removedOrder = null) }

    fun newDay(date: LocalDate, pair: String) = act {
        val data = repository.data.value
        repository.saveAnalyses(newDayRows(data.analyses, date, pair, data.settings.analysisTimeframes, now(), ::newId))
        repository.saveSettings(repository.data.value.settings.copy(lastPair = pair))
    }

    fun saveAnalysis(row: Analysis, onResult: (InputError?) -> Unit) =
        submit(onResult) { repository.saveAnalyses(listOf(row)) }

    fun deleteAnalysis(id: String) = act { repository.deleteAnalysis(id) }

    fun saveDailyPlan(plan: DailyPlan, onResult: (InputError?) -> Unit) =
        submit(onResult) { repository.saveDailyPlan(plan) }

    fun deleteDailyPlan(id: String) = act { repository.deleteDailyPlan(id) }

    private suspend fun remember(plan: Plan) {
        val settings = repository.data.value.settings
        repository.saveSettings(settings.copy(lastAccountId = plan.accountId, lastPair = plan.pair))
    }

    private fun submit(onResult: (InputError?) -> Unit, block: suspend () -> Unit) {
        viewModelScope.launch { onResult(attempt(block)) }
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            val error = attempt(block)
            if (error != null) status.update { it.copy(actionError = error) }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): InputError? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: InputException) {
        e.error
    } catch (e: Exception) {
        println("Storage error: ${e.message}")
        InputError.STORAGE
    }
}
