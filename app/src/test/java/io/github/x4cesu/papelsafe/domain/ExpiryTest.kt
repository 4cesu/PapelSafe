package io.github.x4cesu.papelsafe.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpiryTest {
    private val today = LocalDate.of(2026, 12, 26)
    private fun left(days: Long) = timeLeft(today.plusDays(days), today)

    @Test
    fun `a paper is still valid on its last day`() {
        assertEquals(Urgency.EXPIRED, urgency(today.minusDays(1), today))
        assertEquals(Urgency.URGENT, urgency(today, today))
        assertEquals(Urgency.URGENT, urgency(today.plusDays(7), today))
        assertEquals(Urgency.SOON, urgency(today.plusDays(8), today))
        assertEquals(Urgency.SOON, urgency(today.plusDays(90), today))
        assertEquals(Urgency.LATER, urgency(today.plusDays(91), today))
        assertEquals(Urgency.NEVER, urgency(null, today))
    }

    @Test
    fun `time left is rounded down`() {
        assertEquals("Expired", left(-1))
        assertEquals("Today", left(0))
        assertEquals("Tomorrow", left(1))
        assertEquals("5 days", left(5))
        assertEquals("4 weeks", left(34))
        assertEquals("3 months", timeLeft(LocalDate.of(2027, 4, 25), today))
        assertEquals("23 months", timeLeft(LocalDate.of(2028, 12, 25), today))
        assertEquals("2 years", timeLeft(LocalDate.of(2029, 12, 25), today))
    }

    @Test
    fun `the road grows with time but never beyond a year`() {
        assertEquals(0f, roadLength(today, today))
        assertTrue(roadLength(today, today.plusDays(5)) < roadLength(today, today.plusDays(60)))
        assertEquals(1f, roadLength(today, today.plusYears(9)))
        assertEquals(0f, roadLength(today, today.minusDays(5)))
    }

    @Test
    fun `warnings count back over a leap day and keep the local hour`() {
        val zone = ZoneId.of("Asia/Manila")
        val times = warningTimes(LocalDate.of(2028, 3, 1), listOf(1, 0, 1), LocalTime.of(9, 0), zone)
        assertEquals(listOf(1, 0), times.map { it.first })
        assertEquals("2028-02-29T09:00", times.first().second.atZone(zone).toLocalDateTime().toString())
    }

    @Test
    fun `warning text says when`() {
        assertEquals("has expired", warningText(today.minusDays(1), today))
        assertEquals("expires today", warningText(today, today))
        assertEquals("expires tomorrow", warningText(today.plusDays(1), today))
        assertEquals("expires in 30 days", warningText(today.plusDays(30), today))
    }
}
