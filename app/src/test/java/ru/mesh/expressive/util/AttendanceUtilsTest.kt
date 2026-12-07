package ru.mesh.expressive.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.data.model.SchoolVisitRecord

class AttendanceUtilsTest {

    private fun visit(date: String, timeIn: String, timeOut: String) = SchoolVisitRecord(
        rawDate = date,
        timeIn = timeIn,
        timeOut = timeOut
    )

    @Test
    fun `keeps every visit of the same day in API order`() {
        val date = "2026-12-01"
        val morning = visit(date, "08:10", "12:30")
        val evening = visit(date, "13:05", "17:40")

        val grouped = groupVisitsByDate(listOf(morning, evening))

        assertEquals(listOf(morning, evening), grouped[date])
    }

    @Test
    fun `groups visits from different days separately`() {
        val first = visit("2026-12-01", "08:00", "12:00")
        val second = visit("2026-11-30", "09:00", "15:00")
        val third = visit("2026-12-01", "13:00", "18:00")

        val grouped = groupVisitsByDate(listOf(first, second, third))

        assertEquals(listOf(first, third), grouped["2026-12-01"])
        assertEquals(listOf(second), grouped["2026-11-30"])
    }

    @Test
    fun `ignores visits without a raw date`() {
        val grouped = groupVisitsByDate(
            listOf(
                visit("", "08:00", "12:00"),
                visit("2026-12-01", "13:00", "18:00")
            )
        )

        assertEquals(setOf("2026-12-01"), grouped.keys)
    }

    @Test
    fun `empty input produces empty map`() {
        assertTrue(groupVisitsByDate(emptyList()).isEmpty())
    }
}