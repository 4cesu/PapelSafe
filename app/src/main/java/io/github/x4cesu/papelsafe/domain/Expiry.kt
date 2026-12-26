package io.github.x4cesu.papelsafe.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class PaperType(val label: String) {
    ID("ID card"), PASSPORT("Passport"), LICENCE("License"), INSURANCE("Insurance"), WARRANTY("Warranty"),
    CONTRACT("Contract"), CERTIFICATE("Certificate"), OTHER("Other")
}

enum class Urgency { EXPIRED, URGENT, SOON, LATER, NEVER }

private const val URGENT_DAYS = 7L
private const val SOON_DAYS = 90L

val DEFAULT_WARN_DAYS = listOf(90, 30, 7, 0)

/** A paper is still valid on its expiry date. */
fun urgency(expires: LocalDate?, today: LocalDate): Urgency {
    val left = ChronoUnit.DAYS.between(today, expires ?: return Urgency.NEVER)
    return when {
        left < 0 -> Urgency.EXPIRED
        left <= URGENT_DAYS -> Urgency.URGENT
        left <= SOON_DAYS -> Urgency.SOON
        else -> Urgency.LATER
    }
}

private fun count(number: Long, one: String) = if (number == 1L) "1 $one" else "$number ${one}s"

/** Such as "5 days", "6 weeks" or "3 years". Rounded down, so it never promises more time than there is. */
fun timeLeft(expires: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, expires)
    return when {
        days < 0 -> "Expired"
        days == 0L -> "Today"
        days == 1L -> "Tomorrow"
        days < 28 -> count(days, "day")
        ChronoUnit.MONTHS.between(today, expires) < 3 -> count(days / 7, "week")
        ChronoUnit.MONTHS.between(today, expires) < 24 -> count(ChronoUnit.MONTHS.between(today, expires), "month")
        else -> count(ChronoUnit.YEARS.between(today, expires), "year")
    }
}

/** How much road lies between two papers, from 0 to 1. A year or more is the longest stretch, so far dates stay reachable. */
fun roadLength(from: LocalDate, to: LocalDate): Float {
    val days = ChronoUnit.DAYS.between(from, to).coerceIn(0, 365)
    return kotlin.math.sqrt(days / 365f)
}

/** The moments to warn about one expiry date. */
fun warningTimes(expires: LocalDate, warnDays: List<Int>, at: LocalTime, zone: ZoneId): List<Pair<Int, Instant>> =
    warnDays.distinct().map { days -> days to expires.minusDays(days.toLong()).atTime(at).atZone(zone).toInstant() }

fun warningText(expires: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, expires)
    return when {
        days < 0 -> "has expired"
        days == 0L -> "expires today"
        days == 1L -> "expires tomorrow"
        else -> "expires in $days days"
    }
}
