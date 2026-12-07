package ru.mesh.expressive.data.repository

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.mesh.expressive.data.model.StudyPeriodOption
import ru.mesh.expressive.data.repository.ruobr.RuobrMapper
import ru.mesh.expressive.util.DateUtils

class RuobrPeriodGradesTest {
    @Test
    fun keepsOfficialPeriodAverageWithPartialMarksAndIgnoresZeroFinal() {
        val payload = JsonParser.parseString(
            """{"data":{"now_year":[
              {"period_text":"Quarter 2","period_start":"04.11.2026","period_end":"30.12.2026","qs_sub":[
                {"name":"Biology","avg":4.0,"control_mark":0,"qs_mark":[{"mark":"3","date":"07.12.2026"}]},
                {"name":"Physics","avg":4.5,"control_mark":"5"},
                {"name":"Club","avg":0,"control_mark":"0"}
              ]}
            ]}}"""
        )
        val subjects = RuobrMapper.toSubjectSummariesFromPeriods(payload, 4.0).associateBy { it.subject }
        val period = StudyPeriodOption(
            id = "2", title = "2nd quarter", startDate = "2026-11-04", endDate = "2026-12-30"
        )

        val biology = DateUtils.scopeSubjectToPeriod(subjects.getValue("Biology"), period, true, null, "2026-12-07", true)
        val physics = DateUtils.scopeSubjectToPeriod(subjects.getValue("Physics"), period, true, null, "2026-12-07", true)

        assertEquals(4.0, biology.averageMark, 0.001)
        assertEquals(listOf(3), biology.marks.map { it.value })
        assertNull(biology.finalMark)
        assertEquals(4.5, physics.averageMark, 0.001)
        assertEquals("5", physics.finalMark)
        assertNull(subjects.getValue("Club").finalMark)
    }
}
