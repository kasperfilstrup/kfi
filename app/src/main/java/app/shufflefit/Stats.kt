package app.shufflefit

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** How the back felt in one month, among the sessions that were rated. */
class MonthFeel(val month: YearMonth, val good: Int, val soso: Int, val sore: Int) {
    val total: Int get() = good + soso + sore
}

class Stats(
    val sessions: Int,
    val totalSeconds: Int,
    val first: LocalDate?,
    val weekly: List<Int>,          // sessions per week, oldest first, ending with the current week
    val activeWeeks: Int,
    val bestWeek: Int,
    val monthSessions: Int, val monthSeconds: Int,
    val prevMonthSessions: Int, val prevMonthSeconds: Int,
    val longestSeconds: Int,
    val tried: Int, val triable: Int,
    val mostDone: List<Pair<Exercise, Int>>,
    val feel: List<MonthFeel>,      // last months that have ratings, oldest first
    val rated: Int,
    val goodRecent: Int?, val goodBefore: Int?, // percent of rated sessions that felt good: last 30 days vs the 30 before
    val thisWeek: Int,
)

object StatsCalc {
    const val WEEKS = 12
    private const val MIN_SECONDS = 60 // ignore accidental starts

    private fun monday(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun compute(all: List<HistoryEntry>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Stats {
        val h = all.filter { it.seconds >= MIN_SECONDS }
        fun day(e: HistoryEntry) = Instant.ofEpochMilli(e.ts).atZone(zone).toLocalDate()

        val thisMonday = monday(today)
        val weekly = IntArray(WEEKS)
        for (e in h) {
            val w = java.time.temporal.ChronoUnit.WEEKS.between(monday(day(e)), thisMonday).toInt()
            if (w in 0 until WEEKS) weekly[WEEKS - 1 - w]++
        }
        val perWeekAll = h.groupingBy { monday(day(it)) }.eachCount()

        val thisMonth = YearMonth.from(today)
        val prevMonth = thisMonth.minusMonths(1)
        val inThis = h.filter { YearMonth.from(day(it)) == thisMonth }
        val inPrev = h.filter { YearMonth.from(day(it)) == prevMonth }

        val counts = HashMap<String, Int>()
        h.forEach { e -> e.ids.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        val known = counts.mapNotNull { (id, n) -> Library.byId(id)?.let { it to n } }

        val rated = h.filter { it.felt.isNotEmpty() }
        val feel = rated.groupBy { YearMonth.from(day(it)) }.toSortedMap().toList().takeLast(6).map { (m, list) ->
            MonthFeel(m, list.count { it.felt == "good" }, list.count { it.felt == "soso" }, list.count { it.felt == "sore" })
        }
        fun goodShare(from: LocalDate, to: LocalDate): Int? {
            val r = rated.filter { day(it) in from..to }
            return if (r.size < 3) null else r.count { it.felt == "good" } * 100 / r.size
        }

        return Stats(
            sessions = h.size, totalSeconds = h.sumOf { it.seconds }, first = h.minOfOrNull { it.ts }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() },
            weekly = weekly.toList(), activeWeeks = weekly.count { it > 0 }, bestWeek = perWeekAll.values.maxOrNull() ?: 0,
            monthSessions = inThis.size, monthSeconds = inThis.sumOf { it.seconds },
            prevMonthSessions = inPrev.size, prevMonthSeconds = inPrev.sumOf { it.seconds },
            longestSeconds = h.maxOfOrNull { it.seconds } ?: 0,
            tried = known.size, triable = Library.all.size,
            mostDone = known.filter { "main" in it.first.phases }.sortedByDescending { it.second }.take(3),
            feel = feel, rated = rated.size,
            goodRecent = goodShare(today.minusDays(29), today), goodBefore = goodShare(today.minusDays(59), today.minusDays(30)),
            thisWeek = weekly[WEEKS - 1],
        )
    }
}
