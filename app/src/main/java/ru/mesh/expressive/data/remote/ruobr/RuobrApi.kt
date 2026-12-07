package ru.mesh.expressive.data.remote.ruobr

import com.google.gson.JsonElement
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/**
 * Retrofit-интерфейсы «Учусь в Кузбассе» (`https://api3d.ruobr.ru`).
 *
 * Ответы принимаются как [JsonElement]: у ruobr разная вложенность в разных
 * школах, поэтому разбор делает [ru.mesh.expressive.data.repository.ruobr.RuobrMapper],
 * а не строгий Gson-конвертер.
 */

interface RuobrCabinetApi {

    /** Список аккаунтов/детей. `accounts[]` c `uid_account`, `child_id`, `default_child`. */
    @GET(RuobrConfig.ACCOUNTS_PATH)
    suspend fun accounts(): Response<JsonElement>

    /** Переключение активного ребёнка. */
    @POST(RuobrConfig.SWITCH_CHILD_PATH)
    suspend fun switchChild(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<JsonElement>

    /** Текущий пользователь (после cookie-сессии WebView). */
    @GET(RuobrConfig.JWT_USER_PATH)
    suspend fun currentUser(
        @Query("is_student") isStudent: Boolean = true
    ): Response<JsonElement>

    /** Настройки кабинета (в т. ч. флаги питания/турникетов). */
    @GET(RuobrConfig.SETTINGS_PATH)
    suspend fun settings(): Response<JsonElement>
}

interface RuobrTimetableApi {

    /**
     * Расписание: подтверждённый запрос
     * `GET /ba/timetable2/v2/?start=yyyy-MM-dd&end=yyyy-MM-dd&child=<accounts[0].id>`.
     * Ответ: `{"lessons":[...], "success":true, "holidays":[...]}`.
     */
    @GET(RuobrConfig.TIMETABLE_PATH)
    suspend fun timetable(
        @Query("start") startDate: String? = null,
        @Query("end") endDate: String? = null,
        @Query("child") childId: Long? = null
    ): Response<JsonElement>

    /** Расписание v1 из логов оригинала: `?child=...&start=...&end=...`. */
    @GET(RuobrConfig.TIMETABLE_V1_PATH)
    suspend fun timetableV1(
        @Query("child") childId: Long? = null,
        @Query("start") startDate: String? = null,
        @Query("end") endDate: String? = null
    ): Response<JsonElement>

