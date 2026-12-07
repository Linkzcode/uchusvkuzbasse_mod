package ru.mesh.expressive.data.remote.ruobr

import com.google.gson.annotations.SerializedName

/**
 * DTO сетевого слоя «Учусь в Кузбассе».
 *
 * Имена полей взяты из дампа строк Flutter-клиента (`ruobr_strings.txt`):
 * `accounts`, `uid_account`, `child_id`, `default_child`, `can_switch`,
 * `lesson_id`, `time_start`, `discipline_name`, `mark_id`, `int_mark`,
 * `period_num`, `mau_balance`, `status_str_jrnl` и т. д.
 *
 * Все поля nullable: сервер ruobr в разных школах отдаёт разный набор ключей,
 * а часть ответов приходит массивом либо объектом-обёрткой (см. `RuobrJson`).
 */

// ============================ Авторизация ============================

data class RuobrTokenResponse(
    @SerializedName("access_token") val accessToken: String? = null,
    @SerializedName("refresh_token") val refreshToken: String? = null,
    @SerializedName("token") val token: String? = null,
    @SerializedName("token_type") val tokenType: String? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null
)

data class RuobrAuthStartResponse(
    @SerializedName("auth_url") val authUrl: String? = null,
    @SerializedName("url") val url: String? = null,
    @SerializedName("redirect_url") val redirectUrl: String? = null,
    @SerializedName("uuid_esia") val uuidEsia: String? = null,
    @SerializedName("esia_uuid") val esiaUuid: String? = null,
    @SerializedName("uuid") val uuid: String? = null
)

data class RuobrUserInfo(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("fio") val fio: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    @SerializedName("middle_name") val middleName: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("phone_number") val phone: String? = null,
    @SerializedName("snils_number") val snils: String? = null,
    @SerializedName("user_img") val userImg: String? = null,
    @SerializedName("uuid_esia") val uuidEsia: String? = null,
    @SerializedName("token_user") val tokenUser: String? = null,
    @SerializedName("default_child") val defaultChild: Long? = null,
    @SerializedName("child_id") val childId: Long? = null
)

// ============================ Кабинет / дети ============================

