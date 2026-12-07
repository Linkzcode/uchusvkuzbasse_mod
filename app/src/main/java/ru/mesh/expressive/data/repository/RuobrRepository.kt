package ru.mesh.expressive.data.repository

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.model.AcademicClassRankItem
import ru.mesh.expressive.data.model.AchievementsInfo
import ru.mesh.expressive.data.model.ActivityFeed
import ru.mesh.expressive.data.model.ArrearItem
import ru.mesh.expressive.data.model.MailMessageItem
import ru.mesh.expressive.data.model.PerformanceExtras
import ru.mesh.expressive.data.model.AeGroupItem
import ru.mesh.expressive.data.model.AttendanceSummary
import ru.mesh.expressive.data.model.CircleItem
import ru.mesh.expressive.data.model.ClassmateItem
import ru.mesh.expressive.data.model.CorePeriodItemDTO
import ru.mesh.expressive.data.model.DetailedMarkResponseDTO
import ru.mesh.expressive.data.model.EgeOgeExamDTO
import ru.mesh.expressive.data.model.EgeOgeSubjectDetailDTO
import ru.mesh.expressive.data.model.EgeOgeTaskMaterialsDTO
import ru.mesh.expressive.data.model.FeedEventItem
import ru.mesh.expressive.data.model.GamificationProfile
import ru.mesh.expressive.data.model.GovExamItem
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.LessonMaterialItem
import ru.mesh.expressive.data.model.LessonScheduleItem
import ru.mesh.expressive.data.model.MarkItem
import ru.mesh.expressive.data.model.MealsBalance
import ru.mesh.expressive.data.model.PeriodScheduleItemDTO
import ru.mesh.expressive.data.model.PortfolioAchievementItem
import ru.mesh.expressive.data.model.PortfolioDiagnosticItem
import ru.mesh.expressive.data.model.PortfolioItemDetailDTO
import ru.mesh.expressive.data.model.ProfileRewardItem
import ru.mesh.expressive.data.model.RatingInfo
import ru.mesh.expressive.data.model.RewardItem
import ru.mesh.expressive.data.model.RoundingLimits
import ru.mesh.expressive.data.model.SchoolClassSearchItem
import ru.mesh.expressive.data.model.SoftSkillsUiState
import ru.mesh.expressive.data.model.StarLeaderItem
import ru.mesh.expressive.data.model.StudentProfile
import ru.mesh.expressive.data.model.SubjectSummary
import ru.mesh.expressive.data.model.VacationPeriodInfo
import ru.mesh.expressive.data.model.WorkItem
import ru.mesh.expressive.data.model.WorkbookSubjectWorkItem
import ru.mesh.expressive.data.model.WorkbookUiState
import ru.mesh.expressive.data.model.WorkbookWorkDetail
import ru.mesh.expressive.data.model.WorkbookWorkType
import ru.mesh.expressive.data.remote.AttestationResponseDTO
import ru.mesh.expressive.data.remote.EpguChecklistDto
import ru.mesh.expressive.data.remote.EpguRegionModelDto
import ru.mesh.expressive.data.remote.RegionRegistry
import ru.mesh.expressive.data.remote.StudentCardDTO
import ru.mesh.expressive.data.remote.StudentCardQrDTO
import ru.mesh.expressive.data.remote.ruobr.RuobrAccount
import ru.mesh.expressive.data.remote.ruobr.RuobrAuthManager
import ru.mesh.expressive.data.remote.ruobr.RuobrConfig
import ru.mesh.expressive.data.remote.ruobr.RuobrJson
import ru.mesh.expressive.data.remote.ruobr.RuobrNetwork
import ru.mesh.expressive.data.repository.ruobr.RuobrDemoDataProvider
import ru.mesh.expressive.data.repository.ruobr.RuobrMapper
import ru.mesh.expressive.util.RegionDiagnosticsLog
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Репозиторий «Учусь в Кузбассе».
 *
 * Повторяет публичный контракт МЭШ-репозитория (StateFlow + `fetch*`), поэтому
 * экраны, виджеты и калькулятор среднего балла не меняются. Внутри — только
 * вызовы `api3d.ruobr.ru` и маппинг в прежние доменные модели.
 *
 * Что поддержано по-настоящему: профиль и выбор ребёнка, расписание, домашние
 * задания с отметкой выполнения и загрузкой фото, оценки/периоды/место в классе,
 * питание и турникеты, офлайн-кэш.
 *
 * Чего в ruobr нет (геймификация, Москвёнок, soft skills, рабочие тетради,
 * портфолио, ЕГЭ-ОГЭ, карта колледжа) — возвращаем пустые/нейтральные значения,
 * UI скрывает эти разделы по флагу провайдера.
 */
class RuobrRepository(val sessionManager: SessionManager) {

    private val auth = RuobrAuthManager(sessionManager)

    companion object {
        private const val TAG_DATA = "RUOBR_DATA"
    }

    /** Результат `/ba/new_mark/performance/`: предметы, сводка и текущие оценки `10_mark`. */
    private data class PerformanceResult(
        val subjects: List<ru.mesh.expressive.data.remote.ruobr.RuobrSubjectPerformance> = emptyList(),
        val summary: ru.mesh.expressive.data.remote.ruobr.RuobrPerformanceSummary =
            ru.mesh.expressive.data.remote.ruobr.RuobrPerformanceSummary(),
        val marks: List<MarkItem> = emptyList(),
        val summaries: List<SubjectSummary> = emptyList()
    )

    /** Результат `/ba/period_summary/`: периоды, рейтинг и расширенная успеваемость. */
    private data class PeriodSummaryResult(
        val periods: List<ru.mesh.expressive.data.remote.ruobr.RuobrPeriod> = emptyList(),
        val rating: RatingInfo? = null,
        val extras: PerformanceExtras? = null
    )

    /** Собственный scope для «выстрелил-и-забыл» запросов (отметка ДЗ). */
    private val fireAndForgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Найденное рабочее значение `food_type` (breakfast/lunch/dinner/1/2). */
    private var resolvedFoodType: String? = null

    init {
        RuobrNetwork.tokenProvider = { sessionManager.authToken }
        RuobrNetwork.cookieProvider = { sessionManager.ruobrSessionCookies }
        RuobrNetwork.csrfProvider = { sessionManager.ruobrCsrfToken }
        RuobrNetwork.onUnauthorized = { notifyUnauthorized() }
        // Восстанавливаем хост и готовность сессии после перезапуска приложения.
        sessionManager.ruobrApiBase?.takeIf { it.isNotBlank() }?.let { RuobrNetwork.useBase(it) }
        RuobrNetwork.sessionReady = sessionManager.ruobrSessionReady
    }

    // ======================== Состояния ========================

    private val _studentProfile = MutableStateFlow(StudentProfile())
    val studentProfile: StateFlow<StudentProfile> = _studentProfile.asStateFlow()

    private val _accounts = MutableStateFlow<List<RuobrAccount>>(emptyList())
    val accounts: StateFlow<List<RuobrAccount>> = _accounts.asStateFlow()

    private val _weekSchedule = MutableStateFlow<Map<String, List<LessonScheduleItem>>>(emptyMap())
    val weekSchedule: StateFlow<Map<String, List<LessonScheduleItem>>> = _weekSchedule.asStateFlow()

    private val _scheduleToday = MutableStateFlow<List<LessonScheduleItem>>(emptyList())
    val scheduleToday: StateFlow<List<LessonScheduleItem>> = _scheduleToday.asStateFlow()

    private val _scheduleTomorrow = MutableStateFlow<List<LessonScheduleItem>>(emptyList())
    val scheduleTomorrow: StateFlow<List<LessonScheduleItem>> = _scheduleTomorrow.asStateFlow()

    private val _homeworkList = MutableStateFlow<List<HomeworkItem>>(emptyList())
    val homeworkList: StateFlow<List<HomeworkItem>> = _homeworkList.asStateFlow()

    private val _subjectSummaries = MutableStateFlow<List<SubjectSummary>>(emptyList())
    val subjectSummaries: StateFlow<List<SubjectSummary>> = _subjectSummaries.asStateFlow()

    private val _ratingInfo = MutableStateFlow(RatingInfo())
    val ratingInfo: StateFlow<RatingInfo> = _ratingInfo.asStateFlow()

    private val _mealsBalance = MutableStateFlow(MealsBalance())
    val mealsBalance: StateFlow<MealsBalance> = _mealsBalance.asStateFlow()

    private val _attendance = MutableStateFlow(AttendanceSummary())
    val attendance: StateFlow<AttendanceSummary> = _attendance.asStateFlow()

    // --- Разделы из `/ba/achievements|studies/arrears|mail|activity/` ---

    private val _achievements = MutableStateFlow(AchievementsInfo())
    val achievements: StateFlow<AchievementsInfo> = _achievements.asStateFlow()

    private val _arrears = MutableStateFlow<List<ArrearItem>>(emptyList())
    val arrears: StateFlow<List<ArrearItem>> = _arrears.asStateFlow()

    private val _mailMessages = MutableStateFlow<List<MailMessageItem>>(emptyList())
    val mailMessages: StateFlow<List<MailMessageItem>> = _mailMessages.asStateFlow()

    private val _activityFeed = MutableStateFlow(ActivityFeed())
    val activityFeed: StateFlow<ActivityFeed> = _activityFeed.asStateFlow()

    /** Динамика, рекомендации, сильные/слабые стороны из `/ba/period_summary/`. */
    private val _performanceExtras = MutableStateFlow(PerformanceExtras())
    val performanceExtras: StateFlow<PerformanceExtras> = _performanceExtras.asStateFlow()

    private val _isSchoolExtrasLoading = MutableStateFlow(false)
    val isSchoolExtrasLoading: StateFlow<Boolean> = _isSchoolExtrasLoading.asStateFlow()

    private val _periodsSchedules = MutableStateFlow<List<PeriodScheduleItemDTO>>(emptyList())
    val periodsSchedules: StateFlow<List<PeriodScheduleItemDTO>> = _periodsSchedules.asStateFlow()

    private val _corePeriods = MutableStateFlow<List<CorePeriodItemDTO>>(emptyList())
    val corePeriods: StateFlow<List<CorePeriodItemDTO>> = _corePeriods.asStateFlow()

