package ru.mesh.expressive.data.remote.ruobr

/**
 * Конфигурация API электронного дневника «Учусь в Кузбассе» (ruobr).
 *
 * ВАЖНО: реальный API живёт на `api3d.ruobr.ru` — это подтверждается дампом
 * строк Flutter-клиента (`package:uchusvkuzbasse_new`) и проверено запросами:
 * `GET https://api3d.ruobr.ru/ba/cabinet/accounts/` отвечает
 * `401 JWT realm="api"` + `{"errors":["Incorrect authentication credentials."]}`.
 * Хост `ruobr.ru` — веб-портал (соглашение, статика, кабинет).
 */
object RuobrConfig {

    /** Базовый URL Retrofit. Обязательно с завершающим слешем. */
    const val BASE_URL = "https://api3d.ruobr.ru/"

    /**
     * Запасной базовый URL — сам веб-кабинет.
     *
     * Кабинет (`cabinet.ruobr.ru`) и мобильное API (`api3d.ruobr.ru`) — один и тот же
     * Django-бэкенд, отдающий те же пути `/ba/...`. Если api3d не принимает
     * веб-сессию и отвечает 401, данные тянутся прямо из кабинета с cookie.
     */
    const val CABINET_API_BASE = "https://cabinet.ruobr.ru/"

    /** Веб-портал (соглашение, помощь, кабинет). */
    const val PORTAL_URL = "https://ruobr.ru"
    const val CABINET_URL = "https://cabinet.ruobr.ru"
    const val AGREEMENT_URL = "https://cabinet.ruobr.ru/static/agreement/"

    // ---------------------- Авторизация (ЕСИА + PKCE) ----------------------

    /**
     * POST `/esia/v2/auth/` — 404 на всех вариантах тела. Не использовать.
     * Оставлена только как константа для диагностики.
     */
    const val ESIA_AUTH_PATH = "esia/v2/auth/"

    /** POST `/esia/app2app/auth/` — 404. Не использовать. */
    const val ESIA_APP2APP_PATH = "esia/app2app/auth/"

    /**
     * Обмен authorization code на сессию:
     * `GET /esia/v2/login/?code=<code>&state=<esia_uuid>`.
     * Маршрут существует: с невалидным code отдаёт 500.
     */
    const val ESIA_V2_LOGIN_PATH = "esia/v2/login/"

    /** Установка сессии по uuid: `GET /alt/login/?esia_uuid=<uuid>`. */
    const val ALT_LOGIN_PATH = "alt/login/"

    /** Альтернативный вход (логин/пароль школы). */
    const val ALT_CHOICE_LOGIN_PATH = "alt/choice/login/"

    /** Текущий пользователь и его токены (после cookie-сессии из WebView). */
    const val JWT_USER_PATH = "jwt/user/"

    /**
     * Точный адрес из лога оригинального клиента:
     * `https://api3d.ruobr.ru/jwt/user/?is_student=True`.
     */
    fun jwtUserUrl(base: String = BASE_URL): String =
        base.trimEnd('/') + "/" + JWT_USER_PATH + "?is_student=True"

    /** Обновление токена: `POST {"token": "<refresh_token>"}`. */
    const val TOKEN_REFRESH_PATH = "token-refresh/"

    /** Значение `state`, которое использует мобильный кабинет ruobr. */
    const val AUTH_STATE = "mobilecabinetvkspherum"

    /**
     * Страница входа веб-кабинета.
     *
     * Именно она формирует подписанный редирект на `esia.gosuslugi.ru/login/`
     * и после авторизации возвращает пользователя в кабинет. Поэтому вход
     * делается одним WebView без ручной сборки параметров ЕСИА.
     */
    const val CABINET_LOGIN_URL = "https://cabinet.ruobr.ru/login/"

    /** Префикс страниц кабинета: если WebView ушёл сюда — вход выполнен. */
    const val CABINET_BASE_URL = "https://cabinet.ruobr.ru"

    /**
     * Маркер «авторизованы только cookie-сессией».
     *
     * Если `/jwt/user/` не вернул JWT, работаем на сессионных cookie:
     * в этом режиме [RuobrNetwork] не отправляет `Authorization`, а добавляет
     * заголовок `Cookie`, собранный из WebView.
     */
    const val COOKIE_SESSION_TOKEN = "cookie-session"

    // ---------------------- Кабинет и выбор ребёнка ----------------------

    const val ACCOUNTS_PATH = "ba/cabinet/accounts/"
    const val SWITCH_CHILD_PATH = "ba/cabinet/switch/"
    const val SETTINGS_PATH = "ba/settings/"

    // ---------------------- Расписание и домашние задания ----------------------

