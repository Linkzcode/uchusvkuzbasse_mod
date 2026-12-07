package ru.mesh.expressive.data.remote

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.data.model.LessonDetailDTO
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.WorkbookDataMapper
import ru.mesh.expressive.data.model.WorkbookLatestWorkDto
import ru.mesh.expressive.data.model.WorkbookPeriodDto
import ru.mesh.expressive.data.model.WorkbookSubjectDto
import ru.mesh.expressive.data.model.WorkbookSubjectWorkDto
import ru.mesh.expressive.data.model.WorkbookTimeUtils
import ru.mesh.expressive.data.model.WorkbookTimerStatus
import ru.mesh.expressive.data.model.WorkbookWorkDetailDto
import ru.mesh.expressive.data.model.WorkbookWorkType
import java.util.TimeZone

class WorkbookModelsAndApiTest {

    private val gson = Gson()

    @After
    fun resetRegion() {
        RegionRegistry.setActiveRegion(RegionRegistry.REGION_MOSCOW)
        RegionRegistry.setCollegeRoleId("32")
    }

    @Test
    fun `latest works mapper trims leading space in workType and sorts by date desc`() {
        val json = """
            [
              {
                "studentWorkId": 101,
                "lessonScheduleItemId": 2001,
                "lessonDate": "2026-11-20",
                "subject": { "id": 10, "name": " Алгебра " },
                "workType": " INDEPENDENT_WORK",
                "marks": [
                  {
                    "id": 501,
                    "gradeSystemType": "five_point",
                    "isPoint": false,
                    "values": [{ "gradeOrigin": "5", "criterionName": null }]
                  }
                ]
              },
              {
                "studentWorkId": 102,
                "lessonScheduleItemId": 2002,
                "lessonDate": "2026-11-28",
                "subject": { "id": 11, "name": "Физика" },
                "workType": "CONTROL_WORK",
                "marks": []
              }
            ]
        """.trimIndent()

        val type = object : TypeToken<List<WorkbookLatestWorkDto>>() {}.type
        val dtos: List<WorkbookLatestWorkDto> = gson.fromJson(json, type)
        val mapped = WorkbookDataMapper.mapLatestWorks(dtos)

        assertEquals(2, mapped.size)
        assertEquals(102L, mapped[0].studentWorkId)
        assertEquals(WorkbookWorkType.CONTROL_WORK, mapped[0].workType)

        assertEquals(101L, mapped[1].studentWorkId)
        assertEquals("Алгебра", mapped[1].subjectName)
        assertEquals(WorkbookWorkType.INDEPENDENT_WORK, mapped[1].workType)
        assertEquals("5", mapped[1].marks.first().values.first().gradeOrigin)
    }

    @Test
    fun `periods and subjects mappers filter invalid entries`() {
        val periodsJson = """
            [
              { "id": "PERIOD_1", "name": "I четверть", "startDate": "2026-09-01", "endDate": "2026-10-25" },
              { "id": "", "name": "Пустой", "startDate": "", "endDate": "" }
            ]
        """.trimIndent()
        val subjectsJson = """
            [
              { "id": 42, "name": "Русский язык" },
              { "id": 0, "name": "Невалидный" }
            ]
        """.trimIndent()

        val periods: List<WorkbookPeriodDto> = gson.fromJson(
            periodsJson,
            object : TypeToken<List<WorkbookPeriodDto>>() {}.type
        )
        val subjects: List<WorkbookSubjectDto> = gson.fromJson(
            subjectsJson,
            object : TypeToken<List<WorkbookSubjectDto>>() {}.type
        )

        val mappedPeriods = WorkbookDataMapper.mapPeriods(periods)
        val mappedSubjects = WorkbookDataMapper.mapSubjects(subjects)

        assertEquals(1, mappedPeriods.size)
        assertEquals("PERIOD_1", mappedPeriods[0].id)
        assertEquals(1, mappedSubjects.size)
        assertEquals(42L, mappedSubjects[0].id)
    }

