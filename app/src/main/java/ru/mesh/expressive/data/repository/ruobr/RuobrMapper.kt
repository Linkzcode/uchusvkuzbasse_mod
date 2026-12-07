package ru.mesh.expressive.data.repository.ruobr

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import ru.mesh.expressive.data.model.AttendanceSummary
import ru.mesh.expressive.data.model.AchievementDirection
import ru.mesh.expressive.data.model.AchievementProject
import ru.mesh.expressive.data.model.AchievementsInfo
import ru.mesh.expressive.data.model.ActivityEventItem
import ru.mesh.expressive.data.model.ActivityFeed
import ru.mesh.expressive.data.model.ArrearItem
import ru.mesh.expressive.data.model.ClassmateItem
import ru.mesh.expressive.data.model.CorePeriodItemDTO
import ru.mesh.expressive.data.model.DynamicsPoint
import ru.mesh.expressive.data.model.MailMessageItem
import ru.mesh.expressive.data.model.PerformanceExtras
import ru.mesh.expressive.data.model.SubjectHighlight
import ru.mesh.expressive.data.model.HomeworkAttachmentItem
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonMaterialItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.MealMenuItem
import ru.mesh.expressive.data.model.MealTransaction
import ru.mesh.expressive.data.model.MealsBalance
import ru.mesh.expressive.data.model.RatingInfo
import ru.mesh.expressive.data.model.RatingSubjectMark
import ru.mesh.expressive.data.model.RatingSubjectPlace
import ru.mesh.expressive.data.model.SchoolVisitRecord
import ru.mesh.expressive.data.model.StudentProfile
import ru.mesh.expressive.data.model.SubjectPeriodInfo
import ru.mesh.expressive.data.model.SubjectSummary
import ru.mesh.expressive.data.remote.ruobr.RuobrAccount
import ru.mesh.expressive.data.remote.ruobr.RuobrJson
import ru.mesh.expressive.data.remote.ruobr.RuobrLesson
import ru.mesh.expressive.data.remote.ruobr.RuobrLessonDoc
import ru.mesh.expressive.data.remote.ruobr.RuobrMark
import ru.mesh.expressive.data.remote.ruobr.RuobrPerformanceSummary
import ru.mesh.expressive.data.remote.ruobr.RuobrPeriod
import ru.mesh.expressive.data.remote.ruobr.RuobrSubjectPerformance
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Мапперы ruobr → доменные модели приложения.
 *
 * Домен (`StudentProfile`, `LessonScheduleItem`, `HomeworkItem`, `SubjectSummary`,
 * `MarkItem`, `MealsBalance`, `AttendanceSummary`) остаётся прежним, поэтому
 * экраны, виджеты и калькулятор среднего балла работают без изменений.
 */
object RuobrMapper {

    private val ISO = DateTimeFormatter.ISO_LOCAL_DATE

    // ---------------------------- Даты и время ----------------------------