    /** Отметка о выполнении домашнего задания. */
    @POST(RuobrConfig.CHECK_TASK_PATH)
    suspend fun checkAccomplishment(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<JsonElement>

    /** Загрузка файла (фото работы) в S3-хранилище ruobr. */
    @Multipart
    @POST(RuobrConfig.FILE_UPLOAD_PATH)
    suspend fun uploadFile(
        @Part file: MultipartBody.Part,
        @Part("child_id") childId: RequestBody? = null
    ): Response<JsonElement>

    /** Решение задания (текстовый ответ). */
    @POST(RuobrConfig.SOLUTION_TASK_PATH)
    suspend fun solutionTask(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<JsonElement>
}

interface RuobrMarksApi {

    /** История оценок: `mark_id`, `mark_date`, `int_mark`, `weight`, `old_mark`. */
    @GET(RuobrConfig.MARKS_HISTORY_PATH)
    suspend fun markHistory(
        @Query("period") period: Int? = null,
        @Query("year_period") yearPeriod: String? = null,
        @Query("child_id") childId: Long? = null
    ): Response<JsonElement>

    /** Тот же путь, но с параметром `child` — так его зовёт Flutter-клиент. */
    @GET(RuobrConfig.MARKS_HISTORY_PATH)
    suspend fun markHistoryByChild(
        @Query("child") childId: Long? = null,
        @Query("period") period: Int? = null,
        @Query("year_period") yearPeriod: String? = null
    ): Response<JsonElement>

    /** Успеваемость по предметам: `avg_mark`, `marks_distribution`, `control_mark`. */
    @GET(RuobrConfig.MARKS_PERFORMANCE_PATH)
    suspend fun performance(
        @Query("period") period: Int? = null,
        @Query("child_id") childId: Long? = null
    ): Response<JsonElement>

    /** Место в классе: `place_in_class`, `place_number`. */
    @GET(RuobrConfig.MARKS_PLACE_PATH)
    suspend fun place(@Query("child_id") childId: Long? = null): Response<JsonElement>

    /** Итоги периодов: `period_num`, `period_name`, `period_start/end/result`. */
    @GET(RuobrConfig.PERIOD_SUMMARY_PATH)
    suspend fun periodSummary(@Query("child_id") childId: Long? = null): Response<JsonElement>

    /** Похвала по оценке. */
    @GET(RuobrConfig.PRAISE_PATH)
    suspend fun praise(@Query("child") childId: Long? = null): Response<JsonElement>

    @GET(RuobrConfig.PRAISE_TEMPLATES_PATH)
    suspend fun praiseTemplates(): Response<JsonElement>

    @POST(RuobrConfig.PRAISE_PATH)
    suspend fun sendPraise(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<JsonElement>
}

interface RuobrServicesApi {

    /** Баланс карты питания: `mau_balance`, `day_limit`, `status_complex`. */
    @GET(RuobrConfig.FOOD_CARD_INFO_PATH)
    suspend fun foodCardInfo(@Query("child_id") childId: Long? = null): Response<JsonElement>

    /** История операций по карте питания: `start`/`end` в ISO + `child` + обязательный `food_type`. */
    @GET(RuobrConfig.FOOD_CARD_HISTORY_PATH)
    suspend fun foodCardHistory(
        @Query("child") childId: Long? = null,
        @Query("start") startDate: String? = null,
        @Query("end") endDate: String? = null,
        @Query("food_type") foodType: String? = null
    ): Response<JsonElement>

    /** Меню на период: `complex_name`, `combinat_dishes`, `kem_dishes`; обязательный `food_type`. */
    @GET(RuobrConfig.FOOD_CALENDAR_PATH)
    suspend fun foodCalendar(
        @Query("child") childId: Long? = null,
        @Query("start") startDate: String? = null,
        @Query("end") endDate: String? = null,
        @Query("food_type") foodType: String? = null
    ): Response<JsonElement>

    /** Турникеты/посещаемость: `start`/`end` в ISO + `child`. */
    @GET(RuobrConfig.JOURNAL_ATTENDANCE_PATH)
    suspend fun journalAttendance(
        @Query("child") childId: Long? = null,
        @Query("start") startDate: String? = null,
        @Query("end") endDate: String? = null
    ): Response<JsonElement>
}

/**
 * Достижения, задолженности, почта и активность ученика.
 *
 * Все четыре маршрута проверены: без токена отдают
 * `401 {"errors":["Incorrect authentication credentials."]}`, с Bearer и
 * `?child=<accounts[0].id>` возвращают данные.
 */
interface RuobrSchoolApi {

    /** `/ba/achievements/` → `data.do_direction[]`, `data.project_list`, `data.gto_id`. */
    @GET(RuobrConfig.ACHIEVEMENTS_PATH)
    suspend fun achievements(@Query("child") childId: Long? = null): Response<JsonElement>

    /** `/ba/studies/arrears/` → `data[]` с `topic`, `due_date`, `question_type`, `subject`. */
    @GET(RuobrConfig.ARREARS_PATH)
    suspend fun arrears(@Query("child") childId: Long? = null): Response<JsonElement>

    /** `/ba/mail/` → `messages[]` с `author`, `subject`, `last_msg_text`, `post_date`, `read`. */
    @GET(RuobrConfig.MAIL_PATH)
    suspend fun mail(@Query("child") childId: Long? = null): Response<JsonElement>

    /** `/ba/activity/` → `events[]` с `tag`, `date`, `text`, `subject`, `mark`, `has_more`, `page`. */
    @GET(RuobrConfig.ACTIVITY_PATH)
    suspend fun activity(
        @Query("child") childId: Long? = null,
        @Query("page") page: Int? = null
    ): Response<JsonElement>

    /** `/ba/odnoklassniki/` → список учеников класса. */
    @GET(RuobrConfig.CLASSMATES_PATH)
    suspend fun classmates(@Query("child") childId: Long? = null): Response<JsonElement>
}

/** Авторизация — отдельный интерфейс без интерсептора Bearer. */
interface RuobrAuthApi {

    @GET(RuobrConfig.JWT_USER_PATH)
    suspend fun currentUser(
        @Query("is_student") isStudent: Boolean = true
    ): Response<JsonElement>

    @POST(RuobrConfig.TOKEN_REFRESH_PATH)
    suspend fun refreshToken(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<JsonElement>
}