    @Test
    fun `subject works mapper handles null topic and sorts newest first`() {
        val json = """
            [
              {
                "studentWorkId": 1,
                "lessonScheduleItemId": 10,
                "lessonDate": "2026-10-01",
                "lessonTopic": "   ",
                "workType": "INDEPENDENT_WORK",
                "marks": null
              },
              {
                "studentWorkId": 2,
                "lessonScheduleItemId": 11,
                "lessonDate": "2026-10-15",
                "lessonTopic": " Квадратные уравнения ",
                "workType": "INDEPENDENT_WORK",
                "marks": [{ "id": 9, "gradeSystemType": "five_point", "isPoint": true, "pointDate": "2026-10-20", "values": [] }]
              }
            ]
        """.trimIndent()

        val dtos: List<WorkbookSubjectWorkDto> = gson.fromJson(
            json,
            object : TypeToken<List<WorkbookSubjectWorkDto>>() {}.type
        )
        val mapped = WorkbookDataMapper.mapSubjectWorks(dtos)

        assertEquals(2, mapped.size)
        assertEquals("Квадратные уравнения", mapped[0].lessonTopic)
        assertTrue(mapped[0].marks.first().isPoint)
        assertNull(mapped[1].lessonTopic)
    }

    @Test
    fun `work detail mapper sorts files by orderNumber and hides files when archived`() {
        val activeJson = """
            {
              "studentWorkId": 500,
              "lessonScheduleItemId": 600,
              "lessonDate": "2026-11-25",
              "lessonTopic": "Линейные функции",
              "subjectName": "Алгебра",
              "workType": "INDEPENDENT_WORK",
              "marks": [],
              "taskFiles": [
                { "fileUuid": "u2", "fileName": "page2.jpg", "size": 200, "extension": "jpg", "orderNumber": 2, "fileLink": "https://a/2", "createdAt": "2026-11-25T10:00:00.000", "isArchived": false },
                { "fileUuid": "u1", "fileName": "page1.jpg", "size": 100, "extension": "jpg", "orderNumber": 1, "fileLink": "https://a/1", "createdAt": "2026-11-25T10:00:00.000", "isArchived": false }
              ],
              "workFiles": []
            }
        """.trimIndent()
        val archivedJson = """
            {
              "studentWorkId": 501,
              "lessonScheduleItemId": 601,
              "lessonDate": "2026-11-24",
              "subjectName": "Геометрия",
              "workType": "INDEPENDENT_WORK",
              "taskFiles": [
                { "fileUuid": "u3", "fileName": "old.jpg", "size": 100, "extension": "jpg", "orderNumber": 1, "fileLink": "https://a/3", "createdAt": "2026-11-24T10:00:00.000", "isArchived": true }
              ],
              "workFiles": [
                { "fileUuid": "u4", "fileName": "work.jpg", "size": 100, "extension": "jpg", "orderNumber": 1, "fileLink": "https://a/4", "createdAt": "2026-11-24T10:00:00.000", "isArchived": false }
              ]
            }
        """.trimIndent()

        val activeDetail = WorkbookDataMapper.mapWorkDetail(gson.fromJson(activeJson, WorkbookWorkDetailDto::class.java))
        assertFalse(activeDetail.isArchived)
        assertEquals(listOf("u1", "u2"), activeDetail.taskFiles.map { it.fileUuid })

        val archivedDetail = WorkbookDataMapper.mapWorkDetail(gson.fromJson(archivedJson, WorkbookWorkDetailDto::class.java))
        assertTrue(archivedDetail.isArchived)
        assertTrue(archivedDetail.taskFiles.isEmpty())
        assertTrue(archivedDetail.workFiles.isEmpty())
    }

    @Test
    fun `network client rewrites workbook requests for moscow fgis and college`() {
        val moscowReq = Request.Builder()
            .url("https://school.mos.ru/api/ej/workbook/v1/workBook/subjects/all?personId=abc")
            .header("Authorization", "Bearer tok123")
            .header("X-Mes-Subsystem", "familymp")
            .build()
        val moscowOut = MeshNetworkClient.applyRegionAndAuthHeaders(moscowReq, RegionRegistry.findById(77))
        assertEquals("school.mos.ru", moscowOut.url.host)
        assertEquals("/api/ej/workbook/v1/workBook/subjects/all", moscowOut.url.encodedPath)
        assertEquals("tok123", moscowOut.header("Auth-Token"))

        val fgisRegion = RegionRegistry.findById(50)
        val fgisOut = MeshNetworkClient.applyRegionAndAuthHeaders(moscowReq, fgisRegion)
        assertEquals("authedu.mosreg.ru", fgisOut.url.host)
        assertEquals("/api/ej/workbook/v1/workBook/subjects/all", fgisOut.url.encodedPath)
        assertEquals(fgisRegion.mesSubsystem, fgisOut.header("X-Mes-Subsystem"))
        assertEquals("tok123", fgisOut.header("Auth-Token"))

        val collegeReq = Request.Builder()
            .url("https://school.mos.ru/api/ej/workbook/v1/workbook/subjects/all?personId=abc")
            .header("Authorization", "Bearer tok123")
            .header("X-Mes-Subsystem", "familypom")
            .build()
        val collegeRegion = RegionRegistry.findById(RegionRegistry.REGION_MOSCOW_COLLEGE)
        val collegeOut = MeshNetworkClient.applyRegionAndAuthHeaders(collegeReq, collegeRegion, "32")
        assertEquals("/api/profeducation/workbook/v1/workbook/subjects/all", collegeOut.url.encodedPath)
        assertEquals("32", collegeOut.header("X-Mes-RoleId"))
        assertEquals("tok123", collegeOut.header("Auth-Token"))
    }