    const val TIMETABLE_PATH = "ba/timetable2/v2/"

    /**
     * v1 использовался оригинальным Flutter-клиентом:
     * `https://api3d.ruobr.ru/ba/timetable2/v1/?child=3547991&start=...&end=...`.
     * Оставлен как рабочий вариант, если v2 с `child=` возвращает пустой массив.
     */
    const val TIMETABLE_V1_PATH = "ba/timetable2/v1/"

    const val CHECK_TASK_PATH = "ba/check_accomplishment_task/"
    const val FILE_UPLOAD_PATH = "ba/s3/fileuploader/"
    const val LEGACY_FILE_UPLOAD_PATH = "ba/fileuploader/"
    const val SOLUTION_TASK_PATH = "ba/solution_task/"

    /**
     * Отдельного эндпоинта домашних заданий в `libapp.so` нет.
     *
     * В снапшоте Flutter-клиента присутствуют только `homework` (поле урока),
     * `docs_for_lesson` и `/ba/check_accomplishment_task/`; строк
     * `/ba/homework/`, `/ba/dz/`, `/ba/task/` не найдено. Поэтому ДЗ читается
     * из ответа расписания, а не отдельным запросом.
     */
    const val HOMEWORK_FIELD = "homework"

    // ---------------------- Оценки, периоды, похвала ----------------------

    const val MARKS_HISTORY_PATH = "ba/new_mark/history/"
    const val MARKS_PERFORMANCE_PATH = "ba/new_mark/performance/"
    const val MARKS_PLACE_PATH = "ba/new_mark/place/"
    const val PERIOD_SUMMARY_PATH = "ba/period_summary/"
    const val PRAISE_PATH = "ba/mark/praise/"
    const val PRAISE_TEMPLATES_PATH = "ba/mark/praise/templates/"

    // ---------------------- Сервисы: питание и турникеты ----------------------

    const val FOOD_CARD_INFO_PATH = "ba/food/card/info/"
    const val FOOD_CARD_HISTORY_PATH = "ba/food/card/history/"
    const val FOOD_CALENDAR_PATH = "ba/food/v2/calendary/"
    const val FOOD_ORDER_PATH = "ba/food/order/"
    const val JOURNAL_ATTENDANCE_PATH = "ba/journal_attendance/"

    /**
     * Обязательный `food_type` для меню и истории питания.
     * В `libapp.so` есть только имя параметра; допустимые значения
     * перебираются в репозитории до `success: true` без `error`.
     */
    val FOOD_TYPE_CANDIDATES = listOf("breakfast", "lunch", "dinner", "1", "2")

    // ---------------------- Достижения, задолженности, почта, активность ----------------------

    /** `/ba/achievements/?child=` → `data.do_direction[]`, `data.project_list`, `data.gto_id`. */
    const val ACHIEVEMENTS_PATH = "ba/achievements/"

    /** `/ba/studies/arrears/?child=` → `data[]`: `topic`, `due_date`, `date`, `question_type`, `subject`. */
    const val ARREARS_PATH = "ba/studies/arrears/"

    /** `/ba/mail/?child=` → `messages[]`: `author`, `subject`, `last_msg_text`, `post_date`, `read`, `type_id`. */
    const val MAIL_PATH = "ba/mail/"

    /** `/ba/activity/?child=` → `events[]`: `tag`, `date`, `text`, `subject`, `mark`, `has_more`, `page`. */
    const val ACTIVITY_PATH = "ba/activity/"

    /**
     * Список одноклассников: `/ba/odnoklassniki/?child=`.
     * Найден в `libapp.so` (offset 823542), без токена отдаёт
     * `401 {"errors":["Incorrect authentication credentials."]}`.
     */
    const val CLASSMATES_PATH = "ba/odnoklassniki/"

    // ---------------------- Прочее ----------------------

    const val NEWS_PATH = "ba/news/"
    const val BUGLOGGER_PATH = "ba/server/buglogger/"

    /** Хосты, страницы которых означают «вход через ЕСИА завершён». */
    val AUTH_HOSTS = setOf("api3d.ruobr.ru", "ruobr.ru", "cabinet.ruobr.ru")

    /** Домены, для которых допускаем продолжение при ошибке SSL в WebView. */
    val SSL_TOLERANT_DOMAINS = listOf("ruobr.ru", "gosuslugi.ru")