    /** Приводит дату ruobr к ISO `yyyy-MM-dd`, как ждёт остальное приложение. */
    fun normalizeDate(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        // Отрезаем время, если пришло "2026-12-04T08:30:00".
        val datePart = s.substringBefore('T').substringBefore(' ').trim()
        Regex("^(\\d{2})[./-](\\d{2})[./-](\\d{4})$").find(datePart)?.let { m ->
            val (d, mo, y) = m.destructured
            return runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()).format(ISO) }
                .getOrDefault("")
        }
        Regex("^(\\d{4})[./-](\\d{2})[./-](\\d{2})$").find(datePart)?.let { m ->
            val (y, mo, d) = m.destructured
            return runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()).format(ISO) }
                .getOrDefault("")
        }
        return datePart
    }

    /** Оставляет `HH:mm` из `08:30`, `8:30:00`, `08.30`. */
    fun normalizeTime(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        val m = Regex("(\\d{1,2})[:.](\\d{2})").find(s) ?: return s.take(5)
        val h = m.groupValues[1].toIntOrNull() ?: return s
        val min = m.groupValues[2]
        return "%02d:%s".format(h, min)
    }

    // ---------------------------- Аккаунты и профиль ----------------------------

    fun toAccounts(element: JsonElement?): List<RuobrAccount> {
        val arrayItems = RuobrJson.array(element)
        val items = arrayItems.ifEmpty { accountObjects(element) }
        return items.mapNotNull { item ->
            val o = RuobrJson.obj(item) ?: return@mapNotNull null
            RuobrAccount(
                // В живом /ba/cabinet/accounts/ ребёнок передаётся в `id`.
                childId = RuobrJson.long(o, "id", "child_id", "id_child", "childId"),
                id = RuobrJson.long(o, "id"),
                accountUid = RuobrJson.str(o, "uid_account", "uid", "account_uid"),
                childName = RuobrJson.str(o, "child_name", "child_fio", "fio"),
                fio = RuobrJson.str(o, "fio"),
                name = RuobrJson.str(o, "name"),
                firstName = RuobrJson.str(o, "first_name"),
                lastName = RuobrJson.str(o, "last_name"),
                middleName = RuobrJson.str(o, "middle_name"),
                defaultChild = RuobrJson.bool(o, "default_child", "is_default"),
                canSwitch = RuobrJson.bool(o, "can_switch"),
                isStudent = RuobrJson.bool(o, "is_student"),
                schoolName = RuobrJson.str(o, "edu_org_name", "school_name", "org_name"),
                eduName = RuobrJson.str(o, "edu_name"),
                classNum = RuobrJson.str(o, "class_num", "class_name", "klass"),
                groupName = RuobrJson.str(o, "group_name"),
                groupId = RuobrJson.long(o, "group_id"),
                schoolId = RuobrJson.long(o, "school_id"),
                snils = RuobrJson.str(o, "snils_number", "snils"),
                photo = RuobrJson.str(o, "photo", "user_img", "photo_or_icon"),
                schoolIsFood = RuobrJson.bool(o, "school_is_food"),
                schoolIsTourniquet = RuobrJson.bool(o, "school_is_tourniquet"),
                eduYear = RuobrJson.str(o, "edu_year", "school_year"),
                eduForm = RuobrJson.str(o, "edu_form_str")
            )
        }
    }

    /**
     * `/ba/cabinet/accounts/` иногда приходит не массивом, а объектом,
     * где ключ — id ребёнка, либо вложенной обёрткой `{"data": {...}}`.
     */
    private fun accountObjects(element: JsonElement?): List<JsonElement> {
        val o = RuobrJson.obj(element) ?: return emptyList()
        val accountKeys = listOf(
            "child_id", "id_child", "childId", "uid_account", "account_uid",
            "fio", "child_name", "first_name", "last_name"
        )
        if (accountKeys.any { o.has(it) }) return listOf(o)
        val out = mutableListOf<JsonElement>()
        for ((_, value) in o.entrySet()) {
            when {
                value.isJsonArray -> out.addAll(value.asJsonArray.toList())
                value.isJsonObject -> out.addAll(accountObjects(value))
            }
        }
        return out
    }

    fun toStudentProfile(account: RuobrAccount?, gpa: Double = 0.0): StudentProfile {
        if (account == null) return StudentProfile()
        val fioParts = account.displayName.split(' ')
        val lastName = account.lastName?.takeIf { it.isNotBlank() } ?: fioParts.getOrNull(0).orEmpty()
        val firstName = account.firstName?.takeIf { it.isNotBlank() } ?: fioParts.getOrNull(1).orEmpty()
        val middleName = account.middleName?.takeIf { it.isNotBlank() } ?: fioParts.getOrNull(2).orEmpty()
        return StudentProfile(
            id = account.childId?.toString() ?: account.accountUid.orEmpty(),
            profileId = account.childId ?: 0L,
            personId = account.childId ?: 0L,
            contingentGuid = account.accountUid.orEmpty(),
            classUid = account.groupId?.toString().orEmpty(),
            classUnitId = account.groupId ?: 0L,
            schoolId = account.schoolId ?: 0L,
            globalSchoolId = account.schoolId ?: 0L,
            firstName = firstName,
            lastName = lastName,
            middleName = middleName,
            className = account.displayClass,
            schoolName = account.displaySchool,
            gpa = gpa,
            avatarUrl = account.photo?.takeIf { it.isNotBlank() },
            gradeBookNumber = account.snils.orEmpty()
        )
    }

    // ---------------------------- Расписание ----------------------------

    /**
     * Подтверждённый ответ `/ba/timetable2/v2/`:
     * `{"lessons":[...], "success":true, "holidays":[...]}`.
     * Уроки лежат сразу в `lessons[]`, а не в `days[]`/`items[]`.
     */
    fun toLessons(element: JsonElement?): List<LessonScheduleItem> {
        val root = RuobrJson.unwrap(element, "data", "result")
        val explicit = when {
            root != null && root.get("lessons")?.isJsonArray == true ->
                root.getAsJsonArray("lessons").toList()
            element != null && element.isJsonArray -> element.asJsonArray.toList()
            else -> emptyList()
        }
        if (explicit.isNotEmpty()) {
            return explicit.mapNotNull { el -> RuobrJson.obj(el)?.let { toLesson(it, "") } }
        }

        // Резерв для старых ответов: дни с вложенным `lessons[]` или плоский массив.
        val out = mutableListOf<LessonScheduleItem>()
        for (dayEl in RuobrJson.array(element)) {
            val dayObj = RuobrJson.obj(dayEl)
            if (dayObj != null && dayObj.has("lessons")) {
                val dayDate = normalizeDate(RuobrJson.str(dayObj, "date", "date_less", "day"))
                for (lessonEl in RuobrJson.array(dayObj.get("lessons"))) {
                    RuobrJson.obj(lessonEl)?.let { lo ->
                        toLesson(lo, dayDate)?.let { out.add(it) }
                    }
                }
            } else if (dayObj != null) {
                toLesson(dayObj, "")?.let { out.add(it) }
            }
        }
        return out
    }

    /** Праздничные дни из ответа расписания. */
    fun toHolidays(element: JsonElement?): List<String> {
        val root = RuobrJson.unwrap(element, "data", "result") ?: return emptyList()
        val raw = root.get("holidays")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return raw.mapNotNull { el ->
            when {
                el.isJsonPrimitive -> normalizeDate(el.asString).takeIf { it.isNotBlank() }
                else -> RuobrJson.obj(el)?.let { o ->
                    normalizeDate(RuobrJson.str(o, "date", "holiday_date", "day"))
                        .takeIf { it.isNotBlank() }
                }
            }
        }
    }

    private fun toLesson(o: JsonObject, dayDate: String): LessonScheduleItem? {
        val subject = RuobrJson.str(o, "discipline_name", "subject_name", "name_subject", "subject")
        val date = normalizeDate(RuobrJson.str(o, "date", "date_less", "lesson_date")).ifBlank { dayDate }
        if (subject.isNullOrBlank() && date.isBlank()) return null

        val lessonNumRaw = RuobrJson.str(o, "lesson_num", "lessons_value", "num", "lesson_number")
        val lessonNum = lessonNumRaw?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        val journalId = RuobrJson.long(o, "id_jrnl", "lesson_id", "id")
        val docs = parseDocs(o)
        val hwDocText = docs.firstOrNull {
            it.typeName.contains("домаш", ignoreCase = true) ||
                it.typeName.contains("homework", ignoreCase = true)
        }?.title
        val hwText = homeworkText(o) ?: meaningfulHomework(hwDocText)
        val note = RuobrJson.str(o, "lesson_note", "topic", "lesson_topic")
        val teacher = RuobrJson.str(o, "teacher")
            ?: run {
                val list = o.get("teacher_list")
                if (list != null && list.isJsonArray) {
                    list.asJsonArray.mapNotNull { it.takeIf { e -> e.isJsonPrimitive }?.asString }
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                        .takeIf { it.isNotBlank() }
                } else null
            }
        val canceled = RuobrJson.bool(o, "lesson_status_cancel", "is_cancelled", "is_canceled") == true
        val start = normalizeTime(RuobrJson.str(o, "time_start", "time_start_jrnl", "begin_time"))
        val end = normalizeTime(RuobrJson.str(o, "time_end", "end_time"))
        val room = RuobrJson.str(o, "room_number", "room_name", "cabinet")

        return LessonScheduleItem(
            id = (journalId ?: 0L).let { if (it > 0L) it.toString() else "ruobr_${date}_${lessonNum}_${subject.orEmpty().hashCode()}" },
            subject = subject.orEmpty(),
            subjectId = RuobrJson.long(o, "subject_id", "discipline_id6", "discipline_id") ?: 0L,
            date = date,
            lessonNumber = if (lessonNum > 0) lessonNum else 1,
            startTime = start,
            endTime = end,
            room = room.orEmpty(),
            teacherName = teacher.orEmpty(),
            isCanceled = canceled,
            homework = hwText?.takeIf { it.isNotBlank() },
            topic = note?.takeIf { it.isNotBlank() },
            fileMaterials = docs.filter { it.isFile },
            testMaterials = docs.filter { !it.isFile },
            materialsCount = docs.size
        )
    }

    private fun parseDocs(o: JsonObject): List<LessonMaterialItem> {
        val raw = o.get("docs_for_lesson") ?: o.get("docs") ?: return emptyList()
        val items = if (raw.isJsonArray) raw.asJsonArray.toList() else listOf(raw)
        return items.mapNotNull { el ->
            val d = RuobrJson.obj(el) ?: return@mapNotNull null
            val url = RuobrJson.str(d, "file_url", "url", "link")
            val title = RuobrJson.str(d, "title", "file_name", "name") ?: return@mapNotNull null
            val type = RuobrJson.str(d, "type_doc", "type", "type_name").orEmpty()
            LessonMaterialItem(
                title = title,
                typeName = type.ifBlank { if (url.isNullOrBlank()) "Материал" else "Файл" },
                url = url,
                isFile = !url.isNullOrBlank() && !type.contains("тест", ignoreCase = true)
            )
        }
    }

    // ---------------------------- Оценки ----------------------------

    /**
     * Текущие оценки из `/ba/new_mark/history/`.
     *
     * `data.retro_year[]` — архив прошлых лет (`old_mark`, `year`), его нельзя
     * показывать как оценки текущего периода, поэтому массив не читается.
     */
    fun toMarks(element: JsonElement?): List<MarkItem> {
        val root = RuobrJson.obj(element)
        val data = dataObject(element)
        val direct = if (element != null && element.isJsonArray) {
            element.asJsonArray.toList()
        } else {
            emptyList()
        }
        val dataArray = root?.get("data")
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.toList()
            .orEmpty()
        val fromData = arrayValue(data, "marks", "history", "current_marks", "marks_current", "items")
        val fromRoot = arrayValue(root, "marks", "history", "current_marks", "marks_current")
        val items = when {
            direct.isNotEmpty() -> direct
            dataArray.isNotEmpty() -> dataArray
            fromData.isNotEmpty() -> fromData
            fromRoot.isNotEmpty() -> fromRoot
            else -> emptyList()
        }
        return items.mapNotNull { el ->
            RuobrJson.obj(el)?.let { toMark(it) }
        }
    }

    fun toMark(o: JsonObject): MarkItem? {
        val rawValue = RuobrJson.str(o, "mark", "int_mark", "mark_value", "value")
        val intMark = RuobrJson.int(o, "int_mark", "mark", "mark_value")
        if (rawValue.isNullOrBlank() && intMark == null) return null
        val raw = rawValue?.trim().orEmpty().ifBlank { intMark?.toString().orEmpty() }
        val numeric = intMark ?: raw.filter { it.isDigit() }.toIntOrNull() ?: 0
        val kind = RuobrJson.str(o, "mark_kind", "kind", "control_mark", "control_form_name")
        val subject = RuobrJson.str(o, "subject_name", "subject_text", "subject", "discipline_name", "name_subject").orEmpty()
        val date = normalizeDate(RuobrJson.str(o, "mark_date", "date_given", "date", "date_add"))
        val oldMark = RuobrJson.str(o, "old_mark")
        return MarkItem(
            id = (RuobrJson.long(o, "mark_id", "id") ?: 0L).let {
                if (it > 0L) it.toString() else "m_${date}_${subject.hashCode()}_${raw.hashCode()}"
            },
            subject = subject,
            subjectId = RuobrJson.long(o, "subject_id", "discipline_id6", "discipline_id") ?: 0L,
            value = numeric,
            rawValue = raw,
            weight = RuobrJson.double(o, "weight", "mark_weight") ?: 1.0,
            date = date,
            topic = RuobrJson.str(o, "lesson_note", "topic", "comment").orEmpty(),
            isExam = kind?.contains("итог", ignoreCase = true) == true ||
                kind?.contains("контроль", ignoreCase = true) == true ||
                RuobrJson.bool(o, "mark_itg", "is_itog") == true,
            controlFormName = kind,
            comment = RuobrJson.str(o, "lesson_note", "comment"),
            createdAt = RuobrJson.str(o, "date_add", "created_at", "mark_date"),
            hasCorrection = !oldMark.isNullOrBlank() && oldMark != raw
        )
    }

    /**
     * `/ba/new_mark/performance/` в живой сессии отдаёт не массив предметов,
     * а объект `data` с `avg_all_sub`, `qs_periods`, `10_mark`.
     * Массив предметов поддерживается как резерв для других школ.
     */
    fun toPerformance(element: JsonElement?): List<RuobrSubjectPerformance> {
        val data = dataObject(element)
        if (data != null && (data.has("avg_all_sub") || data.has("qs_periods"))) {
            return emptyList()
        }
        val items = when {
            element != null && element.isJsonArray -> element.asJsonArray.toList()
            data != null -> arrayField(data, "subjects", "performance", "items", "list", "data")
            else -> emptyList()
        }
        return items.mapNotNull { el ->
            val o = RuobrJson.obj(el) ?: return@mapNotNull null
            RuobrSubjectPerformance(
                subjectId = RuobrJson.long(o, "subject_id", "discipline_id6", "id"),
                subjectName = RuobrJson.str(o, "subject_name", "discipline_name", "name"),
                avgMark = RuobrJson.double(o, "avg_mark", "average", "avg"),
                avgMarkYear = RuobrJson.double(o, "avg_mark_year"),
                marksCount = RuobrJson.int(o, "marks_count"),
                marksCountYear = RuobrJson.int(o, "marks_count_year"),
                controlMark = RuobrJson.str(o, "control_mark", "mark_itg")?.takeUnless { it.trim() == "0" },
                marksDistribution = null
            )
        }
    }

    /** `data.avg_all_sub`, `data.qs_periods`, `data.10_mark` из performance. */
    fun toPerformanceSummary(element: JsonElement?): RuobrPerformanceSummary {
        val data = dataObject(element) ?: return RuobrPerformanceSummary()
        return RuobrPerformanceSummary(
            avgAllSub = RuobrJson.double(data, "avg_all_sub", "avg_mark", "average"),
            periods = parsePeriodsArray(data.get("qs_periods")),
            distribution = parseDistribution(data.get("10_mark") ?: data.get("marks_distribution")),
            countDayToHd = RuobrJson.int(data, "count_day_to_hd"),
            actualDate = RuobrJson.str(data, "actual_date")
        )
    }

    /**
     * Оценки из `/ba/new_mark/performance/`: `data.10_mark[]`
     * c полями `mark`, `mark_date`, `subject_text`, `subject`.
     *
     * Отдельный `/ba/new_mark/history/` в этой школе отдаёт только
     * `data.retro_year` (итоговые за прошлые годы) — текущих оценок там нет.
     */
    fun toPerformanceMarks(element: JsonElement?): List<MarkItem> {
        val data = dataObject(element) ?: return emptyList()
        val items = arrayValue(data, "10_mark", "marks", "marks_list", "current_marks")
        if (items.isEmpty()) return emptyList()
        return items.mapNotNull { el -> RuobrJson.obj(el)?.let { toMark(it) } }
            .filter { it.subject.isNotBlank() || it.rawValue.isNotBlank() }
    }

    /** `/ba/period_summary/`: `data.overview` + `data.marks_distribution`. */
    fun toRating(element: JsonElement?): RatingInfo {
        val data = dataObject(element) ?: return RatingInfo()
        val overview = objField(data, "overview") ?: data
        val distBlock = objField(data, "marks_distribution")
        val avg = RuobrJson.double(overview, "avg_mark", "average")
        return RatingInfo(
            classRank = RuobrJson.int(overview, "place_in_class", "place") ?: 0,
            totalInClass = RuobrJson.int(overview, "students_count") ?: 0,
            parallelRank = RuobrJson.int(overview, "place_in_parallel", "statistics_place") ?: 0,
            totalInParallel = 0,
            score = ((avg ?: 0.0) * 20).toInt(),
            rankChange = 0,
            averageMark = avg ?: 0.0,
            averageMarkYear = RuobrJson.double(overview, "avg_mark_year") ?: 0.0,
            marksCount = RuobrJson.int(overview, "marks_count") ?: 0,
            marksCountYear = RuobrJson.int(overview, "marks_count_year") ?: 0,
            arrearsCount = RuobrJson.int(overview, "arrears_count") ?: 0,
            marksDistribution = parseDistribution(
                distBlock?.get("distribution") ?: data.get("distribution")
            ),
            subjectMarks = parseSubjectMarks(
                distBlock?.get("by_subject") ?: data.get("by_subject")
            )
        )
    }

    /**
     * `/ba/new_mark/place/` в живой сессии: `data.place_in_class[]` —
     * место по каждому предмету (`name_subject`, `my_res`, `place`).
     */
    fun toPlace(element: JsonElement?): RatingInfo {
        val root = RuobrJson.obj(element) ?: return RatingInfo()
        val data = dataObject(element) ?: root
        val items = when {
            element != null && element.isJsonArray -> element.asJsonArray.toList()
            else -> arrayValue(data, "place_in_class", "places", "subjects", "items")
                .ifEmpty { arrayValue(root, "place_in_class") }
        }
        val places = items.mapNotNull { el ->
            val o = RuobrJson.obj(el) ?: return@mapNotNull null
            val name = RuobrJson.str(o, "name_subject", "subject_name", "subject", "name")
                ?: return@mapNotNull null
            RatingSubjectPlace(
                subject = name,
                averageMark = RuobrJson.double(o, "my_res", "avg", "avg_mark") ?: 0.0,
                place = RuobrJson.int(o, "place") ?: 0
            )
        }
        if (places.isNotEmpty()) {
            val valid = places.map { it.averageMark }.filter { it > 0.0 }
            val avg = if (valid.isNotEmpty()) valid.average() else 0.0
            return RatingInfo(
                score = (avg * 20).toInt(),
                averageMark = avg,
                subjectPlaces = places.sortedWith(
                    compareBy<RatingSubjectPlace>(
                        { if (it.place > 0) 0 else 1 },
                        { if (it.place > 0) it.place else Int.MAX_VALUE },
                        { it.subject.lowercase() }
                    )
                )
            )
        }

        // Старый формат: объект с общей позицией.
        val place = RuobrJson.int(data, "place_in_class", "place_number", "place") ?: 0
        val total = RuobrJson.int(data, "students_count", "count_student", "total") ?: 0
        return RatingInfo(
            classRank = place,
            totalInClass = total,
            parallelRank = RuobrJson.int(data, "place_in_parallel", "statistics_place") ?: 0,
            totalInParallel = 0,
            score = ((RuobrJson.double(data, "avg_mark", "average") ?: 0.0) * 20).toInt(),
            rankChange = 0
        )
    }

    /**
     * Периоды из `/ba/new_mark/performance/` (`data.qs_periods`) или
     * `/ba/period_summary/` (`data.periods`, `data.current_period`).
     */
    fun toPeriods(element: JsonElement?): List<RuobrPeriod> {
        if (element != null && element.isJsonArray) {
            return element.asJsonArray.mapNotNull { el -> RuobrJson.obj(el)?.let { toPeriod(it) } }
                .distinctBy { "${it.periodNum}|${it.periodName}|${it.periodStart}" }
        }
        val data = dataObject(element) ?: return emptyList()
        val root = RuobrJson.obj(element)
        val out = mutableListOf<RuobrPeriod>()
        out += parsePeriodsArray(data.get("qs_periods"))
        out += parsePeriodsArray(data.get("periods"))
        out += parsePeriodsArray(root?.get("periods"))
        objField(data, "current_period")?.let { cp -> toPeriod(cp)?.let { out += it } }
        return out
            .filter {
                it.periodNum != null ||
                    !it.periodName.isNullOrBlank() ||
                    !it.periodStart.isNullOrBlank()
            }
            .distinctBy { "${it.periodNum}|${it.periodName}|${it.periodStart}" }
            .sortedBy { it.periodNum ?: Int.MAX_VALUE }
    }

    private fun parsePeriodsArray(el: JsonElement?): List<RuobrPeriod> {
        if (el == null || el.isJsonNull) return emptyList()
        return when {
            el.isJsonArray -> el.asJsonArray.mapNotNull { item ->
                RuobrJson.obj(item)?.let { toPeriod(it) }
            }
            el.isJsonObject -> {
                val o = el.asJsonObject
                val single = toPeriod(o)
                if (single != null) {
                    listOf(single)
                } else {
                    val arr = arrayField(o, "periods", "qs_periods", "items", "list")
                    if (arr.isNotEmpty()) {
                        arr.mapNotNull { item -> RuobrJson.obj(item)?.let { toPeriod(it) } }
                    } else {
                        o.entrySet().mapNotNull { (_, value) ->
                            RuobrJson.obj(value)?.let { toPeriod(it) }
                        }
                    }
                }
            }
            else -> emptyList()
        }
    }

    private fun toPeriod(o: JsonObject): RuobrPeriod? {
        val num = RuobrJson.int(o, "num", "period_num", "id")
        val name = RuobrJson.str(o, "text", "period_name", "name", "title")
        val start = normalizeDate(
            RuobrJson.str(o, "date_start", "period_start", "start", "begin_date")
        )
        val end = normalizeDate(RuobrJson.str(o, "date_end", "period_end", "end"))
        val result = RuobrJson.str(o, "period_result", "result", "mark", "mark_result")
        if (num == null && name.isNullOrBlank() && start.isBlank() && end.isBlank() && result.isNullOrBlank()) {
            return null
        }
        return RuobrPeriod(
            periodNum = num,
            periodName = name,
            periodStart = start,
            periodEnd = end,
            periodResult = result,
            periodText = RuobrJson.str(o, "period_text"),
            yearPeriod = RuobrJson.str(o, "year_period", "edu_year"),
            currentPeriod = RuobrJson.int(o, "current_period"),
            isYear = RuobrJson.bool(o, "is_year") == true ||
                name?.contains("год", ignoreCase = true) == true,
            halfYear = RuobrJson.int(o, "half_year")
        )
    }

    fun toCorePeriods(periods: List<RuobrPeriod>): List<CorePeriodItemDTO> =
        periods.map { p ->
            CorePeriodItemDTO(
                id = p.periodNum?.toLong(),
                name = p.periodName ?: p.periodNum?.let { "Период $it" },
                beginDate = p.periodStart,
                endDate = p.periodEnd,
                isVacation = false
            )
        }

    /**
     * Собирает сводку по предметам: серверный `avg_mark` приоритетнее
     * локального расчёта, но если его нет — считаем сами по всем оценкам.
     * Калькулятор среднего балла (`MarkCalculatorEngine`) работает уже
     * с готовыми [MarkItem], поэтому веса и даты сохраняются как есть.
     */
    fun toSubjectSummaries(
        marks: List<MarkItem>,
        performance: List<RuobrSubjectPerformance>,
        periods: List<RuobrPeriod>,
        targetMark: Double,
        ratingSubjects: List<RatingSubjectMark> = emptyList()
    ): List<SubjectSummary> {
        val bySubject = marks.groupBy { it.subject.ifBlank { "Предмет" } }
        val names = LinkedHashSet<String>()
        names.addAll(performance.mapNotNull { it.subjectName?.takeIf { n -> n.isNotBlank() } })
        names.addAll(ratingSubjects.mapNotNull { it.subject.takeIf { n -> n.isNotBlank() } })
        names.addAll(bySubject.keys)

        return names.map { name ->
            val subjectMarks = (bySubject[name] ?: emptyList()).sortedByDescending { it.date }
            val perf = performance.firstOrNull {
                it.subjectName.equals(name, ignoreCase = true)
            }
            val ratingSubject = ratingSubjects.firstOrNull {
                it.subject.equals(name, ignoreCase = true)
            }
            val numeric = subjectMarks.map { it.value }.filter { it in 2..5 }
            val avg = perf?.avgMark?.takeIf { it > 0.0 }
                ?: ratingSubject?.averageMark?.takeIf { it > 0.0 }
                ?: if (numeric.isNotEmpty()) numeric.average() else 0.0
            val periodInfos = if (subjectMarks.isEmpty()) {
                emptyList()
            } else {
                periods
                    .filter { it.isYear != true }
                    .map { p -> buildPeriodInfo(p, subjectMarks, avg) }
            }
            SubjectSummary(
                subject = name,
                subjectId = perf?.subjectId ?: subjectMarks.firstOrNull()?.subjectId ?: 0L,
                averageMark = avg,
                finalMark = perf?.controlMark?.takeIf { it.isNotBlank() }
                    ?: periods.lastOrNull { it.periodResult?.isNotBlank() == true }?.periodResult,
                marks = subjectMarks,
                periods = periodInfos,
                targetMark = targetMark,
                marksDistribution = ratingSubject?.marksDistribution.orEmpty()
            )
        }.sortedBy { it.subject.lowercase() }
    }

    // ---------------------------- Домашние задания ----------------------------

    /**
     * ДЗ в ruobr приходит внутри урока (`homework`), отдельного списка нет.
     * `isDone` хранится локально в сессии (отметка `/ba/check_accomplishment_task/`).
     */
    fun toHomework(
        lessons: List<LessonScheduleItem>,
        doneKeys: Set<String>
    ): List<HomeworkItem> = lessons.mapNotNull { lesson ->
        val text = lesson.homework?.trim().orEmpty()
        if (text.isBlank()) return@mapNotNull null
        val key = homeworkKey(lesson.date, lesson.subject, lesson.lessonNumber)
        HomeworkItem(
            id = key,
            homeworkEntryStudentId = lesson.id.toLongOrNull(),
            lessonId = lesson.id.toLongOrNull(),
            subject = lesson.subject,
            subjectId = lesson.subjectId,
            description = text,
            date = lesson.date,
            dueDate = lesson.date,
            isDone = doneKeys.contains(key),
            attachments = lesson.fileMaterials.mapIndexed { index, m ->
                HomeworkAttachmentItem(
                    id = index.toLong(),
                    fileId = index.toLong(),
                    name = m.title,
                    url = m.url.orEmpty()
                )
            },
            teacherFiles = lesson.fileMaterials,
            testMaterials = lesson.testMaterials,
            materialsCount = lesson.materialsCount,
            rawDueDate = lesson.date,
            rawTargetDate = lesson.date,
            targetDate = lesson.date,
            assignedDate = lesson.date
        )
    }

    /**
     * ДЗ отдельным списком: `homeworks[]` / `homework_list[]` / `tasks[]` / `dz[]`
     * в корне расписания или в `data`. В `libapp.so` отдельного эндпоинта нет —
     * если сервер всё же вернёт такой массив, он будет показан.
     */
    fun toHomeworkExtras(
        element: JsonElement?,
        doneKeys: Set<String>
    ): List<HomeworkItem> {
        val root = RuobrJson.obj(element) ?: return emptyList()
        val data = dataObject(element) ?: root
        val entries = (
            arrayField(data, "homeworks", "homework_list", "tasks", "dz") +
                arrayField(root, "homeworks", "homework_list", "tasks", "dz")
            ).distinct()
        return entries.mapNotNull { el ->
            val o = RuobrJson.obj(el) ?: return@mapNotNull null
            val text = homeworkText(o) ?: return@mapNotNull null
            val date = normalizeDate(
                RuobrJson.str(o, "date", "date_task", "date_give", "lesson_date", "assigned_date")
            )
            val due = normalizeDate(
                RuobrJson.str(o, "due_date", "date_end", "deadline", "date_due")
            ).ifBlank { date }
            val subject = RuobrJson.str(
                o, "subject", "subject_name", "discipline_name", "name_subject"
            ).orEmpty()
            if (subject.isBlank() && date.isBlank()) return@mapNotNull null
            val lessonNum = RuobrJson.str(o, "lesson_num", "lessons_value", "num")
                ?.filter { it.isDigit() }?.toIntOrNull() ?: 1
            val key = homeworkKey(date, subject, lessonNum)
            val entryId = RuobrJson.long(o, "id", "homework_id", "lesson_id", "id_jrnl")
            HomeworkItem(
                id = key,
                homeworkEntryStudentId = entryId,
                lessonId = RuobrJson.long(o, "lesson_id", "id_jrnl", "lesson"),
                subject = subject,
                subjectId = RuobrJson.long(o, "subject_id", "discipline_id6", "discipline_id") ?: 0L,
                description = text,
                date = date,
                dueDate = due,
                isDone = doneKeys.contains(key),
                rawDueDate = due,
                rawTargetDate = date,
                targetDate = date,
                assignedDate = date
            )
        }.distinctBy { it.id }
    }

    fun homeworkKey(date: String, subject: String, lessonNumber: Int): String =
        "$date|${subject.lowercase()}|$lessonNumber"

    /**
     * Период предмета: оценки и средний балл считаются только по датам
     * четверти, а не дублируются из общего списка.
     */
    private fun buildPeriodInfo(
        p: RuobrPeriod,
        marks: List<MarkItem>,
        fallbackAverage: Double
    ): SubjectPeriodInfo {
        val start = p.periodStart.orEmpty()
        val end = p.periodEnd.orEmpty()
        val inPeriod = if (start.isNotBlank() && end.isNotBlank()) {
            marks.filter { m ->
                val d = m.date.substringBefore("T").trim()
                d.isNotBlank() && d in start..end
            }
        } else {
            emptyList()
        }
        val numeric = inPeriod.map { it.value }.filter { it in 2..5 }
        val resultValue = p.periodResult?.toDoubleOrNull()
        val average = when {
            numeric.isNotEmpty() -> numeric.average()
            resultValue != null -> resultValue
            start.isBlank() && end.isBlank() -> fallbackAverage
            else -> 0.0
        }
        return SubjectPeriodInfo(
            title = p.periodName ?: "Период ${p.periodNum ?: ""}".trim(),
            average = average,
            value = p.periodResult.orEmpty(),
            startDate = start,
            endDate = end,
            count = inPeriod.size,
            marks = inPeriod
        )
    }

    // ---------------------------- Вспомогательный разбор JSON ----------------------------

    /** `data`-объект ответа, либо сам корневой объект. */
    private fun dataObject(element: JsonElement?): JsonObject? {
        val root = RuobrJson.obj(element) ?: return null
        val data = root.get("data")
        return if (data != null && data.isJsonObject) data.asJsonObject else root
    }

    private fun objField(o: JsonObject?, key: String): JsonObject? =
        o?.get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun arrayField(o: JsonObject?, vararg keys: String): List<JsonElement> {
        if (o == null) return emptyList()
        for (key in keys) {
            val v = o.get(key) ?: continue
            if (v.isJsonArray) return v.asJsonArray.toList()
            if (v.isJsonObject) return listOf(v)
        }
        return emptyList()
    }

    /** Только массивы: объект-обёртку не превращаем в один элемент. */
    private fun arrayValue(o: JsonObject?, vararg keys: String): List<JsonElement> {
        if (o == null) return emptyList()
        for (key in keys) {
            val v = o.get(key) ?: continue
            if (v.isJsonArray) return v.asJsonArray.toList()
        }
        return emptyList()
    }

    /**
     * Дни меню питания: массив, либо объект с ключами-датами
     * `{"2026-12-04": {"combinat_dishes": [...]}}`.
     */
    private fun calendarDays(calendar: JsonElement?): List<JsonElement> {
        val direct = RuobrJson.array(calendar)
        if (direct.isNotEmpty()) return direct
        val data = dataObject(calendar) ?: return emptyList()
        val nested = arrayField(data, "calendar", "days", "menu", "items", "data")
        if (nested.isNotEmpty()) return nested

        val out = mutableListOf<JsonElement>()
        data.entrySet().forEach { (key, value) ->
            val o = RuobrJson.obj(value) ?: return@forEach
            if (!o.has("date") && key.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) {
                val copy = o.deepCopy()
                copy.addProperty("date", key)
                out += copy
            } else {
                out += o
            }
        }
        return out
    }

    /**
     * `distribution` приходит либо объектом `{distribution:[...]}`,
     * либо массивом чисел, либо массивом `{mark, count}`.
     * Возвращает количества для оценок 2..5 (индекс 0 — двойка).
     */
    private fun parseDistribution(el: JsonElement?): List<Int> {
        if (el == null || el.isJsonNull) return emptyList()
        val raw = when {
            el.isJsonArray -> el.asJsonArray.toList()
            el.isJsonObject -> arrayField(el.asJsonObject, "distribution", "marks", "items", "data")
            else -> emptyList()
        }
        if (raw.isEmpty()) return emptyList()

        val objects = raw.mapNotNull { RuobrJson.obj(it) }
        if (objects.size == raw.size) {
            val byMark = sortedMapOf<Int, Int>()
            objects.forEach { o ->
                val mark = RuobrJson.int(o, "mark", "value", "int_mark", "name")
                // `10_mark` приходит списком самих оценок — считаем вхождения.
                val count = RuobrJson.int(o, "count", "cnt", "total", "amount", "quantity")
                if (mark != null) byMark[mark] = (byMark[mark] ?: 0) + (count ?: 1)
            }
            if (byMark.isNotEmpty()) {
                val max = maxOf(5, byMark.keys.maxOrNull() ?: 5)
                return normalizeDistribution((2..max).map { byMark[it] ?: 0 })
            }
        }
        return normalizeDistribution(
            raw.mapNotNull { e ->
                e.takeIf { it.isJsonPrimitive }?.asString?.trim()?.toIntOrNull()
            }
        )
    }

    /** Приводит распределение к четырём значениям: оценки 2, 3, 4, 5. */
    private fun normalizeDistribution(raw: List<Int>): List<Int> = when {
        raw.isEmpty() -> emptyList()
        raw.size == 4 -> raw
        raw.size >= 5 -> (2..5).map { raw.getOrElse(it - 1) { 0 } }
        else -> raw
    }

    private fun parseSubjectMarks(el: JsonElement?): List<RatingSubjectMark> {
        if (el == null || el.isJsonNull) return emptyList()
        val raw = when {
            el.isJsonArray -> el.asJsonArray.toList()
            el.isJsonObject -> arrayField(el.asJsonObject, "by_subject", "subjects", "items", "data")
            else -> emptyList()
        }
        return raw.mapNotNull { item ->
            val o = RuobrJson.obj(item) ?: return@mapNotNull null
            val name = RuobrJson.str(
                o, "name", "name_subject", "subject_name", "discipline_name", "subject"
            ) ?: return@mapNotNull null
            val distribution = parseDistribution(o.get("distribution"))
            RatingSubjectMark(
                subject = name,
                averageMark = RuobrJson.double(o, "avg", "avg_mark", "my_res", "average")
                    ?: 0.0,
                marksCount = RuobrJson.int(o, "marks_count", "count", "total")
                    ?: distribution.sum(),
                marksDistribution = distribution
            )
        }
    }

    /**
     * Текст ДЗ из поля урока: строка, вложенный объект
     * (`{text|task|description|title}`) или массив строк.
     */
    private fun homeworkText(o: JsonObject): String? {
        for (key in listOf(
            "homework", "homework_text", "homework_task", "task", "dz", "lesson_homework"
        )) {
            val v = o.get(key) ?: continue
            if (v.isJsonNull) continue
            when {
                v.isJsonPrimitive -> {
                    val p = v.asJsonPrimitive
                    if (p.isBoolean && !p.asBoolean) continue
                    meaningfulHomework(p.asString)?.let { return it }
                }
                v.isJsonObject -> {
                    val s = RuobrJson.str(
                        v.asJsonObject,
                        "text", "task", "description", "homework_text", "title", "value", "body"
                    )
                    meaningfulHomework(s)?.let { return it }
                }
                v.isJsonArray -> {
                    val parts = v.asJsonArray.mapNotNull { el ->
                        when {
                            el.isJsonPrimitive -> meaningfulHomework(el.asString)
                            el.isJsonObject -> meaningfulHomework(
                                RuobrJson.str(
                                    el.asJsonObject, "text", "task", "description", "title"
                                )
                            )
                            else -> null
                        }
                    }.filter { it.isNotBlank() }
                    if (parts.isNotEmpty()) return parts.joinToString("\n")
                }
            }
        }
        return null
    }

    /**
     * `<p><br></p>`, `&nbsp;` и пустая HTML-разметка — это не домашнее задание,
     * а поле предмета/разделения (`division_subject_str`, `subject`).
     */
    private fun meaningfulHomework(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return null
        val plain = value
            .replace(Regex("(?i)<br\\s*/?>"), " ")
            .replace(Regex("(?i)</p>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .trim()
        return if (plain.isBlank()) null else value
    }

    // ---------------------------- Питание ----------------------------

    fun toMealsBalance(
        info: JsonElement?,
        history: JsonElement?,
        calendar: JsonElement?,
        fallbackLimit: Double? = null
    ): MealsBalance {
        val o = RuobrJson.unwrap(info, "data", "result", "card")
        val balance = RuobrJson.double(o, "good_balance", "mau_balance", "balance", "amount") ?: 0.0
        val limit = RuobrJson.double(o, "day_limit", "new_day_limit") ?: fallbackLimit
        val transactions = RuobrJson.array(history).mapNotNull { el ->
            val t = RuobrJson.obj(el) ?: return@mapNotNull null
            val sum = RuobrJson.double(t, "sum", "amount", "money") ?: 0.0
            MealTransaction(
                id = RuobrJson.long(t, "id", "id_jrnl")?.toString().orEmpty(),
                title = RuobrJson.str(t, "title", "food_type", "name", "purpose").orEmpty(),
                amountRub = sum,
                timestamp = normalizeDate(RuobrJson.str(t, "date", "date_jrnl")).ifBlank {
                    RuobrJson.str(t, "date", "date_jrnl").orEmpty()
                },
                isDebit = RuobrJson.bool(t, "is_debit") ?: (sum < 0),
                isPreferential = RuobrJson.bool(t, "is_preferential", "privilege") == true
            )
        }
        val menu = calendarDays(calendar).mapNotNull { el ->
            val d = RuobrJson.obj(el) ?: return@mapNotNull null
            val dishes = mutableListOf<String>()
            listOf("combinat_dishes", "kem_dishes").forEach { key ->
                val arr = d.get(key) ?: return@forEach
                if (arr.isJsonArray) {
                    arr.asJsonArray.forEach { dishEl ->
                        val dish = RuobrJson.obj(dishEl)
                        RuobrJson.str(dish, "name", "dish_name", "kem_dishes", "combinat_dishes")
                            ?.takeIf { it.isNotBlank() }
                            ?.let { dishes.add(it) }
                    }
                } else if (arr.isJsonPrimitive) {
                    dishes.add(arr.asString)
                }
            }
            if (dishes.isEmpty() && RuobrJson.str(d, "complex_name") == null) return@mapNotNull null
            MealMenuItem(
                date = normalizeDate(RuobrJson.str(d, "date")),
                category = RuobrJson.str(d, "complex_name", "status_complex").orEmpty(),
                title = RuobrJson.str(d, "complex_name", "status_complex").orEmpty(),
                dishes = dishes,
                priceRub = RuobrJson.double(d, "price")
            )
        }
        return MealsBalance(
            clientBalanceRub = balance,
            dailyLimitRub = limit,
            hotMealSubscribed = RuobrJson.str(o, "status_complex")?.isNotBlank() == true,
            cardId = RuobrJson.str(o, "card_number", "card_id", "id").orEmpty(),
            transactions = transactions,
            menuItems = menu.ifEmpty { null }
        )
    }

    // ---------------------------- Турникеты / посещаемость ----------------------------

    @Suppress("UNUSED_PARAMETER")
    fun toAttendance(journal: JsonElement?, lessons: List<LessonScheduleItem>): AttendanceSummary {
        val entries = attendanceEntries(journal)
        val visits = entries.mapNotNull { el ->
            val o = RuobrJson.obj(el) ?: return@mapNotNull null
            val date = normalizeDate(RuobrJson.str(o, "date_jrnl", "date", "date_vs"))
            if (date.isBlank()) return@mapNotNull null
            val time = normalizeTime(RuobrJson.str(o, "time_jrnl", "time_start_jrnl", "time"))
            val status = RuobrJson.str(o, "status_str_jrnl", "status").orEmpty()
            val isOut = status.contains("выход", ignoreCase = true) ||
                status.contains("ушёл", ignoreCase = true) ||
                status.contains("ушел", ignoreCase = true)
            SchoolVisitRecord(
                date = date,
                timeIn = if (isOut) "" else time,
                timeOut = if (isOut) time else "",
                duration = "",
                isCurrentlyInSchool = false,
                rawDate = date
            )
        }

        // `attendance_journal: 0` и пустой массив — это отсутствие данных,
        // а не «0 пропусков». Статистику по урокам не подменяем.
        if (entries.isEmpty()) {
            return AttendanceSummary(
                totalLessons = 0,
                attendedLessons = 0,
                excusedAbsences = 0,
                unexcusedAbsences = 0,
                percentage = 0.0,
                visits = emptyList(),
                totalAbsenceLessons = 0,
                days = emptyList(),
                hasJournalData = false
            )
        }

        var excused = 0
        var unexcused = 0
        entries.forEach { el ->
            val o = RuobrJson.obj(el) ?: return@forEach
            val status = RuobrJson.str(o, "status_str_jrnl", "status", "attendance_reason")
                .orEmpty()
                .lowercase()
            val isAbsence = status.contains("неяв") ||
                status.contains("пропуск") ||
                status.contains("отсут") ||
                status.contains("болезн") ||
                status == "н" ||
                status.contains("н/")
            if (!isAbsence) return@forEach
            val isExcused = status.contains("уваж") ||
                status.contains("болезн") ||
                status.contains("справк")
            if (isExcused) excused++ else unexcused++
        }
        val absences = excused + unexcused

        return AttendanceSummary(
            totalLessons = entries.size,
            attendedLessons = (entries.size - absences).coerceAtLeast(0),
            excusedAbsences = excused,
            unexcusedAbsences = unexcused,
            percentage = if (entries.isNotEmpty()) {
                (entries.size - absences) * 100.0 / entries.size
            } else 0.0,
            visits = visits,
            totalAbsenceLessons = absences,
            days = emptyList(),
            hasJournalData = true
        )
    }

    /** Записи журнала: массив в корне, в `data` или под `attendance_journal`. */
    private fun attendanceEntries(journal: JsonElement?): List<JsonElement> {
        val direct = RuobrJson.array(journal)
        if (direct.isNotEmpty()) return direct
        val data = dataObject(journal) ?: return emptyList()
        return arrayField(
            data, "attendance_journal", "journal", "records", "items", "visits", "data"
        )
    }

    /**
     * `/ba/odnoklassniki/` → список учеников класса.
     *
     * Ответ бывает массивом в корне и объектом-обёрткой; ФИО приходит либо
     * частями (`last_name`/`first_name`), либо строкой `fio`.
     */
    fun toClassmates(element: JsonElement?): List<ClassmateItem> {
        val root = RuobrJson.obj(element)
        val data = dataObject(element)
        val items = arrayValue(
            root,
            "odnoklassniki", "classmates", "pupils", "students", "children", "data", "items", "list"
        ).ifEmpty {
            arrayValue(
                data,
                "odnoklassniki", "classmates", "pupils", "students", "children", "items", "list"
            )
        }.ifEmpty { RuobrJson.array(element) }

        return items.mapNotNull { RuobrJson.obj(it) }
            .mapIndexedNotNull { index, o ->
                val last = RuobrJson.str(o, "last_name", "surname", "family", "fam")
                val first = RuobrJson.str(o, "first_name", "name", "imya")
                val middle = RuobrJson.str(o, "middle_name", "second_name", "otchestvo")
                val fio = RuobrJson.str(o, "fio", "child_name", "full_name", "name_fio")

                val resolvedLast: String
                val resolvedFirst: String
                if (!last.isNullOrBlank() || !first.isNullOrBlank()) {
                    resolvedLast = last.orEmpty()
                    resolvedFirst = listOfNotNull(first, middle)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                } else if (!fio.isNullOrBlank()) {
                    val parts = fio.trim().split(Regex("\\s+"))
                    resolvedLast = parts.getOrNull(0).orEmpty()
                    resolvedFirst = parts.drop(1).joinToString(" ")
                } else {
                    return@mapIndexedNotNull null
                }
                if (resolvedLast.isBlank() && resolvedFirst.isBlank()) return@mapIndexedNotNull null

                ClassmateItem(
                    profileId = RuobrJson.long(o, "child_id", "student_id", "id", "user_id")
                        ?: index.toLong(),
                    gamificationId = RuobrJson.str(o, "uid", "guid", "contingent_guid").orEmpty(),
                    contingentGuid = RuobrJson.str(o, "contingent_guid", "guid").orEmpty(),
                    firstName = resolvedFirst,
                    lastName = resolvedLast,
                    rank = RuobrJson.int(o, "place_in_class", "rank", "place") ?: 0,
                    averageMark = RuobrJson.double(o, "avg_mark", "average_mark", "gpa") ?: 0.0,
                    isCurrentUser = RuobrJson.bool(o, "is_current", "is_me", "current") == true
                )
            }
    }

    /**
     * Полный список оценок и четвертные/годовые отметки из
     * `new_mark/performance` → `data.now_year[].qs_sub[]`.
     *
     * `qs_sub` (по предмету): `name`, `control_mark` (отметка за период),
     * `avg`, `qs_mark[]` = `{date, mark_id, question__subject, mark}` —
     * это ПОЛНЫЙ список оценок предмета за период, в отличие от `10_mark`
     * (последние 10 строк), из-за которого средний балл расходился с дневником.
     */
    fun toSubjectSummariesFromPeriods(
        element: JsonElement?,
        targetMark: Double
    ): List<SubjectSummary> {
        val data = dataObject(element) ?: return emptyList()
        val periods = data.get("now_year")?.takeIf { it.isJsonArray }?.asJsonArray
            ?: return emptyList()

        class Acc {
            val periods = mutableListOf<SubjectPeriodInfo>()
            val allMarks = mutableListOf<MarkItem>()
            var subjectId: Long = 0L
            var finalMark: String? = null
        }

        val acc = LinkedHashMap<String, Acc>()

        periods.forEachIndexed { index, periodEl ->
            val period = RuobrJson.obj(periodEl) ?: return@forEachIndexed
            val title = RuobrJson.str(period, "period_text") ?: "Период ${index + 1}"
            val start = RuobrJson.str(period, "period_start").orEmpty()
            val end = RuobrJson.str(period, "period_end").orEmpty()
            val subjects = period.get("qs_sub")?.takeIf { it.isJsonArray }?.asJsonArray
                ?: return@forEachIndexed

            subjects.forEach { subEl ->
                val sub = RuobrJson.obj(subEl) ?: return@forEach
                val name = RuobrJson.str(sub, "name")?.trim().orEmpty()
                if (name.isEmpty()) return@forEach

                val marks = (sub.get("qs_mark")?.takeIf { it.isJsonArray }?.asJsonArray ?: com.google.gson.JsonArray())
                    .mapNotNull { el -> RuobrJson.obj(el) }
                    .mapNotNull { m ->
                        val raw = RuobrJson.str(m, "mark")?.trim().orEmpty()
                        val value = raw.toIntOrNull() ?: return@mapNotNull null
                        // Только настоящие оценки 2..5: строки вида «выполнить дз»
                        // и пустые точки в журнал не попадают.
                        if (value !in 2..5) return@mapNotNull null
                        MarkItem(
                            id = RuobrJson.long(m, "mark_id")?.toString()
                                ?: "q_${name.hashCode()}_${RuobrJson.str(m, "date")}_$raw",
                            subject = name,
                            subjectId = RuobrJson.long(sub, "sub_sub_id", "sub_id") ?: 0L,
                            value = value,
                            rawValue = raw,
                            date = normalizeDate(RuobrJson.str(m, "date")),
                            topic = RuobrJson.str(m, "question__subject").orEmpty(),
                            createdAt = RuobrJson.str(m, "date")
                        )
                    }

                val control = RuobrJson.str(sub, "control_mark")?.trim()?.takeUnless { it.isEmpty() || it == "0" }
                val avg = RuobrJson.double(sub, "avg", "avg_mark")?.takeIf { it in 1.0..5.0 }
                    ?: marks.map { it.value }.average().takeIf { it.isFinite() } ?: 0.0
                val a = acc.getOrPut(name) { Acc() }
                if (a.subjectId == 0L) {
                    a.subjectId = RuobrJson.long(sub, "sub_sub_id", "sub_id") ?: 0L
                }
                a.periods += SubjectPeriodInfo(
                    title = title,
                    average = avg,
                    value = control.orEmpty(),
                    fixedValue = control,
                    startDate = normalizeDate(start),
                    endDate = normalizeDate(end),
                    count = marks.size,
                    marks = marks
                )
                a.allMarks += marks
                if (control != null) a.finalMark = control
            }
        }

        return acc.map { (subject, a) ->
            val unique = a.allMarks.distinctBy { it.id }
            SubjectSummary(
                subject = subject,
                subjectId = a.subjectId,
                averageMark = if (unique.isNotEmpty()) unique.map { it.value }.average() else 0.0,
                finalMark = a.finalMark,
                marks = unique.sortedByDescending { it.date },
                periods = a.periods,
                targetMark = targetMark
            )
        }.sortedBy { it.subject.lowercase() }
    }

    // ---------------------------- Достижения, задолженности, почта, активность ----------------------------
    /**
     * `/ba/achievements/`: `data.do_direction[]`, `data.project_list`, `data.gto_id`.
     * Направления без названия отбрасываются: сервер иногда добавляет пустые слоты.
     */
    fun toAchievements(element: JsonElement?): AchievementsInfo {
        val data = dataObject(element) ?: return AchievementsInfo()

        val directions = arrayValue(data, "do_direction", "directions", "direction_list")
            .mapNotNull { RuobrJson.obj(it) }
            .mapNotNull { o ->
                val title = RuobrJson.str(o, "direction_str", "direction", "name", "title")
                    ?: return@mapNotNull null
                AchievementDirection(
                    title = title,
                    percent = (RuobrJson.int(o, "percent", "progress") ?: 0).coerceIn(0, 100),
                    count = RuobrJson.int(o, "cnt", "count", "total") ?: 0
                )
            }

        val projects = arrayValue(data, "project_list", "projects", "project")
            .mapNotNull { RuobrJson.obj(it) }
            .map { o ->
                AchievementProject(
                    title = RuobrJson.str(o, "project_name", "name", "title", "project").orEmpty(),
                    status = RuobrJson.str(o, "status_str", "status", "state"),
                    detail = RuobrJson.str(o, "result", "text", "description")
                )
            }
            .filter { it.title.isNotBlank() || it.status != null }

        val gtoId = RuobrJson.int(data, "gto_id")?.takeIf { it > 0 }
        val gtoLabel = RuobrJson.str(data, "gto_str", "gto_name")
        return AchievementsInfo(
            directions = directions,
            projects = projects,
            gtoId = gtoId,
            gtoLabel = gtoLabel
        )
    }

    /** `/ba/studies/arrears/`: `data[]` либо `data.arrears[]`. */
    fun toArrears(element: JsonElement?): List<ArrearItem> {
        val data = dataObject(element)
        val raw = arrayValue(data, "arrears", "items", "list", "data")
            .ifEmpty { RuobrJson.array(element) }
        return raw.mapNotNull { RuobrJson.obj(it) }
            .mapIndexedNotNull { index, o ->
                val subject = RuobrJson.str(o, "subject", "subject_name", "discipline_name").orEmpty()
                val topic = RuobrJson.str(o, "topic", "theme", "task", "title").orEmpty()
                if (subject.isBlank() && topic.isBlank()) return@mapIndexedNotNull null
                ArrearItem(
                    subject = subject.ifBlank { "Без предмета" },
                    topic = topic,
                    dueDate = RuobrJson.str(o, "due_date", "date_due", "deadline"),
                    date = RuobrJson.str(o, "date", "lesson_date", "date_less"),
                    questionType = RuobrJson.str(
                        o, "question_type", "type_str", "type_name", "type"
                    ),
                    id = RuobrJson.long(o, "id", "arrear_id") ?: index.toLong()
                )
            }
    }

    /** `/ba/mail/`: `messages[]` либо `data[]`. */
    fun toMail(element: JsonElement?): List<MailMessageItem> {
        val root = RuobrJson.obj(element)
        val data = dataObject(element)
        val raw = arrayValue(root, "messages", "mail", "items", "list", "data")
            .ifEmpty { arrayValue(data, "messages", "mail", "items", "list", "data") }
            .ifEmpty { RuobrJson.array(element) }
        return raw.mapNotNull { RuobrJson.obj(it) }
            .mapIndexedNotNull { index, o ->
                val author = RuobrJson.str(o, "author", "sender", "from_user", "fio").orEmpty()
                val subject = RuobrJson.str(o, "subject", "title", "theme").orEmpty()
                val preview = RuobrJson.str(o, "last_msg_text", "text", "message", "body").orEmpty()
                if (author.isBlank() && subject.isBlank() && preview.isBlank()) {
                    return@mapIndexedNotNull null
                }
                MailMessageItem(
                    id = RuobrJson.long(o, "id", "message_id", "msg_id") ?: index.toLong(),
                    author = author.ifBlank { "Система" },
                    subject = subject,
                    preview = preview,
                    postDate = RuobrJson.str(o, "post_date", "date", "created_at", "date_send"),
                    isRead = RuobrJson.bool(o, "read", "is_read") == true,
                    typeId = RuobrJson.int(o, "type_id", "type")
                )
            }
    }

    /** `/ba/activity/`: `events[]` + `has_more`, `page`. */
    fun toActivity(element: JsonElement?): ActivityFeed {
        val root = RuobrJson.obj(element)
        val data = dataObject(element)
        val raw = arrayValue(data, "events", "activity", "items", "list")
            .ifEmpty { arrayValue(root, "events", "activity", "items", "list") }
            .ifEmpty { RuobrJson.array(element) }
        val events = raw.mapNotNull { RuobrJson.obj(it) }
            .mapIndexedNotNull { index, o ->
                val text = RuobrJson.str(o, "text", "message", "title", "description").orEmpty()
                val tag = RuobrJson.str(o, "tag", "type", "action", "event_type").orEmpty()
                if (text.isBlank() && tag.isBlank()) return@mapIndexedNotNull null
                ActivityEventItem(
                    id = RuobrJson.long(o, "id", "event_id") ?: index.toLong(),
                    tag = tag,
                    date = RuobrJson.str(o, "date", "post_date", "created_at", "date_event"),
                    text = text,
                    subject = RuobrJson.str(o, "subject", "subject_name", "discipline_name"),
                    mark = RuobrJson.str(o, "mark", "int_mark", "value")
                )
            }
        val hasMore = RuobrJson.bool(root, "has_more") == true ||
            RuobrJson.bool(data, "has_more") == true
        val page = RuobrJson.int(data, "page") ?: RuobrJson.int(root, "page") ?: 1
        return ActivityFeed(events = events, hasMore = hasMore, page = page)
    }

    /**
     * Расширение `/ba/period_summary/`.
     *
     * Реальные формы (проверено на ответе сервера):
     *  - `data.dynamics.general[]` → `{period_text, avg, period_num, marks_count}`;
     *  - `data.recommendations.items[]` / `strengths.items[]` / `weaknesses.items[]` → `{text, key}`;
     *  - `data.top_subjects.best|worst` → `{name, avg, marks_count, sub_sub_id}`.
     * Возвращает `null`, если ни один блок не разобран.
     */
    fun toPerformanceExtras(element: JsonElement?): PerformanceExtras? {
        val data = dataObject(element) ?: return null
        val overview = objField(data, "overview")

        val dynamics = arrayValue(objField(data, "dynamics"), "general")
            .mapIndexedNotNull { index, el ->
                val o = RuobrJson.obj(el) ?: return@mapIndexedNotNull null
                val value = RuobrJson.double(o, "avg", "value", "mark") ?: return@mapIndexedNotNull null
                val label = RuobrJson.str(o, "period_text", "period_name", "period")
                    ?: "Период ${RuobrJson.int(o, "period_num") ?: (index + 1)}"
                DynamicsPoint(label = label, value = value)
            }

        val recommendations = itemTexts(data, "recommendations")
        val strengths = itemHighlights(data, "strengths")
        val weaknesses = itemHighlights(data, "weaknesses")
        val topSubjects = listOfNotNull(
            topSubject(data, "best"),
            topSubject(data, "worst")
        )

        val extras = PerformanceExtras(
            dynamics = dynamics,
            recommendations = recommendations,
            strengths = strengths,
            weaknesses = weaknesses,
            topSubjects = topSubjects,
            arrearsCount = RuobrJson.int(overview, "arrears_count", "arrears")
        )
        return extras.takeIf { !it.isEmpty }
    }

    /** `data.<key>.items[]` — строки или объекты с `text`. */
    private fun itemTexts(data: JsonObject, key: String): List<String> {
        val block = objField(data, key) ?: return emptyList()
        return arrayValue(block, "items")
            .mapNotNull { el ->
                when {
                    el.isJsonPrimitive -> el.asString
                    el.isJsonObject -> RuobrJson.str(el.asJsonObject, "text", "name", "title")
                    else -> null
                }
            }
            .filter { it.isNotBlank() }
    }

    /** `data.<key>.items[]` → подсветки (текст + служебный `key`). */
    private fun itemHighlights(data: JsonObject, key: String): List<SubjectHighlight> {
        val block = objField(data, key) ?: return emptyList()
        return arrayValue(block, "items").mapNotNull { el ->
            val o = RuobrJson.obj(el) ?: return@mapNotNull null
            val text = RuobrJson.str(o, "text", "name", "title") ?: return@mapNotNull null
            SubjectHighlight(
                subject = text,
                value = RuobrJson.double(o, "avg", "value"),
                note = RuobrJson.str(o, "key")
            )
        }
    }

    /** `data.top_subjects.best|worst` → один предмет со средним баллом. */
    private fun topSubject(data: JsonObject, key: String): SubjectHighlight? {
        val o = objField(objField(data, "top_subjects"), key) ?: return null
        val name = RuobrJson.str(o, "name", "subject", "subject_name") ?: return null
        return SubjectHighlight(subject = name, value = RuobrJson.double(o, "avg", "value"))
    }
}
