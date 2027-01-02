package app.wikaiwalk.core.sights

import java.time.LocalDateTime

/** Whether something is open at this moment. */
sealed interface OpenNow {
    data object Always : OpenNow
    data class Open(val until: LocalDateTime) : OpenNow

    /** [opens] is null when it doesn't open in the next 7 days. */
    data class Closed(val opens: LocalDateTime?) : OpenNow
}

/**
 * Works out from [hours], in the format of OpenStreetMap, if something is open [now], by the time of the place. Null
 * when they have anything in them that isn't understood for sure, such as months or a remark, because a wrong "open"
 * would be worse than none. Nobody knows here if today is a public holiday, so those rules are left out.
 */
fun openNow(hours: String, now: LocalDateTime): OpenNow? {
    if (hours.trim() == "24/7") return OpenNow.Always
    val week = weekOf(hours) ?: return null
    val today = now.toLocalDate()
    val start = today.minusDays(1).atStartOfDay()
    // From yesterday, as it can go on after midnight. What follows without a break is one.
    val spans = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
    val all = (0L..8L).flatMap { day ->
        val date = start.plusDays(day)
        week[date.dayOfWeek.value - 1].map { date.plusMinutes(it.first.toLong()) to date.plusMinutes(it.last.toLong()) }
    }.sortedBy { it.first }
    for (one in all) {
        val last = spans.lastOrNull()
        if (last != null && one.first <= last.second) spans[spans.lastIndex] = last.first to maxOf(last.second, one.second) else spans += one
    }
    val current = spans.firstOrNull { now >= it.first && now < it.second }
        ?: return OpenNow.Closed(spans.firstOrNull { it.first > now && it.first < now.plusDays(7) }?.first)
    return if (current.second >= start.plusDays(9)) OpenNow.Always else OpenNow.Open(current.second)
}

/** The minutes of each day from Monday on, or null. A later rule replaces an earlier one on its days. */
private fun weekOf(hours: String): List<List<IntRange>>? {
    val week = MutableList(7) { emptyList<IntRange>() }
    val rules = hours.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    var isAnyKnown = false
    for (rule in rules) {
        val match = RULE.matchEntire(rule) ?: return null
        val names = match.groupValues[1].replace(SPACES, "")
        val days = if (names.isEmpty()) DAYS.indices.toList() else names.split(',').filter { it != "PH" }.flatMap { part ->
            val (first, last) = part.split('-').map(DAYS::indexOf).let { it.first() to it.last() }
            if (first <= last) (first..last).toList() else (first..6) + (0..last)
        }
        val times = match.groupValues[2]
        val spans = if (times in CLOSED) emptyList() else times.replace(SPACES, "").split(',').map { span ->
            val (from, to) = span.split('-').map { time -> time.split(':').let { (hour, minute) -> hour.toInt() * 60 + minute.toInt() } }
            if (from > DAY || to > 2 * DAY) return null
            from..(if (to <= from) to + DAY else to)
        }
        for (day in days) {
            // "Mo 08:00-12:00; Mo 14:00-18:00": by the rules only the afternoon counts, but many people mean both.
            val before = week[day]
            if (before.isNotEmpty() && spans.isNotEmpty() && before.none { old -> spans.any { it.first < old.last && old.first < it.last } }) return null
            week[day] = spans
        }
        if (days.isNotEmpty()) isAnyKnown = true
    }
    return week.takeIf { isAnyKnown }
}

private const val DAY = 24 * 60
private val DAYS = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
private val CLOSED = setOf("off", "closed")
private val SPACES = Regex("\\s+")
private val RULE = Regex("(?:((?:DAY(?:\\s*-\\s*DAY)?|PH)(?:\\s*,\\s*(?:DAY(?:\\s*-\\s*DAY)?|PH))*)(?:\\s+|$))?(SPAN(?:\\s*,\\s*SPAN)*|off|closed)"
    .replace("SPAN", "\\d{1,2}:[0-5]\\d\\s*-\\s*\\d{1,2}:[0-5]\\d").replace("DAY", "(?:Mo|Tu|We|Th|Fr|Sa|Su)"))