    private val _vacationPeriods = MutableStateFlow<List<VacationPeriodInfo>>(emptyList())
    val vacationPeriods: StateFlow<List<VacationPeriodInfo>> = _vacationPeriods.asStateFlow()

    private val _upcomingVacation = MutableStateFlow<VacationPeriodInfo?>(null)
    val upcomingVacation: StateFlow<VacationPeriodInfo?> = _upcomingVacation.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    // --- Разделы без аналога в ruobr (UI скрывает их по флагу провайдера) ---

    private val _gamificationProfile = MutableStateFlow(GamificationProfile())
    val gamificationProfile: StateFlow<GamificationProfile> = _gamificationProfile.asStateFlow()

    private val _starLeaders = MutableStateFlow<List<StarLeaderItem>>(emptyList())
    val starLeaders: StateFlow<List<StarLeaderItem>> = _starLeaders.asStateFlow()

    private val _classmates = MutableStateFlow<List<ClassmateItem>>(emptyList())
    val classmates: StateFlow<List<ClassmateItem>> = _classmates.asStateFlow()

    private val _isClassmatesLoading = MutableStateFlow(false)
    val isClassmatesLoading: StateFlow<Boolean> = _isClassmatesLoading.asStateFlow()

    private val _rewards = MutableStateFlow<List<RewardItem>>(emptyList())
    val rewards: StateFlow<List<RewardItem>> = _rewards.asStateFlow()

    private val _profileRewards = MutableStateFlow<List<ProfileRewardItem>>(emptyList())
    val profileRewards: StateFlow<List<ProfileRewardItem>> = _profileRewards.asStateFlow()

    private val _works = MutableStateFlow<List<WorkItem>>(emptyList())
    val works: StateFlow<List<WorkItem>> = _works.asStateFlow()

    private val _academicClassRanks = MutableStateFlow<List<AcademicClassRankItem>>(emptyList())
    val academicClassRanks: StateFlow<List<AcademicClassRankItem>> = _academicClassRanks.asStateFlow()

    private val _collegeStudentCard = MutableStateFlow<StudentCardDTO?>(null)
    val collegeStudentCard: StateFlow<StudentCardDTO?> = _collegeStudentCard.asStateFlow()

    private val _collegeStudentCardQr = MutableStateFlow<StudentCardQrDTO?>(null)
    val collegeStudentCardQr: StateFlow<StudentCardQrDTO?> = _collegeStudentCardQr.asStateFlow()

    private val _isCollegeStudentCardLoading = MutableStateFlow(false)
    val isCollegeStudentCardLoading: StateFlow<Boolean> = _isCollegeStudentCardLoading.asStateFlow()

    private val _collegeStudentCardNotFound = MutableStateFlow(false)
    val collegeStudentCardNotFound: StateFlow<Boolean> = _collegeStudentCardNotFound.asStateFlow()

    private val _collegeStudentCardError = MutableStateFlow<String?>(null)
    val collegeStudentCardError: StateFlow<String?> = _collegeStudentCardError.asStateFlow()

    private val _collegeAttestations = MutableStateFlow<Map<String, AttestationResponseDTO>>(emptyMap())
    val collegeAttestations: StateFlow<Map<String, AttestationResponseDTO>> = _collegeAttestations.asStateFlow()

    private val _isCollegeAttestationLoading = MutableStateFlow(false)
    val isCollegeAttestationLoading: StateFlow<Boolean> = _isCollegeAttestationLoading.asStateFlow()

    private val _collegeAttestationError = MutableStateFlow<String?>(null)
    val collegeAttestationError: StateFlow<String?> = _collegeAttestationError.asStateFlow()

    private val _portfolioAchievements = MutableStateFlow<List<PortfolioAchievementItem>>(emptyList())
    val portfolioAchievements: StateFlow<List<PortfolioAchievementItem>> = _portfolioAchievements.asStateFlow()

    private val _portfolioDiagnostics = MutableStateFlow<List<PortfolioDiagnosticItem>>(emptyList())
    val portfolioDiagnostics: StateFlow<List<PortfolioDiagnosticItem>> = _portfolioDiagnostics.asStateFlow()

    private val _govExams = MutableStateFlow<List<GovExamItem>>(emptyList())
    val govExams: StateFlow<List<GovExamItem>> = _govExams.asStateFlow()

    private val _egeOgeExams = MutableStateFlow<List<EgeOgeExamDTO>>(emptyList())
    val egeOgeExams: StateFlow<List<EgeOgeExamDTO>> = _egeOgeExams.asStateFlow()

    private val _epguSyncError = MutableStateFlow<String?>(null)
    val epguSyncError: StateFlow<String?> = _epguSyncError.asStateFlow()

    private val _epguRegions = MutableStateFlow<List<EpguRegionModelDto>>(emptyList())
    val epguRegions: StateFlow<List<EpguRegionModelDto>> = _epguRegions.asStateFlow()

    private val _softSkillsState = MutableStateFlow(SoftSkillsUiState())
    val softSkillsState: StateFlow<SoftSkillsUiState> = _softSkillsState.asStateFlow()

    private val _workbookState = MutableStateFlow(WorkbookUiState(isUnsupportedRegion = true))
    val workbookState: StateFlow<WorkbookUiState> = _workbookState.asStateFlow()

    private val _eventsFeed = MutableStateFlow<List<FeedEventItem>>(emptyList())
    val eventsFeed: StateFlow<List<FeedEventItem>> = _eventsFeed.asStateFlow()

    private val _isEventsFeedLoading = MutableStateFlow(false)
    val isEventsFeedLoading: StateFlow<Boolean> = _isEventsFeedLoading.asStateFlow()

    private val _aeGroups = MutableStateFlow<List<AeGroupItem>>(emptyList())
    val aeGroups: StateFlow<List<AeGroupItem>> = _aeGroups.asStateFlow()

    private val _circleSearchResults = MutableStateFlow<List<CircleItem>>(emptyList())
    val circleSearchResults: StateFlow<List<CircleItem>> = _circleSearchResults.asStateFlow()

    private val _isCircleSearching = MutableStateFlow(false)
    val isCircleSearching: StateFlow<Boolean> = _isCircleSearching.asStateFlow()

    private val _circleSearchError = MutableStateFlow<String?>(null)
    val circleSearchError: StateFlow<String?> = _circleSearchError.asStateFlow()

    private val _unauthorizedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val unauthorizedEvent: SharedFlow<Unit> = _unauthorizedEvent.asSharedFlow()

    /**
     * Уведомление UI об истёкшей сессии.
     *
     * Пока первичная инициализация не завершена (JWT ещё не получен, идёт обмен
     * cookie → токен), событие **не** отправляется: иначе приложение выкидывало
     * пользователя на экран входа сразу после успешного входа через WebView.
     */
    fun notifyUnauthorized() {
        if (!RuobrNetwork.sessionReady || RuobrNetwork.bootstrapInProgress) {
            RegionDiagnosticsLog.log(
                "RUOBR_AUTH",
                "unauthorized event suppressed (ready=${RuobrNetwork.sessionReady}, " +
                    "bootstrap=${RuobrNetwork.bootstrapInProgress})"
            )
            return
        }
        _unauthorizedEvent.tryEmit(Unit)
    }

    // ======================== Вспомогательное ========================

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private fun isoDate(offsetDays: Long = 0): String =
        LocalDate.now().plusDays(offsetDays).format(isoFormatter)

    /** Приводит дату из UI к ISO `yyyy-MM-dd` — API ждёт именно этот формат. */
    private fun toIsoDate(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return value
        return runCatching { LocalDate.parse(value).format(isoFormatter) }
            .getOrElse {
                runCatching {
                    LocalDate.parse(value, DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                        .format(isoFormatter)
                }.getOrDefault(value)
            }
    }

    private suspend fun <T> call(
        block: suspend () -> retrofit2.Response<T>
    ): retrofit2.Response<T> = RuobrNetwork.withAuthRetry(
        refresh = { auth.refreshTokens().getOrNull() },
        call = block
    )

    private fun childId(): Long? = sessionManager.ruobrChildId.takeIf { it > 0L }

    private fun logFailure(what: String, response: retrofit2.Response<*>) {
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "$what -> HTTP ${response.code()} ${RuobrNetwork.errorMessage(response)}"
        )
    }