data class RuobrAccount(
    @SerializedName("child_id") val childId: Long? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("uid_account") val accountUid: String? = null,
    @SerializedName("child_name") val childName: String? = null,
    @SerializedName("fio") val fio: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    @SerializedName("middle_name") val middleName: String? = null,
    @SerializedName("default_child") val defaultChild: Boolean? = null,
    @SerializedName("can_switch") val canSwitch: Boolean? = null,
    @SerializedName("is_student") val isStudent: Boolean? = null,
    @SerializedName("edu_org_name") val schoolName: String? = null,
    @SerializedName("edu_name") val eduName: String? = null,
    @SerializedName("class_num") val classNum: String? = null,
    @SerializedName("group_name") val groupName: String? = null,
    @SerializedName("group_id") val groupId: Long? = null,
    @SerializedName("school_id") val schoolId: Long? = null,
    @SerializedName("snils_number") val snils: String? = null,
    @SerializedName("photo") val photo: String? = null,
    @SerializedName("school_is_food") val schoolIsFood: Boolean? = null,
    @SerializedName("school_is_tourniquet") val schoolIsTourniquet: Boolean? = null,
    @SerializedName("edu_year") val eduYear: String? = null,
    @SerializedName("edu_form_str") val eduForm: String? = null
) {
    /** Человекочитаемое имя ребёнка с фолбэком по частям ФИО. */
    val displayName: String
        get() = childName?.takeIf { it.isNotBlank() }
            ?: fio?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(lastName, firstName, middleName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { "Ученик" }

    val displayClass: String
        get() = classNum?.takeIf { it.isNotBlank() }
            ?: groupName?.takeIf { it.isNotBlank() }
            ?: ""

    val displaySchool: String
        get() = schoolName?.takeIf { it.isNotBlank() }
            ?: eduName?.takeIf { it.isNotBlank() }
            ?: ""
}

// ============================ Расписание ============================

data class RuobrLesson(
    @SerializedName("lesson_id") val lessonId: Long? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("lessons_value") val lessonsValue: String? = null,
    @SerializedName("lesson_num") val lessonNum: Int? = null,
    @SerializedName("time_start") val timeStart: String? = null,
    @SerializedName("time_end") val timeEnd: String? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("date_less") val dateLess: String? = null,
    @SerializedName("discipline_id6") val disciplineId: Long? = null,
    @SerializedName("discipline_name") val disciplineName: String? = null,
    @SerializedName("subject_id") val subjectId: Long? = null,
    @SerializedName("subject_name") val subjectName: String? = null,
    @SerializedName("name_subject") val nameSubject: String? = null,
    @SerializedName("room_number") val roomNumber: String? = null,
    @SerializedName("room_name") val roomName: String? = null,
    @SerializedName("teacher_list") val teacherList: List<String>? = null,
    @SerializedName("teacher") val teacher: String? = null,
    @SerializedName("subgroup_str") val subgroup: String? = null,
    @SerializedName("lesson_note") val lessonNote: String? = null,
    @SerializedName("lesson_status_cancel") val lessonCanceled: Boolean? = null,
    @SerializedName("is_cancelled") val isCancelled: Boolean? = null,
    @SerializedName("homework") val homework: String? = null,
    @SerializedName("homework_id") val homeworkId: Long? = null,
    @SerializedName("id_jrnl") val journalId: Long? = null,
    @SerializedName("docs_for_lesson") val docs: List<RuobrLessonDoc>? = null
)

data class RuobrLessonDoc(
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("file_url") val fileUrl: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("type_doc") val typeDoc: String? = null,
    @SerializedName("id") val id: Long? = null
)

data class RuobrTimetableDay(
    @SerializedName("date") val date: String? = null,
    @SerializedName("date_less") val dateLess: String? = null,
    @SerializedName("lessons") val lessons: List<RuobrLesson>? = null,
    @SerializedName("lessons_value") val lessonsValue: String? = null
)

// ============================ Оценки ============================

data class RuobrMark(
    @SerializedName("mark_id") val markId: Long? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("mark_date") val markDate: String? = null,
    @SerializedName("date_given") val dateGiven: String? = null,
    @SerializedName("int_mark") val intMark: Int? = null,
    @SerializedName("mark") val mark: String? = null,
    @SerializedName("mark_kind") val markKind: String? = null,
    @SerializedName("mark_itg") val markItg: Boolean? = null,
    @SerializedName("weight") val weight: Double? = null,
    @SerializedName("old_mark") val oldMark: String? = null,
    @SerializedName("old_mark_period") val oldMarkPeriod: String? = null,
    @SerializedName("subject_id") val subjectId: Long? = null,
    @SerializedName("subject_name") val subjectName: String? = null,
    @SerializedName("discipline_name") val disciplineName: String? = null,
    @SerializedName("period_num") val periodNum: Int? = null,
    @SerializedName("lesson_note") val comment: String? = null,
    @SerializedName("control_mark") val controlMark: String? = null,
    @SerializedName("hasPraisedMark") val hasPraise: Boolean? = null,
    @SerializedName("praise_text") val praiseText: String? = null
)

/** Сводка `/ba/new_mark/performance/`: `data.avg_all_sub`, `data.qs_periods`, `data.10_mark`. */
data class RuobrPerformanceSummary(
    @SerializedName("avg_all_sub") val avgAllSub: Double? = null,
    @SerializedName("qs_periods") val periods: List<RuobrPeriod> = emptyList(),
    @SerializedName("10_mark") val distribution: List<Int> = emptyList(),
    @SerializedName("count_day_to_hd") val countDayToHd: Int? = null,
    @SerializedName("actual_date") val actualDate: String? = null
)

data class RuobrSubjectPerformance(
    @SerializedName("subject_id") val subjectId: Long? = null,
    @SerializedName("subject_name") val subjectName: String? = null,
    @SerializedName("discipline_name") val disciplineName: String? = null,
    @SerializedName("avg_mark") val avgMark: Double? = null,
    @SerializedName("avg_mark_year") val avgMarkYear: Double? = null,
    @SerializedName("marks_count") val marksCount: Int? = null,
    @SerializedName("marks_count_year") val marksCountYear: Int? = null,
    @SerializedName("control_mark") val controlMark: String? = null,
    @SerializedName("marks_distribution") val marksDistribution: Map<String, Int>? = null
)

data class RuobrPlaceInfo(
    @SerializedName("place_in_class") val placeInClass: Int? = null,
    @SerializedName("place_number") val placeNumber: Int? = null,
    @SerializedName("students_count") val studentsCount: Int? = null,
    @SerializedName("place_name") val placeName: String? = null,
    @SerializedName("statistics_place") val statisticsPlace: Int? = null,
    @SerializedName("avg_mark") val avgMark: Double? = null
)

data class RuobrPeriod(
    @SerializedName("period_num") val periodNum: Int? = null,
    @SerializedName("period_name") val periodName: String? = null,
    @SerializedName("period_start") val periodStart: String? = null,
    @SerializedName("period_end") val periodEnd: String? = null,
    @SerializedName("period_result") val periodResult: String? = null,
    @SerializedName("period_text") val periodText: String? = null,
    @SerializedName("year_period") val yearPeriod: String? = null,
    @SerializedName("current_period") val currentPeriod: Int? = null,
    @SerializedName("is_year") val isYear: Boolean? = null,
    @SerializedName("half_year") val halfYear: Int? = null
)

data class RuobrPraiseTemplate(
    @SerializedName("praise_text") val praiseText: String? = null,
    @SerializedName("id") val id: Long? = null,
    @SerializedName("text") val text: String? = null
)

// ============================ Питание и турникеты ============================

data class RuobrFoodCardInfo(
    @SerializedName("mau_balance") val mauBalance: Double? = null,
    @SerializedName("good_balance") val goodBalance: Double? = null,
    @SerializedName("balance") val balance: Double? = null,
    @SerializedName("day_limit") val dayLimit: Double? = null,
    @SerializedName("new_day_limit") val newDayLimit: Double? = null,
    @SerializedName("status_complex") val statusComplex: String? = null,
    @SerializedName("default_complex") val defaultComplex: String? = null,
    @SerializedName("have_balance_for_complex") val haveBalanceForComplex: Boolean? = null,
    @SerializedName("card_number") val cardNumber: String? = null,
    @SerializedName("school_is_food") val schoolIsFood: Boolean? = null
)

data class RuobrFoodTransaction(
    @SerializedName("date") val date: String? = null,
    @SerializedName("sum") val sum: Double? = null,
    @SerializedName("amount") val amount: Double? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("food_type") val foodType: String? = null,
    @SerializedName("is_debit") val isDebit: Boolean? = null
)

data class RuobrFoodDish(
    @SerializedName("name") val name: String? = null,
    @SerializedName("dish_name") val dishName: String? = null,
    @SerializedName("kem_dishes") val kemDish: String? = null,
    @SerializedName("combinat_dishes") val combinatDish: String? = null,
    @SerializedName("price") val price: Double? = null
)

data class RuobrFoodDay(
    @SerializedName("date") val date: String? = null,
    @SerializedName("complex_name") val complexName: String? = null,
    @SerializedName("status_complex") val statusComplex: String? = null,
    @SerializedName("combinat_dishes") val combinatDishes: List<RuobrFoodDish>? = null,
    @SerializedName("kem_dishes") val kemDishes: List<RuobrFoodDish>? = null,
    @SerializedName("price") val price: Double? = null
)

data class RuobrJournalRecord(
    @SerializedName("id_jrnl") val id: Long? = null,
    @SerializedName("date_jrnl") val date: String? = null,
    @SerializedName("time_jrnl") val time: String? = null,
    @SerializedName("time_start_jrnl") val timeStart: String? = null,
    @SerializedName("fio_jrnl") val fio: String? = null,
    @SerializedName("status_str_jrnl") val status: String? = null,
    @SerializedName("org_jrnl") val organization: String? = null,
    @SerializedName("attendance_reason") val reason: String? = null
)

// ============================ Общие конверты ============================

/** Ошибка API: `{"errors": ["текст"]}` либо `{"errors": {"field": ["текст"]}}`. */
data class RuobrErrorResponse(
    @SerializedName("errors") val errors: Any? = null,
    @SerializedName("error") val error: String? = null,
    @SerializedName("detail") val detail: String? = null
)