    /**
     * Проверка «хост относится к домену и его поддоменам».
     *
     * `isHostOf("cabinet.ruobr.ru", "ruobr.ru") == true`,
     * `isHostOf("evilruobr.ru", "ruobr.ru") == false`.
     */
    fun isHostOf(host: String?, domain: String): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase().trimEnd('.')
        val d = domain.lowercase()
        return h == d || h.endsWith(".$d")
    }

    /** Хост использует сертификаты НУЦ Минцифры (можно игнорировать ошибку SSL в WebView). */
    fun isSslTolerantHost(host: String?): Boolean =
        SSL_TOLERANT_DOMAINS.any { isHostOf(host, it) }

    // ---------------------- Разбор cookie ----------------------

    /** Значение cookie по имени из строки `name=value; name2=value2`. */
    fun cookieValue(cookies: String?, name: String): String? {
        if (cookies.isNullOrBlank()) return null
        return cookies.split(";")
            .asSequence()
            .map { it.trim() }
            .filter { it.startsWith("$name=") }
            .map { it.substringAfter('=') }
            .firstOrNull { it.isNotBlank() }
    }

    /** `csrftoken` (Django) — нужен для `X-CSRFToken` при cookie-запросах. */
    fun csrfFromCookies(cookies: String?): String? =
        cookieValue(cookies, "csrftoken") ?: cookieValue(cookies, "csrfmiddlewaretoken")

    /** `uuid_esia` — идентификатор попытки входа, к нему привязан `/alt/login/`. */
    fun esiaUuidFromCookies(cookies: String?): String? =
        cookieValue(cookies, "uuid_esia") ?: cookieValue(cookies, "esia_uuid")

    /**
     * Извлекает `esia_uuid` / `uuid_esia` / `uuid` из query, фрагмента или
     * «сырого» URL. Жёсткого hex-шаблона больше нет: сервер может прислать
     * любой непустой идентификатор.
     */
    fun uuidFromUrl(url: String?): String? =
        firstAuthParam(url, "esia_uuid", "uuid_esia", "uuid")

    /** `code` из ответа ЕСИА (если сервер прислал его вместо uuid). */
    fun authCodeFromUrl(url: String?): String? =
        firstAuthParam(url, "code")

    private fun firstAuthParam(url: String?, vararg names: String): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull()
        if (uri != null) {
            for (name in names) {
                uri.getQueryParameter(name)?.takeIf { it.isNotBlank() }?.let { return it }
            }
            val fragment = uri.fragment.orEmpty()
            if (fragment.isNotBlank()) {
                for (name in names) {
                    findParam(fragment, name)?.let { return it }
                }
            }
        }
        // На случай URL, который Uri.parse не разобрал (например, уже декодированный фрагмент).
        for (name in names) {
            findParam(url, name)?.let { return it }
        }
        return null
    }

    private fun findParam(source: String, name: String): String? {
        val encoded = Regex("(?:[?&#]|\\A)$name=([^&#]+)")
            .find(source)?.groupValues?.getOrNull(1) ?: return null
        return runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }
            .getOrDefault(encoded).takeIf { it.isNotBlank() }
    }

    /**
     * Есть ли в cookie что-то, чем можно авторизоваться.
     * `csrftoken` сам по себе сессией не является — он есть и у анонимного визитёра.
     */
    fun hasSessionCookies(cookies: String?): Boolean {
        if (cookies.isNullOrBlank()) return false
        val sessionNames = listOf(
            "sessionid", "sessionid_ruobr", "session", "jwt", "token",
            "access_token", "refresh_token", "auth", "ruobr_session"
        )
        return sessionNames.any { cookieValue(cookies, it) != null }
    }

    /** `https://api3d.ruobr.ru/alt/login/?esia_uuid=<uuid>`. */
    fun altLoginUrl(uuid: String): String =
        BASE_URL + ALT_LOGIN_PATH + "?esia_uuid=" + java.net.URLEncoder.encode(uuid, "UTF-8")

    /** `https://api3d.ruobr.ru/esia/v2/login/?code=<code>&state=<state>`. */
    fun esiaV2LoginUrl(code: String, state: String?): String {
        val enc = java.net.URLEncoder.encode(code, "UTF-8")
        val suffix = if (state.isNullOrBlank()) "" else
            "&state=" + java.net.URLEncoder.encode(state, "UTF-8")
        return BASE_URL + ESIA_V2_LOGIN_PATH + "?code=" + enc + suffix
    }

    /** URL, на который ЕСИА делает редирект с code (перехватывается в WebView). */
    fun isEsiaV2LoginRedirect(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("api3d.ruobr.ru", ignoreCase = true) &&
            (uri.path?.startsWith("/" + ESIA_V2_LOGIN_PATH) == true)
    }

    /** Заголовок авторизации. */
    fun bearer(token: String): String =
        if (token.startsWith("Bearer ", ignoreCase = true)) token else "Bearer ${token.trim()}"
}
