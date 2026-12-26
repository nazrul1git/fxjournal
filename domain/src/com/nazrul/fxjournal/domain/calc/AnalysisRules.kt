package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.Analysis
import com.nazrul.fxjournal.domain.model.DailyPlan
import kotlinx.datetime.LocalDate

const val BULLISH = "Bullish"
const val BEARISH = "Bearish"

enum class Confluence(val label: String) {
    STRONG_BULLISH("Strong Bullish"),
    STRONG_BEARISH("Strong Bearish"),
    LEAN_BULLISH("Lean Bullish"),
    LEAN_BEARISH("Lean Bearish"),
    MIXED("Mixed"),
    NONE("-"),
}

/** [trends] holds the five timeframe trends; a missing one is null. NONE means no trend at all. */
fun confluence(trends: List<String?>): Confluence {
    val bull = trends.count { it == BULLISH }
    val bear = trends.count { it == BEARISH }
    return when {
        trends.all { it.isNullOrBlank() } -> Confluence.NONE
        bull >= 4 -> Confluence.STRONG_BULLISH
        bear >= 4 -> Confluence.STRONG_BEARISH
        bull > bear -> Confluence.LEAN_BULLISH
        bear > bull -> Confluence.LEAN_BEARISH
        else -> Confluence.MIXED
    }
}

/** The newest trend recorded for each timeframe of a pair. */
fun latestTrends(analyses: List<Analysis>, pair: String, timeframes: List<String>): Map<String, String?> {
    val rows = analyses.filter { it.pair == pair && !it.trend.isNullOrBlank() }
    return timeframes.associateWith { timeframe ->
        rows.filter { it.timeframe == timeframe }.maxByOrNull { it.date }?.trend
    }
}

/** "Bull x / Bear y" from one day's analysis of a pair. */
fun timeframeAlignment(analyses: List<Analysis>, pair: String, date: LocalDate): String {
    val rows = analyses.filter { it.pair == pair && it.date == date }
    return "Bull ${rows.count { it.trend == BULLISH }} / Bear ${rows.count { it.trend == BEARISH }}"
}

data class PlanSummary(
    val daysPlanned: Int,
    val correct: Int,
    val partial: Int,
    val wrong: Int,
    /** (correct + 0.5 x partial) / reviewed; null when nothing is reviewed. */
    val accuracy: Double?,
    /** From the daily plan's HTF bias. */
    val bullishDays: Int,
    val bearishDays: Int,
)

/** Summary of one pair's plans between [start] and [end], both included. */
fun planSummary(plans: List<DailyPlan>, pair: String, start: LocalDate, end: LocalDate): PlanSummary {
    val rows = plans.filter { it.pair == pair && it.date >= start && it.date <= end }
    val correct = rows.count { it.review == "Yes" }
    val partial = rows.count { it.review == "Partial" }
    val wrong = rows.count { it.review == "No" }
    val reviewed = correct + partial + wrong
    return PlanSummary(
        daysPlanned = rows.size,
        correct = correct,
        partial = partial,
        wrong = wrong,
        accuracy = if (reviewed == 0) null else (correct + 0.5 * partial) / reviewed,
        bullishDays = rows.count { it.htfBias == BULLISH },
        bearishDays = rows.count { it.htfBias == BEARISH },
    )
}

/** A timeframe counts as filled once anything has been entered in it. */
val Analysis.isFilled: Boolean
    get() = listOf(trend, marketState, premiumDiscount, action, keyLevel, liquidity, orderBlockFvg, bosMss, chartUrl, notes)
        .any { !it.isNullOrBlank() }

/** Empty rows for the timeframes of a pair that have none on [date]. */
fun newDayRows(
    existing: List<Analysis>,
    date: LocalDate,
    pair: String,
    timeframes: List<String>,
    now: Long,
    newId: () -> String,
): List<Analysis> {
    val present = existing.filter { it.date == date && it.pair == pair }.map { it.timeframe }.toSet()
    return timeframes.filterNot { it in present }.map { Analysis(newId(), now, date, pair, it) }
}

/** One line of the analysis dashboard. */
data class PairOverview(
    val pair: String,
    val trends: Map<String, String?>,
    val confluence: Confluence,
    val latestAction: String?,
    val lastUpdate: LocalDate?,
    val htfBias: String?,
    val planA: String,
    val invalidation: String,
    val filledToday: Int,
)

fun pairOverview(
    analyses: List<Analysis>,
    plans: List<DailyPlan>,
    pair: String,
    timeframes: List<String>,
    today: LocalDate,
): PairOverview {
    val rows = analyses.filter { it.pair == pair && it.isFilled }
    val plan = plans.filter { it.pair == pair }.maxByOrNull { it.date }
    val trends = latestTrends(rows, pair, timeframes)
    return PairOverview(
        pair = pair,
        trends = trends,
        confluence = confluence(trends.values.toList()),
        latestAction = rows.filter { !it.action.isNullOrBlank() }
            .maxWithOrNull(compareBy<Analysis> { it.date }.thenBy { it.updatedAt })?.action,
        lastUpdate = (rows.map { it.date } + listOfNotNull(plan?.date)).maxOrNull(),
        htfBias = plan?.htfBias,
        planA = plan?.planA.orEmpty(),
        invalidation = plan?.invalidation.orEmpty(),
        filledToday = rows.filter { it.date == today && it.timeframe in timeframes }.map { it.timeframe }.distinct().size,
    )
}