    @Test
    fun `active lessons selector keeps ongoing and non-expired lessons within 5 min grace period`() {
        val tz = TimeZone.getTimeZone("Europe/Moscow")
        val baseBeginSec = 1_796_110_000L
        val ongoing = LessonScheduleItem(
            id = "1001",
            subject = "Алгебра",
            date = "2026-12-01",
            startTime = "10:00",
            endTime = "10:45",
            beginUtcMs = baseBeginSec * 1000L,
            endUtcMs = (baseBeginSec + 45 * 60) * 1000L
        )
        val justEndedNotExpired = LessonScheduleItem(
            id = "ev_1002_2026-12-01",
            subject = "Физика",
            date = "2026-12-01",
            startTime = "09:00",
            endTime = "09:45",
            beginUtcMs = (baseBeginSec - 3600) * 1000L,
            endUtcMs = (baseBeginSec + 100) * 1000L // закончился 100с спустя baseBegin
        )
        val expiredLesson = LessonScheduleItem(
            id = "1003",
            subject = "История",
            date = "2026-12-01",
            startTime = "08:00",
            endTime = "08:45",
            beginUtcMs = (baseBeginSec - 7200) * 1000L,
            endUtcMs = (baseBeginSec - 400) * 1000L // закончился > 5 мин назад от nowMs
        )
        val canceledOngoing = ongoing.copy(id = "1004", subject = "Химия", isCanceled = true)

        val nowMs = (baseBeginSec + 200) * 1000L
        val active = WorkbookTimeUtils.selectActiveLessons(
            listOf(justEndedNotExpired, expiredLesson, canceledOngoing, ongoing),
            nowMs = nowMs,
            timeZone = tz
        )

        assertEquals(2, active.size)
        assertEquals(1001L, active[0].lessonScheduleItemId)
        assertEquals(WorkbookTimerStatus.IN_PROGRESS, active[0].timerStatus(nowMs))
        assertEquals(1002L, active[1].lessonScheduleItemId)
        assertEquals(WorkbookTimerStatus.GRACE_PERIOD, active[1].timerStatus(nowMs))
        assertEquals("03:20", WorkbookTimeUtils.formatRemainingTimer(active[1].remainingMs(nowMs)))
    }

    @Test
    fun `lesson detail dto parses begin_utc end_utc and student_work files`() {
        val json = """
            {
              "id": 555,
              "subject_name": "Геометрия",
              "begin_utc": 1796110000,
              "end_utc": 1796112700,
              "student_work": {
                "student_work_id": 777,
                "variant": 3,
                "files": [
                  {
                    "id": "uuid-teacher-1",
                    "ordinal": 1,
                    "type": "jpg",
                    "size": 12000,
                    "file_url": "https://school.mos.ru/img1.jpg",
                    "uploaded_by": "teacher"
                  },
                  {
                    "id": "uuid-student-2",
                    "ordinal": 2,
                    "type": "png",
                    "size": 24000,
                    "file_url": "https://school.mos.ru/img2.png",
                    "uploaded_by": "student"
                  }
                ]
              }
            }
        """.trimIndent()

        val dto = gson.fromJson(json, LessonDetailDTO::class.java)
        assertEquals(1796110000L, dto.beginUtc)
        assertEquals(1796112700L, dto.endUtc)
        assertEquals(777L, dto.studentWork?.studentWorkId)
        assertEquals(3, dto.studentWork?.variant)
        assertEquals("teacher", dto.studentWork?.files?.get(0)?.uploadedBy)
        assertEquals("student", dto.studentWork?.files?.get(1)?.uploadedBy)
    }
}