    /** Логирует `success`/`error` из тела ответа эндпоинтов `ba/`. */
    private fun logApiResult(what: String, response: retrofit2.Response<*>) {
        if (!response.isSuccessful) {
            logFailure(what, response)
            return
        }
        val obj = RuobrJson.obj(response.body() as? com.google.gson.JsonElement)
        val success = RuobrJson.bool(obj, "success")
        val error = RuobrJson.str(obj, "error", "detail", "message")
            ?: obj?.get("errors")?.toString()?.takeIf { it != "null" && it != "[]" }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "$what -> HTTP ${response.code()}, success=${success ?: "?"}, " +
                "error=${error ?: "-"}"
        )
        logDataShape(what, response)
    }

    /**
     * Ключи верхнего уровня и `data` (и ключи первого элемента массива).
     * Этого достаточно, чтобы по logcat увидеть реальную схему ответа,
     * не печатая персональные данные.
     */
    private fun logDataShape(what: String, response: retrofit2.Response<*>) {
        if (!response.isSuccessful) return
        val root = RuobrJson.obj(response.body() as? com.google.gson.JsonElement) ?: return
        val data = root.get("data")
        val dataDesc = if (data == null || data.isJsonNull) {
            "-"
        } else when {
            data.isJsonArray -> {
                val arr = data.asJsonArray
                "array(${arr.size()})" + firstElementKeys(arr.firstOrNull())
            }
            data.isJsonObject -> "object(${data.asJsonObject.keySet().joinToString(",")})"
            else -> data.toString().take(80)
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "$what keys=[${root.keySet().joinToString(",")}] data=$dataDesc"
        )
    }

    private fun firstElementKeys(el: com.google.gson.JsonElement?): String {
        val o = RuobrJson.obj(el) ?: return ""
        return " [0]=[${o.keySet().joinToString(",")}]"
    }

    /** `success:true` без ошибок; `error:0` и пустой `errors` — тоже успех. */
    private fun isApiSuccess(response: retrofit2.Response<*>): Boolean {
        if (!response.isSuccessful) return false
        val obj = RuobrJson.obj(response.body() as? com.google.gson.JsonElement) ?: return true
        if (RuobrJson.bool(obj, "success") == false) return false
        val err = obj.get("error")
        if (err != null && !err.isJsonNull) {
            if (!err.isJsonPrimitive) return false
            val raw = err.asString.trim()
            if (raw.isNotEmpty() && raw != "0" && !raw.equals("false", ignoreCase = true)) {
                return false
            }
        }
        val errors = obj.get("errors")
        if (errors != null && !errors.isJsonNull) {
            val raw = errors.toString()
            if (raw != "[]" && raw != "{}" && raw != "null") return false
        }
        return true
    }

    // ======================== Основная синхронизация ========================

    private val isFetching = java.util.concurrent.atomic.AtomicBoolean(false)
    private val pendingForceRefresh = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun fetchRemoteData(
        forceRefresh: Boolean = false,
        onCriticalDataReady: (() -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        if (!isFetching.compareAndSet(false, true)) {
            if (forceRefresh) pendingForceRefresh.set(true)
            return@withContext
        }
        try {
            fetchInternal(forceRefresh, onCriticalDataReady)
            while (pendingForceRefresh.getAndSet(false)) {
                fetchInternal(forceRefresh = true)
            }
        } finally {
            isFetching.set(false)
            _isRefreshing.value = false
        }
    }

    private suspend fun fetchInternal(
        forceRefresh: Boolean,
        onCriticalDataReady: (() -> Unit)? = null
    ) {
        if (!sessionManager.isLoggedIn || sessionManager.authToken.isNullOrBlank()) {
            loadCachedData()
            return
        }
        _isRefreshing.value = true
        var anySuccess = false

        // 1. Профиль и дети — критичные данные, без них нет экранов.
        val account = runCatching { loadAccounts() }.getOrNull()
        if (account != null) {
            anySuccess = true
            onCriticalDataReady?.invoke()
        } else {
            // Профиль из кэша, чтобы UI не был пустым.
            sessionManager.cachedProfile?.let { _studentProfile.value = it }
            applyJwtUserProfile()
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "user: ${sessionManager.ruobrUserName ?: "-"}/" +
                "${sessionManager.ruobrUserGroup ?: "-"}, " +
                "userId=${sessionManager.ruobrUserId}, " +
                "childId=${sessionManager.ruobrChildId}"
        )

        // 2. Расписание (текущая неделя ±)
        val lessons = runCatching { loadTimetable(forceRefresh) }.getOrNull()
        if (lessons != null) {
            anySuccess = true
            applySchedule(lessons)
            // 3. Домашние задания строятся из уроков
            applyHomework(lessons)
            _attendance.value = RuobrMapper.toAttendance(
                runCatching { loadJournal() }.getOrNull()?.body(),
                lessons
            )
        }

        // 4. Оценки, периоды, место в классе
        val performance = runCatching { loadPerformance() }
            .getOrDefault(PerformanceResult())
        val historyMarks = runCatching { loadMarks() }.getOrNull()
        // `/ba/new_mark/history/` в этой школе отдаёт только `retro_year`,
        // текущие оценки приходят в `performance.data.10_mark[]`.
        val marks: List<MarkItem> =
            historyMarks?.takeIf { it.isNotEmpty() } ?: performance.marks
        val periodSummary = runCatching { loadPeriodSummary() }
            .getOrDefault(PeriodSummaryResult())

        RegionDiagnosticsLog.log(TAG_DATA, "performance: summaries=${performance.summaries.size}, marks=${performance.marks.size}")
        val hasMarksData = marks.isNotEmpty() ||
            performance.subjects.isNotEmpty() ||
            performance.summary.avgAllSub != null ||
            periodSummary.rating != null
        if (hasMarksData) {
            anySuccess = true
            val periods = mergePeriods(performance.summary.periods, periodSummary.periods)
            _subjectSummaries.value = RuobrMapper.toSubjectSummaries(
                marks = marks,
                performance = performance.subjects,
                periods = periods,
                targetMark = sessionManager.gpaTargetScore.toDouble(),
                ratingSubjects = periodSummary.rating?.subjectMarks.orEmpty()
            )
            // Полные данные из `now_year[].qs_sub[]`: все оценки периода,
            // четвертные (`control_mark`) и средний балл по всему журналу,
            // а не по последним 10 строкам `10_mark`.
            if (performance.summaries.isNotEmpty()) {
                _subjectSummaries.value = performance.summaries
                // Оценки стали известны позже расписания. Берём актуальное
                // расписание из состояния (45 уроков приходят отдельным
                // запросом диапазона, локальная `lessons` может быть пустой)
                // и пересобираем уроки уже с отметками.
                val currentSchedule = _weekSchedule.value.values.flatten()
                    .ifEmpty { lessons.orEmpty() }
                if (currentSchedule.isNotEmpty()) {
                    runCatching { applySchedule(currentSchedule) }
                }
            }
            _corePeriods.value = RuobrMapper.toCorePeriods(periods)
            _periodsSchedules.value = buildPeriodSchedules(periods)
            _vacationPeriods.value = calculateVacationPeriods(_periodsSchedules.value)
            _upcomingVacation.value = _vacationPeriods.value.firstOrNull { it.isUpcoming || it.isCurrent }
            // `avg_all_sub` — официальный средний балл; если он есть, он
            // приоритетнее локального расчёта, но не затирает оценки предметов.
            performance.summary.avgAllSub?.takeIf { it > 0.0 }?.let { avg ->
                _studentProfile.value = _studentProfile.value.copy(gpa = avg)
            } ?: recalculateProfileGpa()
        }

        val place = runCatching { loadPlace() }.getOrNull()
        withPerformanceSummary(
            mergeRatings(periodSummary.rating, place),
            performance.summary
        )?.let { _ratingInfo.value = it }

        // 5. Сервисы: питание и турникеты
        runCatching { loadMeals() }

        // 5a. Одноклассники («Мой класс»)
        _isClassmatesLoading.value = true
        runCatching { loadClassmates() }
            .getOrNull()
            ?.let { list ->
                _classmates.value = list
            }
        _isClassmatesLoading.value = false

        // 6. Достижения, задолженности, почта, активность + расширение успеваемости
        periodSummary.extras?.let { _performanceExtras.value = it }
        runCatching { loadSchoolExtras() }

        _isOffline.value = !anySuccess
        if (anySuccess) saveCache()
    }

    /** Лёгкое обновление только оценок (фоновая синхронизация). */
    suspend fun refreshMarksOnly() = withContext(Dispatchers.IO) {
        if (!sessionManager.isLoggedIn || isFetching.get()) return@withContext
        val historyMarks = runCatching { loadMarks() }.getOrNull()
        val performance = runCatching { loadPerformance() }
            .getOrDefault(PerformanceResult())
        val periodSummary = runCatching { loadPeriodSummary() }
            .getOrDefault(PeriodSummaryResult())
        if (historyMarks == null && performance.marks.isEmpty() && performance.summaries.isEmpty() &&
            performance.subjects.isEmpty() && performance.summary.avgAllSub == null && periodSummary.rating == null) {
            return@withContext
        }
        val periods = mergePeriods(performance.summary.periods, periodSummary.periods)
        val marks = historyMarks?.takeIf { it.isNotEmpty() } ?: performance.marks
        val summaries = performance.summaries.ifEmpty { RuobrMapper.toSubjectSummaries(
            marks = marks,
            performance = performance.subjects,
            periods = periods,
            targetMark = sessionManager.gpaTargetScore.toDouble(),
            ratingSubjects = periodSummary.rating?.subjectMarks.orEmpty()
        ) }
        if (summaries.isNotEmpty()) _subjectSummaries.value = summaries
        _corePeriods.value = RuobrMapper.toCorePeriods(periods)
        _periodsSchedules.value = buildPeriodSchedules(periods)
        performance.summary.avgAllSub?.takeIf { it > 0.0 }?.let { avg ->
            _studentProfile.value = _studentProfile.value.copy(gpa = avg)
        } ?: recalculateProfileGpa()
        val place = runCatching { loadPlace() }.getOrNull()
        withPerformanceSummary(
            mergeRatings(periodSummary.rating, place),
            performance.summary
        )?.let { _ratingInfo.value = it }
        sessionManager.cachedProfile = _studentProfile.value
        sessionManager.cachedSubjectSummaries = _subjectSummaries.value
    }

    // ======================== Аккаунты и выбор ребёнка ========================

    private suspend fun loadAccounts(): RuobrAccount? {
        val response = call { RuobrNetwork.cabinetApi.accounts() }
        if (!response.isSuccessful) {
            logFailure("cabinet/accounts", response)
            return cachedAccount()
        }
        val accounts = RuobrMapper.toAccounts(response.body())
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "cabinet/accounts parsed: ${accounts.size} accounts, " +
                "ids(child)=${accounts.mapNotNull { it.childId }.joinToString(",")}, " +
                "default=${accounts.firstOrNull { it.defaultChild == true }?.childId ?: 0L}"
        )
        if (accounts.isEmpty()) return cachedAccount()
        _accounts.value = accounts

        val stored = sessionManager.ruobrChildId
        val selected = accounts.firstOrNull { it.childId != null && it.childId == stored }
            ?: accounts.firstOrNull { it.defaultChild == true }
            ?: accounts.first()
        applyAccount(selected)
        if (stored == 0L && selected.childId != null) {
            // Первый вход: сервер уже отдал ребёнка по умолчанию, переключаться не нужно,
            // но фиксируем id, чтобы дальше запросы шли с child_id.
            sessionManager.ruobrChildId = selected.childId
        }
        return selected
    }

    private fun cachedAccount(): RuobrAccount? {
        val profile = sessionManager.cachedProfile ?: return null
        return RuobrAccount(
            childId = profile.profileId.takeIf { it > 0L },
            childName = listOf(profile.lastName, profile.firstName, profile.middleName)
                .filter { it.isNotBlank() }.joinToString(" "),
            schoolName = profile.schoolName,
            classNum = profile.className
        )
    }

    private fun applyAccount(account: RuobrAccount) {
        account.childId?.let { sessionManager.ruobrChildId = it }
        account.accountUid?.let { sessionManager.ruobrAccountUid = it }
        // В `/ba/cabinet/accounts/` школа, класс и ФИО могут быть пустыми —
        // тогда оставляем значения из `/jwt/user/`, иначе UI показывал «Ученик».
        val school = account.displaySchool.ifBlank { sessionManager.ruobrSchoolName.orEmpty() }
        val className = account.displayClass.ifBlank { sessionManager.ruobrUserGroup.orEmpty() }
        val fioParts = account.displayName.split(' ').filter { it.isNotBlank() }
        val firstName = account.firstName?.takeIf { it.isNotBlank() }
            ?: sessionManager.ruobrUserFirstName?.takeIf { it.isNotBlank() }
            ?: fioParts.getOrNull(1).orEmpty()
        val lastName = account.lastName?.takeIf { it.isNotBlank() }
            ?: sessionManager.ruobrUserLastName?.takeIf { it.isNotBlank() }
            ?: fioParts.getOrNull(0).orEmpty()
        val middleName = account.middleName?.takeIf { it.isNotBlank() }
            ?: sessionManager.ruobrUserMiddleName?.takeIf { it.isNotBlank() }
            ?: fioParts.getOrNull(2).orEmpty()
        val fio = listOf(lastName, firstName, middleName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (fio.isNotBlank()) sessionManager.ruobrUserName = fio
        sessionManager.ruobrSchoolName = school
        sessionManager.ruobrClassName = className
        account.schoolIsFood?.let { sessionManager.ruobrSchoolIsFood = it }
        account.schoolIsTourniquet?.let { sessionManager.ruobrSchoolIsTourniquet = it }
        val gpa = _studentProfile.value.takeIf { it.profileId == account.childId && it.gpa > 0.0 }
            ?.gpa ?: calculateLiveGpa()
        _studentProfile.value = RuobrMapper.toStudentProfile(account, gpa).copy(
            firstName = firstName,
            lastName = lastName,
            middleName = middleName,
            className = className,
            schoolName = school,
            role = sessionManager.ruobrUserStatus.orEmpty(),
            birthDate = sessionManager.ruobrUserBirthDate.orEmpty()
        )
        sessionManager.cachedProfile = _studentProfile.value
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "account applied: childId=${account.childId ?: 0L}, " +
                "name=${fio.ifBlank { account.displayName }}, class=$className, " +
                "school=$school, role=${sessionManager.ruobrUserStatus ?: "-"}"
        )
    }

    /**
     * Если `/ba/cabinet/accounts/` вернул пустой/неразбираемый список, имя и
     * класс всё равно должны быть на экране — они есть в `/jwt/user/`.
     */
    private fun applyJwtUserProfile() {
        val userId = sessionManager.ruobrUserId
        val name = sessionManager.ruobrUserName?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                sessionManager.ruobrUserLastName,
                sessionManager.ruobrUserFirstName,
                sessionManager.ruobrUserMiddleName
            ).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }
        if (userId <= 0L && name == null) return

        val fioParts = name.orEmpty().split(' ')
        val profile = StudentProfile(
            id = if (userId > 0L) userId.toString() else sessionManager.profileId,
            profileId = sessionManager.ruobrChildId.takeIf { it > 0L } ?: userId,
            personId = userId,
            contingentGuid = sessionManager.ruobrAccountUid.orEmpty(),
            firstName = sessionManager.ruobrUserFirstName ?: fioParts.getOrNull(1).orEmpty(),
            lastName = sessionManager.ruobrUserLastName ?: fioParts.getOrNull(0).orEmpty(),
            middleName = sessionManager.ruobrUserMiddleName ?: fioParts.getOrNull(2).orEmpty(),
            className = sessionManager.ruobrUserGroup ?: sessionManager.ruobrClassName.orEmpty(),
            schoolName = sessionManager.ruobrSchoolName.orEmpty(),
            avatarUrl = sessionManager.ruobrUserAvatar,
            role = sessionManager.ruobrUserStatus.orEmpty(),
            birthDate = sessionManager.ruobrUserBirthDate.orEmpty()
        )
        _studentProfile.value = profile
        sessionManager.cachedProfile = profile
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "profile restored from /jwt/user/: id=${userId}, name=$name, " +
                "childId=${profile.profileId}, class=${profile.className}"
        )
    }

    /** Переключение ребёнка: `POST /ba/cabinet/switch/`. */
    suspend fun selectChild(childId: Long) = withContext(Dispatchers.IO) {
        val account = _accounts.value.firstOrNull { it.childId == childId }
        val response = call {
            RuobrNetwork.cabinetApi.switchChild(
                buildMap<String, Any?> {
                    put("child_id", childId)
                    account?.accountUid?.let { put("uid_account", it) }
                }
            )
        }
        if (!response.isSuccessful) {
            logFailure("cabinet/switch", response)
            return@withContext
        }
        sessionManager.ruobrChildId = childId
        account?.let { applyAccount(it) }
        // Данные другого ребёнка — перезагружаем полностью.
        sessionManager.clearCache()
        clearToEmpty()
        fetchRemoteData(forceRefresh = true)
    }

    // ======================== Расписание ========================

    private var timetableCacheMs: Long = 0L
    private var timetableCacheKey: String = ""
    private var timetableCache: List<LessonScheduleItem> = emptyList()

    /** ДЗ из корневых массивов расписания (`homeworks[]`, `tasks[]`), если сервер их отдаёт. */
    private var timetableHomeworkCache: List<HomeworkItem> = emptyList()

    private suspend fun loadTimetable(forceRefresh: Boolean): List<LessonScheduleItem> {
        val start = isoDate(-7)
        val end = isoDate(21)
        val child = childId()
        val key = "$start|$end|${child ?: 0}"
        val fresh = System.currentTimeMillis() - timetableCacheMs < 5 * 60 * 1000L
        if (!forceRefresh && fresh && key == timetableCacheKey && timetableCache.isNotEmpty()) {
            return timetableCache
        }

        val response = call {
            RuobrNetwork.timetableApi.timetable(
                startDate = start,
                endDate = end,
                childId = child
            )
        }
        logApiResult("timetable2/v2", response)
        if (!response.isSuccessful) return timetableCache

        val body = response.body()
        val lessons = RuobrMapper.toLessons(body)
        val holidays = RuobrMapper.toHolidays(body)
        timetableHomeworkCache = RuobrMapper.toHomeworkExtras(body, doneHomeworkKeys())
        val firstLesson = RuobrJson.array(body).firstOrNull()?.let { RuobrJson.obj(it) }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "timetable: ${lessons.size} lessons, " +
                "dates=${lessons.map { it.date }.distinct().take(8).joinToString(",")}, " +
                "holidays=${holidays.size}, homeworkExtras=${timetableHomeworkCache.size}"
        )
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "timetable lesson[0] keys=[${firstLesson?.keySet()?.joinToString(",") ?: "-"}]"
        )
        val rawLesson = RuobrJson.array(body).mapNotNull { RuobrJson.obj(it) }.firstOrNull()
        run {
            val root = RuobrJson.obj(body)
            RegionDiagnosticsLog.log(
                TAG_DATA,
                "timetable root keys=[${root?.keySet()?.joinToString(",") ?: "-"}]"
            )
            val days = root?.get("days")?.takeIf { it.isJsonArray }?.asJsonArray
            val day0 = days?.firstOrNull()?.let { RuobrJson.obj(it) }
            RegionDiagnosticsLog.log(
                TAG_DATA,
                "timetable days=${days?.size() ?: 0}, day[0] keys=[${day0?.keySet()?.joinToString(",") ?: "-"}]"
            )
            val dl = day0?.get("lessons")?.takeIf { it.isJsonArray }?.asJsonArray
            val l0 = dl?.firstOrNull()?.let { RuobrJson.obj(it) }
            val mNode = l0?.get("marks")
            RegionDiagnosticsLog.log(
                TAG_DATA,
                "day[0].lessons=${dl?.size() ?: 0}, lesson[0] keys=[${l0?.keySet()?.joinToString(",") ?: "-"}], " +
                    "marks=" + when {
                        mNode == null -> "null"
                        mNode.isJsonArray -> "array(${mNode.asJsonArray.size()})" +
                            (mNode.asJsonArray.firstOrNull()?.let { el ->
                                RuobrJson.obj(el)?.keySet()?.joinToString(",", "[", "]")
                            } ?: "")
                        mNode.isJsonObject -> "object(${mNode.asJsonObject.keySet().joinToString(",")})"
                        else -> "primitive"
                    }
            )
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "lesson raw keys=[${rawLesson?.keySet()?.joinToString(",") ?: "-"}]"
        )
        val marksNode = rawLesson?.get("marks")
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "lesson marks node=" + when {
                marksNode == null -> "null"
                marksNode.isJsonArray -> "array(${marksNode.asJsonArray.size()})" +
                    (marksNode.asJsonArray.firstOrNull()?.let { el ->
                        RuobrJson.obj(el)?.keySet()?.joinToString(",", "[", "]")
                    } ?: "")
                marksNode.isJsonObject -> "object(${marksNode.asJsonObject.keySet().joinToString(",")})"
                else -> "primitive"
            }
        )
        timetableCache = lessons
        timetableCacheMs = System.currentTimeMillis()
        timetableCacheKey = key
        return lessons
    }

    suspend fun loadScheduleForDateRange(beginDate: String, endDate: String): Boolean =
        withContext(Dispatchers.IO) {
            val child = childId()
            val response = call {
                RuobrNetwork.timetableApi.timetable(
                    startDate = toIsoDate(beginDate),
                    endDate = toIsoDate(endDate),
                    childId = child
                )
            }
            logApiResult("timetable2/v2(range)", response)
            if (!response.isSuccessful) return@withContext false
            val lessons = RuobrMapper.toLessons(response.body())
            if (lessons.isEmpty()) return@withContext false
            timetableHomeworkCache = (
                timetableHomeworkCache +
                    RuobrMapper.toHomeworkExtras(response.body(), doneHomeworkKeys())
                ).distinctBy { it.id }
            applySchedule(lessons)
            applyHomework(lessons)
            sessionManager.cachedWeekSchedule = _weekSchedule.value
            true
        }

    private fun applySchedule(lessons: List<LessonScheduleItem>) {
        if (lessons.isEmpty() && _weekSchedule.value.isNotEmpty()) {
            RegionDiagnosticsLog.log(TAG_DATA, "schedule: empty response ignored")
            return
        }
        val lessonsWithMarks = attachMarksToLessons(lessons)
        val byDate = lessonsWithMarks
            .filter { it.date.isNotBlank() }
            .groupBy { it.date }
            .mapValues { (_, day) -> day.sortedWith(compareBy({ it.lessonNumber }, { it.startTime })) }
        _weekSchedule.value = byDate
        val today = isoDate()
        val tomorrow = isoDate(1)
        _scheduleToday.value = byDate[today].orEmpty()
        _scheduleTomorrow.value = byDate[tomorrow].orEmpty()
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "schedule applied: ${lessons.size} lessons, " +
                "days=${byDate.size}, today=${_scheduleToday.value.size}, " +
                "tomorrow=${_scheduleTomorrow.value.size}"
        )
    }

    /**
     * Привязка оценок к урокам по паре «дата + предмет».
     * Источник — полный список `qs_mark` из `performance.now_year[].qs_sub[]`.
     */
    private fun attachMarksToLessons(lessons: List<LessonScheduleItem>): List<LessonScheduleItem> {
        val summaries = _subjectSummaries.value
        if (summaries.isEmpty() || lessons.isEmpty()) return lessons
        val byKey = HashMap<String, MutableList<MarkItem>>()
        summaries.forEach { summary ->
            summary.marks.forEach { mark ->
                if (mark.date.isBlank()) return@forEach
                byKey.getOrPut(mark.date + "|" + subjectKey(summary.subject)) { mutableListOf() }
                    .add(mark)
            }
        }
        var attached = 0
        val result = lessons.map { lesson ->
            val found = byKey[lesson.date + "|" + subjectKey(lesson.subject)]
            if (found.isNullOrEmpty()) lesson else {
                attached++
                lesson.copy(
                    mark = found.firstOrNull()?.value,
                    rawMark = found.firstOrNull()?.rawValue,
                    marks = found
                )
            }
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "lesson marks attached: $attached of ${lessons.size}"
        )
        return result
    }

    private fun subjectKey(raw: String): String =
        raw.lowercase().replace("ё", "е").replace(" ", "").trim()

    // ======================== Домашние задания ========================
    private fun doneHomeworkKeys(): Set<String> =
        (_homeworkList.value.filter { it.isDone }.map { it.id } +
            sessionManager.cachedHomeworkList.orEmpty().filter { it.isDone }.map { it.id }).toSet()

    private fun applyHomework(lessons: List<LessonScheduleItem>) {
        // Пустой ответ расписания (неудачный первый запрос, смена дня) не должен
        // затирать уже загруженные задания — иначе список «пропадает» и
        // отметки о выполнении выглядят снятыми.
        if (lessons.isEmpty() && _homeworkList.value.isNotEmpty()) {
            RegionDiagnosticsLog.log(
                TAG_DATA,
                "homework: empty timetable ignored, kept ${_homeworkList.value.size} items"
            )
            return
        }
        val done = doneHomeworkKeys()
        val fromLessons = RuobrMapper.toHomework(lessons, done)
        val lessonKeys = fromLessons.map { it.id }.toHashSet()
        val extras = timetableHomeworkCache.filter { it.id !in lessonKeys }
        _homeworkList.value = fromLessons + extras
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "homework: ${lessons.count { !it.homework.isNullOrBlank() }} withTask, " +
                "fromLessons=${fromLessons.size}, extras=${extras.size}, " +
                "items=${_homeworkList.value.size}, lessons=${lessons.size}"
        )
    }

    /**
     * Отметка о выполнении: оптимистично меняем UI и отправляем
     * `POST /ba/check_accomplishment_task/`.
     */
    fun toggleHomework(id: String) {
        val current = _homeworkList.value
        val target = current.firstOrNull { it.id == id } ?: return
        val newState = !target.isDone
        _homeworkList.value = current.map { if (it.id == id) it.copy(isDone = newState) else it }
        sessionManager.cachedHomeworkList = _homeworkList.value
        fireAndForgetScope.launch {
            val response = runCatching {
                call {
                    RuobrNetwork.timetableApi.checkAccomplishment(
                        buildMap<String, Any?> {
                            put("task_id", target.homeworkEntryStudentId ?: target.lessonId ?: 0L)
                            put("lesson_id", target.lessonId ?: 0L)
                            put("id_jrnl", target.homeworkEntryStudentId ?: 0L)
                            put("date", target.date)
                            put("status", if (newState) 1 else 0)
                            put("accomplished", newState)
                            childId()?.let { put("child_id", it) }
                        }
                    )
                }
            }.getOrNull()
            // Локальный статус — источник истины: сервер может не принять
            // тело запроса, но галочка не должна «отскакивать» назад.
            if (response == null) {
                RegionDiagnosticsLog.log(
                    TAG_DATA,
                    "check_accomplishment_task: network error, local state kept"
                )
            } else {
                logApiResult("check_accomplishment_task", response)
                if (!response.isSuccessful) {
                    RegionDiagnosticsLog.log(
                        TAG_DATA,
                        "check_accomplishment_task rejected, local state kept"
                    )
                }
            }
        }
    }

    suspend fun fetchHomeworkMaterials(
        homework: HomeworkItem
    ): Pair<List<LessonMaterialItem>, List<LessonMaterialItem>> = withContext(Dispatchers.IO) {
        homework.teacherFiles to homework.testMaterials
    }

    fun updateHomeworkWithMaterials(
        homeworkId: String,
        lessonId: Long?,
        fileMaterials: List<LessonMaterialItem>,
        testMaterials: List<LessonMaterialItem>,
        digitalTestUrl: String?,
        replaceFiles: Boolean = false
    ) {
        _homeworkList.value = _homeworkList.value.map { item ->
            if (item.id != homeworkId) item
            else item.copy(
                teacherFiles = if (replaceFiles) fileMaterials else (item.teacherFiles + fileMaterials).distinctBy { it.title },
                testMaterials = (item.testMaterials + testMaterials).distinctBy { it.title },
                digitalTestUrl = digitalTestUrl ?: item.digitalTestUrl,
                hasDigitalTest = digitalTestUrl != null || item.hasDigitalTest,
                materialsCount = fileMaterials.size + testMaterials.size
            )
        }
        sessionManager.cachedHomeworkList = _homeworkList.value
    }

    suspend fun resolveTestLaunchUrl(
        rawUrl: String,
        homeworkEntryId: Long? = null,
        materialUuid: String? = null
    ): String = withContext(Dispatchers.IO) { rawUrl }

    /**
     * Загрузка фото работы: `POST /ba/s3/fileuploader/` (multipart).
     * Возвращает `file_url`, который можно приложить к уроку.
     */
    suspend fun uploadHomeworkAttachment(
        homeworkEntryStudentId: Long,
        fileUri: Uri,
        context: Context
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bytes = resolver.openInputStream(fileUri)?.use { it.readBytes() } ?: return@runCatching false
            val mime = resolver.getType(fileUri) ?: "image/jpeg"
            val fileName = "work_${System.currentTimeMillis()}.jpg"
            val part = MultipartBody.Part.createFormData(
                "file",
                fileName,
                bytes.toRequestBody(mime.toMediaTypeOrNull())
            )
            val response = call {
                RuobrNetwork.timetableApi.uploadFile(
                    file = part,
                    childId = childId()?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
                )
            }
            if (!response.isSuccessful) {
                logFailure("s3/fileuploader", response)
                return@runCatching false
            }
            val root = RuobrJson.unwrap(response.body(), "data", "result", "file")
            val url = RuobrJson.str(root, "file_url", "url", "link")
            if (!url.isNullOrBlank()) {
                val attachment = LessonMaterialItem(
                    title = RuobrJson.str(root, "file_name", "name") ?: fileName,
                    typeName = "Файл",
                    url = url,
                    isFile = true
                )
                _homeworkList.value = _homeworkList.value.map { hw ->
                    if (hw.homeworkEntryStudentId == homeworkEntryStudentId || hw.lessonId == homeworkEntryStudentId) {
                        hw.copy(teacherFiles = hw.teacherFiles + attachment)
                    } else hw
                }
            }
            true
        }.getOrDefault(false)
    }

    suspend fun deleteHomeworkAttachment(
        homeworkEntryStudentId: Long,
        fileId: Long
    ): Boolean = withContext(Dispatchers.IO) { false }

    suspend fun uploadStudentWorkPhoto(
        lessonScheduleItemId: Long,
        fileName: String,
        bytes: ByteArray,
        mimeType: String = "image/jpeg",
        variant: Int? = 1,
        orderNumber: Int = 1
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val part = MultipartBody.Part.createFormData(
                "file",
                fileName,
                bytes.toRequestBody(mimeType.toMediaTypeOrNull())
            )
            val response = call {
                RuobrNetwork.timetableApi.uploadFile(
                    file = part,
                    childId = childId()?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
                )
            }
            if (!response.isSuccessful) {
                logFailure("s3/fileuploader(work)", response)
                error(RuobrNetwork.errorMessage(response))
            }
            val root = RuobrJson.unwrap(response.body(), "data", "result", "file")
            RuobrJson.str(root, "file_url", "url", "link").orEmpty()
        }
    }

    // ======================== Оценки и периоды ========================

    private suspend fun loadMarks(): List<MarkItem>? {
        val response = call { RuobrNetwork.marksApi.markHistory(childId = childId()) }
        logApiResult("new_mark/history", response)
        if (!response.isSuccessful) return null
        logResponseShape("new_mark/history", response.body())
        return RuobrMapper.toMarks(response.body())
    }

    private suspend fun loadPerformance(): PerformanceResult {
        val response = call { RuobrNetwork.marksApi.performance(childId = childId()) }
        logApiResult("new_mark/performance", response)
        if (!response.isSuccessful) return PerformanceResult()
        logResponseShape("new_mark/performance", response.body())
        run {
            val data = RuobrJson.obj(response.body()?.takeIf { it.isJsonObject }?.asJsonObject?.get("data"))
            val nowYear = data?.get("now_year")?.takeIf { it.isJsonArray }?.asJsonArray
            val firstPeriod = nowYear?.firstOrNull()?.let { RuobrJson.obj(it) }
            val qsSub = firstPeriod?.get("qs_sub")
            val qsDesc = when {
                qsSub == null -> "null"
                qsSub.isJsonArray -> "array(${qsSub.asJsonArray.size()})" +
                    (qsSub.asJsonArray.firstOrNull()?.let { el ->
                        RuobrJson.obj(el)?.keySet()?.joinToString(",", "[", "]") ?: "<primitive>"
                    } ?: "")
                qsSub.isJsonObject -> "object(${qsSub.asJsonObject.keySet().joinToString(",")})"
                else -> "primitive"
            }
            RegionDiagnosticsLog.log(
                TAG_DATA,
                "now_year periods=${nowYear?.size() ?: 0}, first keys=[${firstPeriod?.keySet()?.joinToString(",") ?: "-"}], qs_sub=$qsDesc"
            )
            val sub0 = qsSub?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()
                ?.let { RuobrJson.obj(it) }
            val qsMark = sub0?.get("qs_mark")
            RegionDiagnosticsLog.log(
                TAG_DATA,
                "qs_sub[0] name=${RuobrJson.str(sub0, "name")}, control_mark=${RuobrJson.str(sub0, "control_mark")}, " +
                    "avg=${RuobrJson.str(sub0, "avg")}, qs_mark=" + when {
                        qsMark == null -> "null"
                        qsMark.isJsonArray -> "array(${qsMark.asJsonArray.size()})" +
                            (qsMark.asJsonArray.firstOrNull()?.let { el ->
                                RuobrJson.obj(el)?.keySet()?.joinToString(",", "[", "]") ?: "<primitive>"
                            } ?: "")
                        qsMark.isJsonObject -> "object(${qsMark.asJsonObject.keySet().joinToString(",")})"
                        else -> "primitive"
                    }
            )
        }
        return PerformanceResult(
            subjects = RuobrMapper.toPerformance(response.body()),
            summary = RuobrMapper.toPerformanceSummary(response.body()),
            marks = RuobrMapper.toPerformanceMarks(response.body()),
            summaries = RuobrMapper.toSubjectSummariesFromPeriods(
                response.body(),
                sessionManager.gpaTargetScore.toDouble()
            )
        )
    }

    private suspend fun loadPeriodSummary(): PeriodSummaryResult {
        val response = call { RuobrNetwork.marksApi.periodSummary(childId = childId()) }
        logApiResult("period_summary", response)
        if (!response.isSuccessful) return PeriodSummaryResult()
        val extras = RuobrMapper.toPerformanceExtras(response.body())
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "period_summary extras: dynamics=${extras?.dynamics?.size ?: 0}, " +
                "recommendations=${extras?.recommendations?.size ?: 0}, " +
                "strengths=${extras?.strengths?.size ?: 0}, " +
                "weaknesses=${extras?.weaknesses?.size ?: 0}, " +
                "top_subjects=${extras?.topSubjects?.size ?: 0}, " +
                "arrears=${extras?.arrearsCount ?: "-"}"
        )
        return PeriodSummaryResult(
            periods = RuobrMapper.toPeriods(response.body()),
            rating = RuobrMapper.toRating(response.body()),
            extras = extras
        )
    }

    /** Периоды из двух ответов: `qs_periods` и `period_summary.data.periods`. */
    private fun mergePeriods(
        vararg lists: List<ru.mesh.expressive.data.remote.ruobr.RuobrPeriod>
    ): List<ru.mesh.expressive.data.remote.ruobr.RuobrPeriod> =
        lists.flatMap { it }
            .filter {
                it.periodNum != null ||
                    !it.periodName.isNullOrBlank() ||
                    !it.periodStart.isNullOrBlank()
            }
            .distinctBy { "${it.periodNum}|${it.periodName}|${it.periodStart}" }
            .sortedBy { it.periodNum ?: Int.MAX_VALUE }

    /** Рейтинг из `period_summary` + место в классе из `new_mark/place`. */
    private fun mergeRatings(summary: RatingInfo?, place: RatingInfo?): RatingInfo? {
        if (summary == null && place == null) return null
        val base = summary ?: RatingInfo()
        if (place == null) return base
        return base.copy(
            classRank = place.classRank.takeIf { it > 0 } ?: base.classRank,
            totalInClass = place.totalInClass.takeIf { it > 0 } ?: base.totalInClass,
            parallelRank = place.parallelRank.takeIf { it > 0 } ?: base.parallelRank,
            totalInParallel = place.totalInParallel.takeIf { it > 0 } ?: base.totalInParallel,
            subjectPlaces = place.subjectPlaces.ifEmpty { base.subjectPlaces },
            averageMark = if (base.averageMark > 0.0) base.averageMark else place.averageMark,
            score = if (base.score > 0) base.score else place.score
        )
    }

    /**
     * Дополняет рейтинг сводкой `/ba/new_mark/performance/`:
     * `avg_all_sub` и общее распределение `10_mark` (если period_summary их не дал).
     */
    private fun withPerformanceSummary(
        base: RatingInfo?,
        performance: ru.mesh.expressive.data.remote.ruobr.RuobrPerformanceSummary
    ): RatingInfo? {
        if (base == null && performance.avgAllSub == null && performance.distribution.isEmpty()) {
            return null
        }
        val rating = base ?: RatingInfo()
        val avg = rating.averageMark.takeIf { it > 0.0 }
            ?: performance.avgAllSub
            ?: 0.0
        return rating.copy(
            averageMark = avg,
            score = if (rating.score > 0) rating.score else (avg * 20).toInt(),
            marksDistribution = rating.marksDistribution.ifEmpty { performance.distribution }
        )
    }

    private suspend fun loadPlace(): RatingInfo? {
        val response = call { RuobrNetwork.marksApi.place(childId = childId()) }
        logApiResult("new_mark/place", response)
        if (!response.isSuccessful) return null
        return RuobrMapper.toPlace(response.body())
    }

    /** Список одноклассников: `/ba/odnoklassniki/?child=`. */
    private suspend fun loadClassmates(): List<ClassmateItem>? {
        val response = call { RuobrNetwork.schoolApi.classmates(childId = childId()) }
        logApiResult("odnoklassniki", response)
        if (!response.isSuccessful) return null
        logResponseShape("odnoklassniki", response.body())
        return RuobrMapper.toClassmates(response.body())
    }

    /** Диагностика формы ответа: типы и ключи без значений. */    private fun logResponseShape(label: String, body: com.google.gson.JsonElement?) {
        val root = RuobrJson.obj(body) ?: return

        fun describe(el: com.google.gson.JsonElement?, depth: Int): String {
            if (el == null || el.isJsonNull) return "null"
            if (el.isJsonArray) {
                val arr = el.asJsonArray
                return "array(${arr.size()})<" + describe(arr.firstOrNull(), depth - 1) + ">"
            }
            if (el.isJsonObject) {
                val o = el.asJsonObject
                if (depth <= 0) return "object(" + o.keySet().joinToString(",") + ")"
                return "object{" + o.entrySet().joinToString("; ") { (k, v) ->
                    "$k=" + describe(v, depth - 1)
                } + "}"
            }
            return "primitive"
        }

        RegionDiagnosticsLog.log(TAG_DATA, "$label shape: " + describe(root, 3).take(1500))
    }

    // ======================== Достижения, задолженности, почта, активность ========================

    private suspend fun loadAchievements(): AchievementsInfo? {
        val response = call { RuobrNetwork.schoolApi.achievements(childId = childId()) }
        logApiResult("achievements", response)
        if (!response.isSuccessful) return null
        return RuobrMapper.toAchievements(response.body())
    }

    private suspend fun loadArrears(): List<ArrearItem>? {
        val response = call { RuobrNetwork.schoolApi.arrears(childId = childId()) }
        logApiResult("studies/arrears", response)
        if (!response.isSuccessful) return null
        return RuobrMapper.toArrears(response.body())
    }

    private suspend fun loadMail(): List<MailMessageItem>? {
        val response = call { RuobrNetwork.schoolApi.mail(childId = childId()) }
        logApiResult("mail", response)
        if (!response.isSuccessful) return null
        return RuobrMapper.toMail(response.body())
    }

    private suspend fun loadActivity(page: Int? = null): ActivityFeed? {
        val response = call { RuobrNetwork.schoolApi.activity(childId = childId(), page = page) }
        logApiResult("activity", response)
        if (!response.isSuccessful) return null
        return RuobrMapper.toActivity(response.body())
    }

    /**
     * Все четыре «школьных» раздела одним проходом.
     * Каждый запрос независим: падение одного не мешает остальным.
     */
    private suspend fun loadSchoolExtras() {
        _isSchoolExtrasLoading.value = true
        try {
            loadAchievements()?.let { _achievements.value = it }
            loadArrears()?.let { _arrears.value = it }
            loadMail()?.let { _mailMessages.value = it }
            loadActivity()?.let { _activityFeed.value = it }
        } finally {
            _isSchoolExtrasLoading.value = false
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "school extras: achievements=${_achievements.value.directions.size}/" +
                "${_achievements.value.projects.size}, arrears=${_arrears.value.size}, " +
                "mail=${_mailMessages.value.size}, activity=${_activityFeed.value.events.size}"
        )
    }

    /** Ручное обновление раздела «Достижения». */
    suspend fun refreshAchievements() = withContext(Dispatchers.IO) {
        loadAchievements()?.let { _achievements.value = it }
    }

    /** Ручное обновление раздела «Задолженности». */
    suspend fun refreshArrears() = withContext(Dispatchers.IO) {
        loadArrears()?.let { _arrears.value = it }
    }

    /** Ручное обновление раздела «Почта». */
    suspend fun refreshMail() = withContext(Dispatchers.IO) {
        loadMail()?.let { _mailMessages.value = it }
    }

    /** Ручное обновление раздела «Активность» (следующая страница — `page`). */
    suspend fun refreshActivity(page: Int? = null) = withContext(Dispatchers.IO) {
        val feed = loadActivity(page) ?: return@withContext
        _activityFeed.value = if (page != null && page > 1) {
            feed.copy(events = _activityFeed.value.events + feed.events)
        } else {
            feed
        }
    }

    private fun buildPeriodSchedules(
        periods: List<ru.mesh.expressive.data.remote.ruobr.RuobrPeriod>
    ): List<PeriodScheduleItemDTO> = periods
        .filter { it.periodStart?.isNotBlank() == true && it.periodEnd?.isNotBlank() == true }
        .mapNotNull { p ->
            val start = p.periodStart?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val end = p.periodEnd?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PeriodScheduleItemDTO(
                date = "$start|$end",
                type = if (p.isYear == true) "year" else "period",
                title = p.periodName ?: "Период ${p.periodNum ?: ""}".trim()
            )
        }

    fun calculateVacationPeriods(items: List<PeriodScheduleItemDTO>): List<VacationPeriodInfo> {
        // В ruobr каникул как отдельной сущности нет: между периодами показываем
        // «перерыв», чтобы блок каникул на дашборде оставался осмысленным.
        val ranges = items.mapNotNull { item ->
            val parts = item.date.split('|')
            if (parts.size != 2) return@mapNotNull null
            val start = runCatching { LocalDate.parse(parts[0]) }.getOrNull() ?: return@mapNotNull null
            val end = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: return@mapNotNull null
            Triple(item.title, start, end)
        }.sortedBy { it.second }
        if (ranges.size < 2) return emptyList()

        val today = LocalDate.now()
        val out = mutableListOf<VacationPeriodInfo>()
        for (i in 0 until ranges.size - 1) {
            val gapStart = ranges[i].third.plusDays(1)
            val gapEnd = ranges[i + 1].second.minusDays(1)
            if (gapEnd.isBefore(gapStart)) continue
            val days = java.time.temporal.ChronoUnit.DAYS.between(gapStart, gapEnd).toInt() + 1
            if (days < 2) continue
            val isCurrent = !today.isBefore(gapStart) && !today.isAfter(gapEnd)
            val isUpcoming = today.isBefore(gapStart)
            out.add(
                VacationPeriodInfo(
                    title = "Каникулы",
                    startDate = gapStart.toString(),
                    endDate = gapEnd.toString(),
                    daysTotal = days,
                    isCurrent = isCurrent,
                    isUpcoming = isUpcoming,
                    daysUntilStart = if (isUpcoming) {
                        java.time.temporal.ChronoUnit.DAYS.between(today, gapStart).toInt()
                    } else null
                )
            )
        }
        return out
    }

    fun calculateLiveGpa(showWeighted: Boolean = sessionManager.showWeightedGpa): Double {
        val weighted = if (showWeighted) {
            calculateWeightedGpa(_subjectSummaries.value)
        } else {
            0.0
        }
        if (weighted > 0.0) return weighted
        val validAvgs = _subjectSummaries.value.map { it.averageMark }.filter { it > 0.0 }
        if (validAvgs.isNotEmpty()) return validAvgs.average()
        val profileGpa = _studentProfile.value.gpa
        return if (profileGpa > 0.0) profileGpa else 0.0
    }

    /** Средневзвешенный балл по весам ruobr (`weight`). */
    private fun calculateWeightedGpa(summaries: List<SubjectSummary>): Double {
        val allMarks = summaries.flatMap { it.marks }.filter { it.value in 2..5 }
        if (allMarks.isEmpty()) return 0.0
        val weightSum = allMarks.sumOf { it.weight.coerceAtLeast(0.1) }
        if (weightSum <= 0.0) return 0.0
        return allMarks.sumOf { it.value * it.weight.coerceAtLeast(0.1) } / weightSum
    }

    private fun recalculateProfileGpa() {
        val gpa = calculateLiveGpa()
        if (gpa <= 0.0) return
        _studentProfile.value = _studentProfile.value.copy(gpa = gpa)
        sessionManager.cachedProfile = _studentProfile.value
    }

    fun refreshLiveGpaAndRating() {
        sessionManager.cachedRatingInfo?.let { _ratingInfo.value = it }
        sessionManager.cachedProfile?.let { _studentProfile.value = it }
    }

    fun getCachedRoundingLimits(): RoundingLimits {
        val manual = sessionManager.isManualRoundingOverride
        val three = if (manual) sessionManager.manualRoundingLimit3 else sessionManager.serverRoundingLimit3
        val four = if (manual) sessionManager.manualRoundingLimit4 else sessionManager.serverRoundingLimit4
        val five = if (manual) sessionManager.manualRoundingLimit5 else sessionManager.serverRoundingLimit5
        return RoundingLimits(
            two = 2.0,
            three = three.toDouble(),
            four = four.toDouble(),
            five = five.toDouble(),
            isFromServer = sessionManager.hasServerRoundingLimits,
            isManualOverride = manual
        )
    }

    /**
     * В ruobr порогов округления нет — используем значения из настроек
     * пользователя (калькулятор среднего балла продолжает работать).
     */
    suspend fun fetchRoundingLimits(): RoundingLimits = withContext(Dispatchers.IO) {
        getCachedRoundingLimits()
    }

    suspend fun fetchMarkDetails(markId: Long): DetailedMarkResponseDTO? = withContext(Dispatchers.IO) {
        null
    }

    // ======================== Питание и турникеты ========================

    private suspend fun loadMeals() {
        if (!sessionManager.ruobrSchoolIsFood) {
            _mealsBalance.value = MealsBalance()
            return
        }
        val info = call { RuobrNetwork.servicesApi.foodCardInfo(childId = childId()) }
        logApiResult("food/card/info", info)

        // `food_type` обязателен и в меню, и в истории. Значение не описано
        // в клиенте, поэтому перебираем известные варианты до `success:true`.
        val calendar = loadFoodWithFallback("food/v2/calendary") { type ->
            RuobrNetwork.servicesApi.foodCalendar(
                childId = childId(),
                startDate = isoDate(),
                endDate = isoDate(7),
                foodType = type
            )
        }
        val history = loadFoodWithFallback("food/card/history") { type ->
            RuobrNetwork.servicesApi.foodCardHistory(
                childId = childId(),
                startDate = isoDate(-30),
                endDate = isoDate(),
                foodType = type
            )
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "food_type resolved=${resolvedFoodType ?: "none"}"
        )
        if (!info.isSuccessful && !history.isSuccessful && !calendar.isSuccessful) {
            return
        }
        _mealsBalance.value = RuobrMapper.toMealsBalance(
            info = info.body(),
            history = history.body(),
            calendar = calendar.body(),
            fallbackLimit = _mealsBalance.value.dailyLimitRub
        )
    }

    /**
     * Запрос питания с перебором `food_type`.
     * Первым пробуем уже найденное значение, затем breakfast/lunch/dinner/1/2.
     */
    private suspend fun loadFoodWithFallback(
        label: String,
        request: suspend (String) -> retrofit2.Response<com.google.gson.JsonElement>
    ): retrofit2.Response<com.google.gson.JsonElement> {
        val candidates =
            (listOfNotNull(resolvedFoodType) + RuobrConfig.FOOD_TYPE_CANDIDATES).distinct()
        var last: retrofit2.Response<com.google.gson.JsonElement>? = null
        for (type in candidates) {
            val response = call { request(type) }
            last = response
            logApiResult("$label(food_type=$type)", response)
            if (isApiSuccess(response)) {
                resolvedFoodType = type
                return response
            }
        }
        RegionDiagnosticsLog.log(
            TAG_DATA,
            "$label: ни один food_type не принят (${candidates.joinToString(",")})"
        )
        return last ?: call { request(candidates.first()) }
    }

    private suspend fun loadJournal(): retrofit2.Response<com.google.gson.JsonElement>? = run {
        val response = call {
            RuobrNetwork.servicesApi.journalAttendance(
                childId = childId(),
                startDate = isoDate(-14),
                endDate = isoDate()
            )
        }
        logApiResult("journal_attendance", response)
        if (!response.isSuccessful) return@run null
        response
    }

    suspend fun refreshMealsMenu() = withContext(Dispatchers.IO) {
        runCatching { loadMeals() }
        sessionManager.cachedMealsBalance = _mealsBalance.value
    }

    // ======================== Кэш и сессия ========================

    fun loadCachedData() {
        runCatching {
            sessionManager.cachedProfile?.let { _studentProfile.value = it }
            sessionManager.cachedWeekSchedule?.let { _weekSchedule.value = it }
            sessionManager.cachedHomeworkList?.let { _homeworkList.value = it }
            sessionManager.cachedSubjectSummaries?.let { _subjectSummaries.value = it }
            sessionManager.cachedMealsBalance?.let { _mealsBalance.value = it }
            sessionManager.cachedAttendance?.let { _attendance.value = it }
            sessionManager.cachedRatingInfo?.let { _ratingInfo.value = it }
            sessionManager.cachedCorePeriods?.let { _corePeriods.value = it }
            sessionManager.cachedPeriodsSchedules?.let {
                _periodsSchedules.value = it
                _vacationPeriods.value = calculateVacationPeriods(it)
                _upcomingVacation.value = _vacationPeriods.value.firstOrNull { v -> v.isUpcoming || v.isCurrent }
            }
        }.onFailure {
            RegionDiagnosticsLog.log("CACHE", "ruobr cache incompatible, cleared")
            runCatching { sessionManager.clearCache() }
            clearToEmpty()
        }
        val today = isoDate()
        _scheduleToday.value = _weekSchedule.value[today].orEmpty()
        _scheduleTomorrow.value = _weekSchedule.value[isoDate(1)].orEmpty()
    }

    private fun saveCache() {
        sessionManager.cachedProfile = _studentProfile.value
        sessionManager.cachedWeekSchedule = _weekSchedule.value
        sessionManager.cachedHomeworkList = _homeworkList.value
        sessionManager.cachedSubjectSummaries = _subjectSummaries.value
        sessionManager.cachedMealsBalance = _mealsBalance.value
        sessionManager.cachedAttendance = _attendance.value
        sessionManager.cachedRatingInfo = _ratingInfo.value
        sessionManager.cachedCorePeriods = _corePeriods.value
        sessionManager.cachedPeriodsSchedules = _periodsSchedules.value
    }

    suspend fun saveAuthToken(token: String) {
        sessionManager.clearCache()
        sessionManager.authToken = token
        clearToEmpty()
        fetchRemoteData()
    }

    fun logout() {
        sessionManager.logout()
        clearToEmpty()
    }

    private fun clearToEmpty() {
        _studentProfile.value = StudentProfile()
        _accounts.value = emptyList()
        _classmates.value = emptyList()
        _weekSchedule.value = emptyMap()
        _scheduleToday.value = emptyList()
        _scheduleTomorrow.value = emptyList()
        _homeworkList.value = emptyList()
        _subjectSummaries.value = emptyList()
        _ratingInfo.value = RatingInfo()
        _mealsBalance.value = MealsBalance()
        _attendance.value = AttendanceSummary()
        _periodsSchedules.value = emptyList()
        _corePeriods.value = emptyList()
        _vacationPeriods.value = emptyList()
        _upcomingVacation.value = null
        _achievements.value = AchievementsInfo()
        _arrears.value = emptyList()
        _mailMessages.value = emptyList()
        _activityFeed.value = ActivityFeed()
        _performanceExtras.value = PerformanceExtras()
        _workbookState.value = WorkbookUiState(isUnsupportedRegion = true)
        _softSkillsState.value = SoftSkillsUiState()
        timetableCache = emptyList()
        timetableCacheMs = 0L
        timetableCacheKey = ""
        timetableHomeworkCache = emptyList()
        resolvedFoodType = null
    }

    /**
     * Демо-режим: показывает интерфейс без входа в аккаунт.
     * Данные — из [RuobrDemoDataProvider], без московской специфики (МЭШ, ЕМИАС, «Москвёнок»).
     */
    fun loadDemoData() {
        _studentProfile.value = RuobrDemoDataProvider.studentProfile
        _scheduleToday.value = RuobrDemoDataProvider.scheduleToday
        _scheduleTomorrow.value = emptyList()
        _homeworkList.value = RuobrDemoDataProvider.homeworkList
        _subjectSummaries.value = RuobrDemoDataProvider.subjectSummaries
        _mealsBalance.value = RuobrDemoDataProvider.mealsBalance
        _ratingInfo.value = RuobrDemoDataProvider.ratingInfo
        _attendance.value = RuobrDemoDataProvider.attendance
    }

    // ======================== Разделы без аналога в ruobr ========================

    suspend fun refreshEventsFeed() = withContext(Dispatchers.IO) {
        _isEventsFeedLoading.value = false
    }

    suspend fun refreshAeGroups() = withContext(Dispatchers.IO) { }

    suspend fun searchCircles(rawQuery: String, onlyOpen: Boolean? = null): List<CircleItem> =
        withContext(Dispatchers.IO) {
            _circleSearchResults.value = emptyList()
            _circleSearchError.value = "Кружки и секции недоступны в «Учусь в Кузбассе»"
            emptyList()
        }

    suspend fun claimDailyGift(): String = "Звёзды недоступны в «Учусь в Кузбассе»"

    suspend fun refreshGamificationWorks() = withContext(Dispatchers.IO) { }

    suspend fun launchGamificationWork(work: WorkItem): Result<String> =
        Result.failure(UnsupportedOperationException("Задания недоступны в «Учусь в Кузбассе»"))

    suspend fun claimWorkPoints(work: WorkItem): Result<Int> =
        Result.failure(UnsupportedOperationException("Задания недоступны в «Учусь в Кузбассе»"))

    suspend fun autoCompleteAllQuests(): AutoCompleteResult = AutoCompleteResult(
        completedCount = 0,
        totalStarsEarned = 0,
        message = "Квесты недоступны в «Учусь в Кузбассе»"
    )

    fun setInfiniteStars(enabled: Boolean) {
        sessionManager.infiniteStarsOverride = enabled
        _gamificationProfile.value = _gamificationProfile.value.copy(infiniteStarsOverride = enabled)
    }

    fun unlockReward(id: String) { }

    suspend fun fetchSchoolClasses(): List<SchoolClassSearchItem> = emptyList()

    suspend fun fetchClassStudents(classUid: String): List<ClassmateItem> = emptyList()

    suspend fun sendGift(
        rewardId: String,
        costStars: Int,
        gamificationId: String,
        comment: String,
        isAnonymous: Boolean
    ): Pair<Boolean, String> = false to "Подарки недоступны в «Учусь в Кузбассе»"

    suspend fun uploadAvatar(fileBytes: ByteArray, fileName: String): Boolean = false

    suspend fun deleteAvatar(): Boolean = false

    suspend fun fetchFeedRewards(
        targetProfileId: Long? = null,
        from: String? = null,
        to: String? = null
    ): List<ProfileRewardItem> = emptyList()

    suspend fun fetchMyPersonalRewards(): List<ProfileRewardItem> = emptyList()

    suspend fun fetchSubjectClassRank(
        subjectId: Long? = null,
        subjectName: String? = null,
        targetDate: String? = null
    ): List<AcademicClassRankItem> = emptyList()

    suspend fun fetchLessonClassRank(lesson: LessonScheduleItem): List<AcademicClassRankItem> = emptyList()

    suspend fun fetchLessonDetails(lessonId: Long, lessonType: String? = null): LessonScheduleItem? =
        withContext(Dispatchers.IO) {
            _weekSchedule.value.values.flatten().firstOrNull { it.id == lessonId.toString() }
        }

    suspend fun refreshExams() = withContext(Dispatchers.IO) {
        _egeOgeExams.value = emptyList()
        _govExams.value = emptyList()
    }

    suspend fun fetchExamTasks(examId: Long): EgeOgeSubjectDetailDTO? = null

    suspend fun fetchTaskMaterials(examId: Long, taskId: Long): EgeOgeTaskMaterialsDTO? = null

    suspend fun resolveExamMaterialUrl(materialType: String, materialId: Long): String? = null

    suspend fun refreshPortfolio() = withContext(Dispatchers.IO) {
        _portfolioAchievements.value = emptyList()
        _portfolioDiagnostics.value = emptyList()
    }

    suspend fun fetchPortfolioItemDetail(entityType: String, id: Long): PortfolioItemDetailDTO? = null

    suspend fun fetchCollegeStudentCard(forceRefresh: Boolean = true): StudentCardDTO? {
        _collegeStudentCardNotFound.value = true
        return null
    }

    suspend fun createCollegeStudentCardQr(): StudentCardQrDTO? = null

    suspend fun fetchCollegeAttestation(
        cacheKey: String,
        attestationForms: List<String>,
        academicYearId: Int? = null,
        isCurrentYear: Boolean? = null,
        forceRefresh: Boolean = true
    ): AttestationResponseDTO? = null

    suspend fun downloadCollegeAttestationPdf(context: Context): ru.mesh.expressive.util.DownloadResult =
        ru.mesh.expressive.util.DownloadResult.Error("Недоступно в «Учусь в Кузбассе»")

    fun selectSoftSkillsTeacher(staffId: Long?) { }

    fun clearSoftSkillsActionMessage() {
        _softSkillsState.value = _softSkillsState.value.copy(actionMessage = null)
    }

    suspend fun fetchSoftSkills(
        requestedAcademicYearId: Long? = null,
        requestedPeriodId: Long? = null
    ) = withContext(Dispatchers.IO) {
        _softSkillsState.value = SoftSkillsUiState(
            isLoading = false,
            error = null
        )
    }

    suspend fun saveSoftSkillsSurvey(answers: Map<Long, Long>): Boolean = false

    suspend fun deleteSoftSkillsSurvey(): Boolean = false

    suspend fun fetchWorkbookOverview(forceRefresh: Boolean = false) = withContext(Dispatchers.IO) {
        _workbookState.value = WorkbookUiState(isUnsupportedRegion = true)
    }

    suspend fun fetchWorkbookSubjectWorks(
        subjectId: Long,
        startDate: String,
        endDate: String
    ): List<WorkbookSubjectWorkItem> = emptyList()

    suspend fun fetchWorkbookWorkDetail(
        lessonScheduleItemId: Long,
        workType: WorkbookWorkType
    ): WorkbookWorkDetail? = null

    fun clearWorkbookDetail() {
        _workbookState.value = _workbookState.value.copy(selectedWorkDetail = null)
    }

    fun clearWorkbookUploadError() {
        _workbookState.value = _workbookState.value.copy(uploadError = null)
    }

    fun reportWorkbookUploadError(message: String) {
        _workbookState.value = _workbookState.value.copy(uploadError = message)
    }

    suspend fun refreshActiveWorkbookLessons(nowMs: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) { }

    suspend fun uploadWorkbookPhoto(
        lessonScheduleItemId: Long,
        fileName: String,
        bytes: ByteArray,
        mimeType: String = "image/jpeg",
        variant: Int? = null
    ): Result<String> = Result.failure(UnsupportedOperationException("Тетради недоступны в «Учусь в Кузбассе»"))

    suspend fun updateWorkbookVariant(
        lessonScheduleItemId: Long,
        studentWorkId: Long?,
        variant: Int?
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Тетради недоступны в «Учусь в Кузбассе»"))

    suspend fun deleteWorkbookFile(
        lessonScheduleItemId: Long,
        studentWorkId: Long,
        fileUuid: String
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Тетради недоступны в «Учусь в Кузбассе»"))

    suspend fun fetchAdditionalEducationGroups(): com.google.gson.JsonElement? = null

    suspend fun fetchIssuedBooks(): com.google.gson.JsonElement? = null

    suspend fun fetchCertificates(limit: Int = 20, offset: Int = 0): com.google.gson.JsonElement? = null

    suspend fun fetchMessagesFeed(page: Int = 1, npp: Int = 20): com.google.gson.JsonElement? = null

    suspend fun fetchEpguRegions(): List<EpguRegionModelDto> = emptyList()

    suspend fun fetchEpguChecklists(): List<EpguChecklistDto> = emptyList()

    suspend fun toggleEpguChecklistTask(taskId: Long, isDone: Boolean): Boolean = false

    suspend fun sendEpguFeedback(text: String): Boolean = false
}
