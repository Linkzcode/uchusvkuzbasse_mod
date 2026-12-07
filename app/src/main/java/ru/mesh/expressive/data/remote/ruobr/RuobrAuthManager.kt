package ru.mesh.expressive.data.remote.ruobr

import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.util.RegionDiagnosticsLog
import java.security.SecureRandom
import java.util.UUID

/**
 * Авторизация «Учусь в Кузбассе» — подтверждённая схема (по живым запросам):
 *
 * 1. `GET /alt/login/?esia_uuid=<UUID.randomUUID()>` → 200 `{"auth_url": "...",
 *    "error": 0}`. Заголовки: `User-Agent: okhttp/4.12.0`, `Accept: application/json`;
 * 2. `auth_url` открывается в WebView. ЕСИА редиректит на
 *    `https://api3d.ruobr.ru/esia/v2/login/?code=<real>&state=<uuid>`;
 * 3. WebView перехватывает этот редирект; приложение само делает
 *    `GET /esia/v2/login/?code=<code>&state=<state>` с cookie WebView и получает
 *    `uuid_esia` / токен;
 * 4. `bootstrapSession(uuid)`: `GET /jwt/user/?is_student=True` с cookie → Bearer.
 *
 * `POST /esia/app2app/auth/` и `POST /esia/v2/auth/` отдают 404 — не используются.
 */
class RuobrAuthManager(private val sessionManager: SessionManager) {

    companion object {
        private const val TAG = "RUOBR_AUTH"
        private const val TAG_HTTP = "RUOBR_HTTP"
        private const val VERIFIER_LENGTH = 64
        private const val VERIFIER_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

        /** Мобильный Chrome-UA: портал отдаёт мобильную вёрстку и не режет WAF-ом. */
        const val MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 13; SM-A536B) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        /** UA оригинального мобильного клиента для /alt/login/ и /esia/v2/login/. */
        const val OKHTTP_UA = "okhttp/4.12.0"
    }

    private val refreshMutex = Mutex()

    @Volatile
    private var lastRefreshFailureAt: Long = 0L

    /** Результат обмена cookie → сессия. */
    data class Bootstrap(
        val token: String,
        val baseUrl: String,
        val mode: String
    )

    // ------------------------------ PKCE (резервный app2app) ------------------------------

    fun generateCodeVerifier(): String {
        val random = SecureRandom()
        val sb = StringBuilder(VERIFIER_LENGTH)
        repeat(VERIFIER_LENGTH) {
            sb.append(VERIFIER_CHARS[random.nextInt(VERIFIER_CHARS.length)])
        }
        return sb.toString()
    }

    /** `code_challenge` = Base64URL(Стрибог-256(verifier)) без паддинга. */
    fun computeCodeChallenge(codeVerifier: String): String =
        Streebog256.computeStreebog256Base64Url(codeVerifier)

    /** Вариант на SHA-256 — на случай стандартного RFC 7636. */
    fun computeCodeChallengeSha256(codeVerifier: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(hash, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    // ------------------------------ Старт входа ------------------------------

    /**
     * Шаг 1: `GET /alt/login/?esia_uuid=<UUID.randomUUID()>` → `auth_url` (ЕСИА).
     * POST `/esia/app2app/auth/` и `/esia/v2/auth/` больше не вызываются.
     */
    suspend fun buildAuthUrl(): Result<Uri> = withContext(Dispatchers.IO) {
        RegionDiagnosticsLog.log(TAG, "buildAuthUrl: start (alt/login)")
        try {
            resetSessionState()
            val esiaUuid = UUID.randomUUID().toString()
            sessionManager.ruobrEsiaUuid = esiaUuid
            sessionManager.ruobrAuthCode = null
            RegionDiagnosticsLog.log(TAG, "esia_uuid generated: $esiaUuid")

            val url = RuobrConfig.altLoginUrl(esiaUuid)
            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", OKHTTP_UA)
                .header("Accept", "application/json")
                .build()
            RegionDiagnosticsLog.log(TAG_HTTP, "GET /alt/login/: $url")

            val (httpCode, raw) = RuobrNetwork.authClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                RegionDiagnosticsLog.log(
                    TAG_HTTP,
                    "/alt/login/ -> HTTP ${resp.code}, ${body.length}b, " +
                        "location=${resp.header("Location").orEmpty()}, " +
                        "bodyPreview=${body.take(240).replace('\n', ' ')}"
                )
                resp.code to body
            }
            val root = RuobrJson.unwrap(RuobrJson.parse(raw), "data", "result")
            val authUrl = RuobrJson.str(root, "auth_url", "url", "redirect_url")
            val error = RuobrJson.str(root, "error", "detail", "message")
            RegionDiagnosticsLog.log(
                TAG,
                "alt/login parsed: HTTP=$httpCode auth_url=${authUrl ?: "NO"} error=$error"
            )
            if (authUrl.isNullOrBlank()) {
                Result.failure(
                    IllegalStateException("/alt/login/ не вернул auth_url: HTTP $httpCode, error=$error")
                )
            } else {
                RegionDiagnosticsLog.log(TAG, "auth_url received: $authUrl")
                Result.success(Uri.parse(authUrl))
            }
        } catch (e: Exception) {
            RegionDiagnosticsLog.log(TAG, "buildAuthUrl failed: ${e.javaClass.simpleName}: ${e.message}")
            Result.failure(e)
        }
    }

    /** Редирект ЕСИА с authorization code на api3d — перехватывается до загрузки в WebView. */
    fun isEsiaV2LoginRedirect(url: String?): Boolean = RuobrConfig.isEsiaV2LoginRedirect(url)

    /**
     * Шаг 3: `GET /esia/v2/login/?code=<code>&state=<state>` с cookie WebView.
     * Ответ: `{"token":{"token_type":"Bearer","token":"..."}}` — готовый Bearer.
     */
    suspend fun exchangeEsiaCode(code: String, state: String?): Result<String> =
        withContext(Dispatchers.IO) {
            RegionDiagnosticsLog.log(TAG, "exchange: code=${code.take(16)} state=${state ?: "-"}")
            try {
                flushWebViewCookies()
                val cookies = readWebViewCookies()
                logCookies("esia/v2/login", cookies)

                val url = RuobrConfig.esiaV2LoginUrl(code, state)
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", OKHTTP_UA)
                    .header("Accept", "application/json")
                    .apply { if (cookies.isNotBlank()) header("Cookie", cookies) }
                    .build()
                RegionDiagnosticsLog.log(TAG_HTTP, "GET /esia/v2/login/: $url")

                val (httpCode, raw) = RuobrNetwork.authClient.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    RegionDiagnosticsLog.log(
                        TAG_HTTP,
                        "/esia/v2/login/ -> HTTP ${resp.code}, ${body.length}b, " +
                            "bodyPreview=${body.take(300).replace('\n', ' ')}"
                    )
                    resp.code to body
                }

                val parsed = RuobrJson.parse(raw)
                // {"token": {"token_type": "Bearer", "token": "..."}}
                val tokenObj = RuobrJson.unwrap(parsed, "token")
                    ?: RuobrJson.unwrap(parsed, "data", "result")
                        ?.let { RuobrJson.unwrap(it, "token") }
                val bearer = RuobrJson.str(tokenObj, "token")
                val tokenType = RuobrJson.str(tokenObj, "token_type", "tokenType") ?: "Bearer"

                if (!bearer.isNullOrBlank()) {
                    persistTokens(
                        Tokens(access = bearer, refresh = null, tokenType = tokenType)
                    )
                    RegionDiagnosticsLog.log(
                        TAG,
                        "esia/v2/login: got bearer token (len=${bearer.length}), type=$tokenType"
                    )
                    return@withContext bootstrapSessionWithBearer(bearer)
                }

                // Токена нет — только тогда проверяем uuid / error.
                val root = RuobrJson.unwrap(parsed, "data", "result")
                val uuid = RuobrJson.str(root, "uuid_esia", "esia_uuid", "uuid")
                val tokens = extractTokens(parsed)
                val error = RuobrJson.str(root, "error", "detail", "message")
                RegionDiagnosticsLog.log(
                    TAG,
                    "esia/v2/login parsed: HTTP=$httpCode uuid=${uuid ?: "-"} " +
                        "token=no error=$error"
                )
                if (!uuid.isNullOrBlank()) {
                    sessionManager.ruobrEsiaUuid = uuid
                    persistTokens(tokens)
                    return@withContext bootstrapSession(uuid)
                }
                if (!tokens.access.isNullOrBlank()) {
                    persistTokens(tokens)
                    val bootstrap = Bootstrap(
                        tokens.access, RuobrConfig.BASE_URL, "jwt via esia/v2/login"
                    )
                    applyBootstrap(bootstrap)
                    return@withContext Result.success(tokens.access)
                }
                Result.failure(
                    IllegalStateException(
                        "/esia/v2/login/ HTTP $httpCode: token.token/uuid absent, error=$error"
                    )
                )
            } catch (e: Exception) {
                RegionDiagnosticsLog.log(
                    TAG,
                    "exchange failed: ${e.javaClass.simpleName}: ${e.message}"
                )
                Result.failure(e)
            }
        }

    /**
     * `GET /jwt/user/?is_student=True` с готовым Bearer из /esia/v2/login/.
     * Cookie в запрос не уходят — авторизация полностью по токену.
     */
    suspend fun bootstrapSessionWithBearer(token: String): Result<String> =
        withContext(Dispatchers.IO) {
            RuobrNetwork.bootstrapInProgress = true
            try {
                val url = RuobrConfig.jwtUserUrl()
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", OKHTTP_UA)
                    .header("Accept", "application/json")
                    .header("Authorization", RuobrConfig.bearer(token))
                    .build()
                RegionDiagnosticsLog.log(
                    TAG_HTTP,
                    "GET /jwt/user/?is_student=True: bearer len=${token.length}, cookies=NO"
                )
                val (httpCode, raw) = RuobrNetwork.authClient.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    RegionDiagnosticsLog.log(
                        TAG_HTTP,
                        "/jwt/user/ -> HTTP ${resp.code}, ${body.length}b, " +
                            "body=${body.take(600).replace('\n', ' ')}"
                    )
                    resp.code to body
                }
                if (httpCode !in 200..299) {
                    return@withContext Result.failure(
                        IllegalStateException("/jwt/user/ HTTP $httpCode: ${raw.take(200)}")
                    )
                }
                val userRoot = RuobrJson.parse(raw)
                applyUserInfo(userRoot)
                persistTokens(extractTokens(userRoot))
                val access = sessionManager.authToken?.takeIf { it.isNotBlank() } ?: token
                val bootstrap = Bootstrap(
                    access, RuobrConfig.BASE_URL, "jwt via esia/v2/login+bearer"
                )
                applyBootstrap(bootstrap)
                RegionDiagnosticsLog.log(
                    TAG,
                    "bootstrap with bearer ok: mode=${bootstrap.mode} base=${bootstrap.baseUrl}"
                )
                Result.success(access)
            } catch (e: Exception) {
                RegionDiagnosticsLog.log(
                    TAG,
                    "bootstrap with bearer failed: ${e.javaClass.simpleName}: ${e.message}"
                )
                Result.failure(e)
            } finally {
                RuobrNetwork.bootstrapInProgress = false
            }
        }

    /**
     * Шаг 4: `GET /jwt/user/?is_student=True` с cookie WebView → access → Bearer.
     * Bearer в самом запросе НЕ отправляется — он получается из ответа.
     */
    suspend fun bootstrapSession(uuid: String?): Result<String> = withContext(Dispatchers.IO) {
        RuobrNetwork.bootstrapInProgress = true
        try {
            flushWebViewCookies()
            val cookies = readWebViewCookies()
            logCookies("bootstrap", cookies)
            RegionDiagnosticsLog.log(
                TAG,
                "bootstrapSession: uuid=${uuid ?: "-"} " +
                    "cookies=${if (cookies.isBlank()) "EMPTY" else cookies.length.toString()}"
            )

            val jwt = fetchTokensOriginal(
                "api3d /jwt/user/?is_student=True (bootstrap)",
                RuobrConfig.jwtUserUrl(),
                cookies
            )
            if (!jwt.tokens.access.isNullOrBlank()) {
                persistTokens(jwt.tokens)
                val bootstrap = Bootstrap(
                    jwt.tokens.access, RuobrConfig.BASE_URL, "jwt via /jwt/user/"
                )
                applyBootstrap(bootstrap)
                RegionDiagnosticsLog.log(
                    TAG,
                    "bootstrap ok: mode=${bootstrap.mode} base=${bootstrap.baseUrl}"
                )
                return@withContext Result.success(jwt.tokens.access)
            }

            // Резерв: cookie-сессия веб-кабинета / портала, если JWT не выдан.
            val fallback = bootstrapSessionFallback(
                cookies,
                RuobrConfig.csrfFromCookies(cookies),
                uuid
            )
            if (fallback == null) {
                RuobrNetwork.sessionReady = false
                return@withContext Result.failure(
                    IllegalStateException(
                        "Не удалось поднять сессию: /jwt/user/ не вернул JWT и cookie не приняты. " +
                            "Подробности — в RUOBR_AUTH / RUOBR_HTTP."
                    )
                )
            }
            applyBootstrap(fallback)
            Result.success(fallback.token)
        } catch (e: Exception) {
            RegionDiagnosticsLog.log(TAG, "bootstrap failed: ${e.javaClass.simpleName}: ${e.message}")
            Result.failure(e)
        } finally {
            RuobrNetwork.bootstrapInProgress = false
        }
    }

    private fun resetSessionState() {
        RuobrNetwork.sessionReady = false
        RuobrNetwork.bootstrapInProgress = false
        RuobrNetwork.useBase(RuobrConfig.BASE_URL)
        sessionManager.ruobrSessionReady = false
        sessionManager.ruobrApiBase = null
    }

    // ------------------------------ Cookie-сессия ------------------------------

    /**
     * Сбрасывает cookie WebView на диск.
     *
     * Без `flush()` значения из памяти могут быть ещё не записаны в хранилище,
     * и `getCookie()` для другого хоста вернёт пустую строку — именно из-за
     * этого сессия «терялась» сразу после редиректа с Госуслуг.
     */
    fun flushWebViewCookies() {
        runCatching { CookieManager.getInstance().flush() }
            .onFailure {
                RegionDiagnosticsLog.log(TAG, "CookieManager.flush failed: ${it.javaClass.simpleName}")
            }
    }

    /** Собирает cookie кабинета, портала и API в одну строку `name=value; ...`. */
    fun readWebViewCookies(): String {
        val cm = runCatching { CookieManager.getInstance() }.getOrNull() ?: return ""
        val urls = listOf(
            RuobrConfig.CABINET_BASE_URL,
            RuobrConfig.CABINET_BASE_URL + "/",
            RuobrConfig.CABINET_LOGIN_URL,
            RuobrConfig.PORTAL_URL,
            RuobrConfig.PORTAL_URL + "/",
            RuobrConfig.BASE_URL,
            RuobrConfig.BASE_URL + "jwt/user/"
        )
        val parts = linkedSetOf<String>()
        for (url in urls) {
            val raw = runCatching { cm.getCookie(url) }.getOrNull().orEmpty()
            if (raw.isBlank()) continue
            raw.split(";").forEach { pair ->
                val trimmed = pair.trim()
                if (trimmed.isNotEmpty() && trimmed.contains('=')) parts.add(trimmed)
            }
        }
        return parts.joinToString("; ")
    }

    /** Диагностика: пишет имена cookie в лог (без значений токенов). */
    private fun logCookies(source: String, cookies: String) {
        if (cookies.isBlank()) {
            RegionDiagnosticsLog.log(TAG_HTTP, "$source cookies: EMPTY")
            return
        }
        val names = cookies.split(";")
            .map { it.trim().substringBefore('=') }
            .filter { it.isNotBlank() }
            .distinct()
        RegionDiagnosticsLog.log(
            TAG_HTTP,
            "$source cookies (${cookies.length} chars, ${names.size}): ${names.joinToString(",")}"
        )
    }

    /** Общая реализация парсинга: query + фрагмент + «сырой» URL, без hex-шаблона. */
    private fun uuidFromUrl(url: String?): String? = RuobrConfig.uuidFromUrl(url)

    /**
     * Фиксирует параметры редиректа ЕСИА сразу в `shouldOverrideUrlLoading`,
     * не дожидаясь `onPageFinished` и не перехватывая навигацию.
     */
    fun rememberAuthParamsFromUrl(url: String) {
        val uuid = RuobrConfig.uuidFromUrl(url)
        val code = RuobrConfig.authCodeFromUrl(url)
        if (uuid.isNullOrBlank() && code.isNullOrBlank()) return
        if (!uuid.isNullOrBlank()) sessionManager.ruobrEsiaUuid = uuid
        if (!code.isNullOrBlank()) sessionManager.ruobrAuthCode = code
        val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
        RegionDiagnosticsLog.log(
            TAG,
            "auth params from WebView URL: host=$host " +
                "uuid=${if (uuid.isNullOrBlank()) "-" else "yes"} " +
                "code=${if (code.isNullOrBlank()) "-" else "yes"}"
        )
    }

    /**
     * Завершение входа из WebView/deeplink: определяем uuid и поднимаем сессию.
     *
     * @param currentUrl адрес, на котором оказался WebView (может содержать `esia_uuid`).
     */
    suspend fun completeLoginFromWebView(
        currentUrl: String? = null,
        uuidOverride: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!currentUrl.isNullOrBlank()) rememberAuthParamsFromUrl(currentUrl)
        val cookies = readWebViewCookies()
        val uuid = uuidOverride
            ?: RuobrConfig.esiaUuidFromCookies(cookies)
            ?: uuidFromUrl(currentUrl)
            ?: sessionManager.ruobrEsiaUuid
            ?: RuobrConfig.authCodeFromUrl(currentUrl)
            ?: sessionManager.ruobrAuthCode
        RegionDiagnosticsLog.log(
            TAG,
            "completeLogin: uuid=${uuid ?: "-"} url=${currentUrl.orEmpty()}"
        )
        bootstrapSession(uuid)
    }

    /**
     * Резервные пути, если `/jwt/user/` не выдал JWT: cookie-сессия кабинета/портала.
     * Возвращает первый рабочий вариант либо `null`.
     */
    private fun bootstrapSessionFallback(
        cookies: String,
        csrf: String?,
        uuid: String?
    ): Bootstrap? {
        // 1. Подтверждённый в AOT путь: /alt/login/?esia_uuid=<uuid|code>
        //    → /jwt/user/?is_student=True. Cookie из WebView уходят ЯВНО,
        //    потому что sessionid поставлен на cabinet.ruobr.ru и CookieJar
        //    для api3d.ruobr.ru его не вернёт.
        if (!uuid.isNullOrBlank()) {
            val altUrl = RuobrConfig.altLoginUrl(uuid)
            // Шаг 1: /alt/login/ — без Bearer, только cookie из WebView.
            val alt = fetchTokensOriginal("api3d /alt/login/", altUrl, cookies)
            persistTokens(alt.tokens)
            if (!alt.tokens.access.isNullOrBlank()) {
                RegionDiagnosticsLog.log(
                    TAG,
                    "alt/login issued access (${alt.tokens.access.length} chars), " +
                        "refresh=${if (alt.tokens.refresh.isNullOrBlank()) "no" else "yes"}"
                )
                return Bootstrap(alt.tokens.access, RuobrConfig.BASE_URL, "jwt via alt/login")
            }
            // Шаг 2: /jwt/user/?is_student=True — Bearer из ответа alt/login,
            // либо уже сохранённый access; cookie уходят так же.
            val accessForJwt = alt.tokens.access ?: sessionManager.authToken
            val jwt = fetchTokensOriginal(
                "api3d /jwt/user/?is_student=True (after alt)",
                RuobrConfig.jwtUserUrl(),
                cookies,
                bearer = accessForJwt
            )
            persistTokens(jwt.tokens)
            if (!jwt.tokens.access.isNullOrBlank()) {
                return Bootstrap(
                    jwt.tokens.access,
                    RuobrConfig.BASE_URL,
                    "jwt via alt/login+jwt/user"
                )
            }
        }

        // 2. Прямой /jwt/user/?is_student=True на обоих хостах.
        val hosts = listOf(
            "api3d" to RuobrConfig.BASE_URL,
            "cabinet" to RuobrConfig.CABINET_API_BASE
        )
        for ((label, base) in hosts) {
            val direct = fetchTokensOriginal(
                "$label /jwt/user/?is_student=True",
                RuobrConfig.jwtUserUrl(base),
                cookies,
                bearer = sessionManager.authToken
            )
            persistTokens(direct.tokens)
            if (!direct.tokens.access.isNullOrBlank()) {
                return Bootstrap(direct.tokens.access, base, "jwt via $label")
            }
        }

        // 3. Резерв: cookie веб-кабинета с Referer и CSRF (для входа через
        // cabinet.ruobr.ru/login/ без вызова /esia/v2/auth/).
        if (cookies.isNotBlank()) {
            val apiJwt = fetchTokens(
                "api3d /jwt/user/?is_student=True (cookie)",
                RuobrConfig.jwtUserUrl(),
                cookies,
                csrf
            )
            if (!apiJwt.tokens.access.isNullOrBlank()) {
                return Bootstrap(apiJwt.tokens.access, RuobrConfig.BASE_URL, "jwt via web cookies")
            }
            val portalTokens = fetchTokensFromPortal(cookies)
            if (!portalTokens.access.isNullOrBlank()) {
                return Bootstrap(portalTokens.access, RuobrConfig.BASE_URL, "jwt via portal")
            }
            val cabinetJwt = fetchTokens(
                "cabinet /jwt/user/?is_student=True (cookie)",
                RuobrConfig.jwtUserUrl(RuobrConfig.CABINET_API_BASE),
                cookies,
                csrf
            )
            if (!cabinetJwt.tokens.access.isNullOrBlank()) {
                return Bootstrap(cabinetJwt.tokens.access, RuobrConfig.CABINET_API_BASE,
                    "jwt via cabinet cookies")
            }
        }

        // 4. JWT нет — проверяем, что данные читаются по cookie, и выбираем хост.
        for ((label, base) in hosts) {
            val code = probeDataAccess(base + RuobrConfig.ACCOUNTS_PATH, cookies, csrf)
            if (code in 200..299) {
                return Bootstrap(RuobrConfig.COOKIE_SESSION_TOKEN, base, "cookie session via $label")
            }
        }
        return null
    }

    private fun applyBootstrap(bootstrap: Bootstrap) {
        sessionManager.authToken = bootstrap.token
        sessionManager.ruobrApiBase = bootstrap.baseUrl
        sessionManager.ruobrSessionReady = true
        RuobrNetwork.useBase(bootstrap.baseUrl)
        RuobrNetwork.sessionReady = true
        RegionDiagnosticsLog.log(
            TAG,
            "applyBootstrap: tokenLen=${bootstrap.token.length}, mode=${bootstrap.mode}, " +
                "base=${bootstrap.baseUrl}, userId=${sessionManager.ruobrUserId}, " +
                "personId=${sessionManager.personId}, studentId=${sessionManager.studentId}, " +
                "childId=${sessionManager.ruobrChildId}, group=${sessionManager.ruobrUserGroup ?: "-"}"
        )
    }

    private data class FetchResult(val code: Int, val tokens: Tokens)

    /**
     * Запрос по схеме оригинального клиента: базовые заголовки + cookie WebView
     * (в том числе кросс-доменные `cabinet.ruobr.ru` → `api3d.ruobr.ru`) и,
     * если он уже есть, `Authorization: Bearer <access>`.
     *
     * `/alt/login/` вызывается без Bearer, `/jwt/user/?is_student=True` — с
     * токеном из ответа `/alt/login/` (или из сессии), либо только с cookie.
     */
    private fun fetchTokensOriginal(
        label: String,
        url: String,
        cookies: String? = null,
        bearer: String? = null
    ): FetchResult {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", MOBILE_CHROME_UA)
                .header("Accept", "application/json")
                .header("Accept-Language", "ru-RU,ru;q=0.9")
                .apply {
                    // sessionid выставлен на cabinet.ruobr.ru, CookieJar для
                    // api3d.ruobr.ru его не вернёт — передаём cookie явно.
                    if (!cookies.isNullOrBlank()) header("Cookie", cookies)
                    if (!bearer.isNullOrBlank()) {
                        header("Authorization", RuobrConfig.bearer(bearer))
                    }
                }
                .build()
            RegionDiagnosticsLog.log(
                TAG_HTTP,
                "$label -> request ${request.url}, " +
                    "cookie=${if (cookies.isNullOrBlank()) "no" else "yes"}, " +
                    "bearer=${if (bearer.isNullOrBlank()) "no" else "yes"}"
            )
            RuobrNetwork.authClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                RegionDiagnosticsLog.log(
                    TAG_HTTP,
                    "$label -> HTTP ${response.code}, ${body.length} bytes, " +
                        "location=${response.header("Location").orEmpty()}"
                )
                if (label.contains("/jwt/user/")) {
                    applyUserInfo(RuobrJson.parse(body))
                }
                val tokens = parseTokensFromText(body)
                if (!tokens.access.isNullOrBlank()) {
                    RegionDiagnosticsLog.log(TAG_HTTP, "$label -> JWT found")
                } else if (body.isNotBlank()) {
                    RegionDiagnosticsLog.log(TAG_HTTP, "$label body: ${body.take(220).replace('\n', ' ')}")
                }
                FetchResult(response.code, tokens)
            }
        }.getOrElse {
            RegionDiagnosticsLog.log(TAG, "$label failed: ${it.javaClass.simpleName}: ${it.message}")
            FetchResult(0, Tokens(null, null))
        }
    }

    /**
     * Один GET с cookie-сессией веб-кабинета: заголовки `Cookie`, `Referer`, `X-CSRFToken`.
     * Это резервный путь — в оригинальном мобильном клиенте он не используется.
     * Возвращает код ответа и найденные токены.
     */
    private fun fetchTokens(label: String, url: String, cookies: String, csrf: String?): FetchResult {
        if (cookies.isBlank()) return FetchResult(0, Tokens(null, null))
        return runCatching {
            val request = buildCookieRequest(url, cookies, csrf)
            RuobrNetwork.authClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                RegionDiagnosticsLog.log(
                    TAG_HTTP,
                    "$label -> HTTP ${response.code}, ${body.length} bytes, " +
                        "location=${response.header("Location").orEmpty()}"
                )
                val tokens = parseTokensFromText(body)
                if (tokens.access != null) {
                    RegionDiagnosticsLog.log(TAG_HTTP, "$label -> JWT found")
                } else if (body.isNotBlank()) {
                    RegionDiagnosticsLog.log(TAG_HTTP, "$label body: ${body.take(220).replace('\n', ' ')}")
                }
                FetchResult(response.code, tokens)
            }
        }.getOrElse {
            RegionDiagnosticsLog.log(TAG, "$label failed: ${it.javaClass.simpleName}: ${it.message}")
            FetchResult(0, Tokens(null, null))
        }
    }

    /** Проверяет, отдаёт ли хост данные по cookie (2xx = сессия живая). */
    private fun probeDataAccess(url: String, cookies: String, csrf: String?): Int {
        if (cookies.isBlank()) return 0
        return runCatching {
            val request = buildCookieRequest(url, cookies, csrf)
            RuobrNetwork.authClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val uri = runCatching { Uri.parse(url) }.getOrNull()
                RegionDiagnosticsLog.log(
                    TAG_HTTP,
                    "probe ${uri?.host.orEmpty()}${uri?.path.orEmpty()} -> HTTP ${response.code}, " +
                        "${body.length} bytes"
                )
                response.code
            }
        }.getOrDefault(0)
    }

    private fun buildCookieRequest(url: String, cookies: String, csrf: String?): Request {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", MOBILE_CHROME_UA)
            .header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9")
            .header("Cookie", cookies)
            .header("Referer", RuobrConfig.CABINET_BASE_URL + "/")
            .header("Origin", RuobrConfig.CABINET_BASE_URL)
            .header("X-Requested-With", "XMLHttpRequest")
        if (!csrf.isNullOrBlank()) {
            builder.header("X-CSRFToken", csrf)
            builder.header("X-CSRF-Token", csrf)
        }
        return builder.build()
    }

    /** `GET https://ruobr.ru` с заголовком Cookie → поиск JWT в ответе. */
    private fun fetchTokensFromPortal(cookies: String): Tokens {
        if (cookies.isBlank()) return Tokens(null, null)
        val csrf = RuobrConfig.csrfFromCookies(cookies)
        return fetchTokens("portal", RuobrConfig.PORTAL_URL + "/", cookies, csrf).tokens
    }

    /** Вытаскивает `access`/`refresh` из HTML или JSON без строгой схемы. */
    private fun parseTokensFromText(text: String): Tokens {
        if (text.isBlank()) return Tokens(null, null)
        RuobrJson.parse(text)?.let { el ->
            val direct = extractTokens(el)
            if (!direct.access.isNullOrBlank()) return direct
        }
        val access = Regex(
            "\"(?:access|access_token|widget_access_token|accessToken|jwt|token_user)\"" +
                "\\s*:\\s*\"([^\"]{16,})\""
        ).find(text)?.groupValues?.getOrNull(1)
        val refresh = Regex(
            "\"(?:refresh|refresh_token|refreshToken)\"\\s*:\\s*\"([^\"]{16,})\""
        ).find(text)?.groupValues?.getOrNull(1)
        return Tokens(access, refresh)
    }

    /** Ручной импорт токена (экран «Импорт токена»). */
    suspend fun importAccessToken(token: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = token.trim().removePrefix("Bearer ").trim()
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Пустой токен"))
        sessionManager.authToken = clean
        RuobrNetwork.useBase(RuobrConfig.BASE_URL)
        val response = runCatching { RuobrNetwork.cabinetApi.currentUser() }.getOrNull()
        if (response != null && response.isSuccessful) {
            RuobrNetwork.sessionReady = true
            sessionManager.ruobrSessionReady = true
            applyUserInfo(RuobrJson.parse(response.body()?.toString()))
        } else {
            RegionDiagnosticsLog.log(
                TAG,
                "imported token rejected: HTTP ${response?.code() ?: "-"} " +
                    response?.let { RuobrNetwork.errorMessage(it) }.orEmpty()
            )
        }
        Result.success(clean)
    }

    /** Обработка deep link (если вход вернулся по кастомной схеме). */
    suspend fun handleAuthRedirect(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description") ?: error
            return@withContext Result.failure(IllegalStateException("Ошибка ЕСИА: $error ($desc)"))
        }
        val uuid = RuobrConfig.uuidFromUrl(uri.toString())
        if (!uuid.isNullOrBlank()) sessionManager.ruobrEsiaUuid = uuid
        val code = RuobrConfig.authCodeFromUrl(uri.toString())
        if (!code.isNullOrBlank()) sessionManager.ruobrAuthCode = code
        RegionDiagnosticsLog.log(
            TAG,
            "handleAuthRedirect: data=$uri uuid=${if (uuid.isNullOrBlank()) "-" else uuid} " +
                "code=${if (code.isNullOrBlank()) "-" else "yes"}"
        )
        val state = uri.getQueryParameter("state")
        RegionDiagnosticsLog.log(TAG, "handleAuthRedirect: state=${state ?: "-"}")
        // ЕСИА может вернуть только code — тогда его нужно обменять через
        // GET /esia/v2/login/, а не подставлять в /alt/login/.
        if (!code.isNullOrBlank() && uuid.isNullOrBlank()) {
            return@withContext exchangeEsiaCode(code, state ?: sessionManager.ruobrEsiaUuid)
        }
        completeLoginFromWebView(uri.toString(), uuidOverride = uuid)
    }

    // ------------------------------ Продление сессии ------------------------------

    /**
     * `POST /token-refresh/ {"token": "<refresh_token>"}`.
     * Если refresh-токена нет — переиспользуем cookie-сессию WebView.
     */
    suspend fun refreshTokens(): Result<String> = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            try {
                val refresh = sessionManager.ruobrRefreshToken?.takeIf { it.isNotBlank() }
                if (refresh == null) {
                    RegionDiagnosticsLog.log(TAG, "refresh: no refresh-token, re-bootstrap from cookies")
                    lastRefreshFailureAt = System.currentTimeMillis()
                    flushWebViewCookies()
                    val rebootstrap = completeLoginFromWebView()
                    if (rebootstrap.isFailure) lastRefreshFailureAt = System.currentTimeMillis()
                    return@withLock rebootstrap
                }
                val response = RuobrNetwork.authApi.refreshToken(mapOf("token" to refresh))
                if (!response.isSuccessful) {
                    val err = RuobrNetwork.errorMessage(response)
                    RegionDiagnosticsLog.log(TAG, "token-refresh -> HTTP ${response.code()} $err")
                    lastRefreshFailureAt = System.currentTimeMillis()
                    if (response.code() in listOf(400, 401, 403)) {
                        sessionManager.ruobrRefreshToken = null
                        RegionDiagnosticsLog.log(TAG, "token-refresh rejected, falling back to cookies")
                        val rebootstrap = completeLoginFromWebView()
                        if (rebootstrap.isFailure) lastRefreshFailureAt = System.currentTimeMillis()
                        return@withLock rebootstrap
                    }
                    return@withLock Result.failure(IllegalStateException("Не удалось продлить сессию: $err"))
                }
                val tokens = extractTokens(RuobrJson.parse(response.body()?.toString()))
                if (tokens.access.isNullOrBlank()) {
                    return@withLock Result.failure(IllegalStateException("Пустой ответ token-refresh"))
                }
                persistTokens(tokens)
                RuobrNetwork.sessionReady = true
                RegionDiagnosticsLog.log(TAG, "token refreshed")
                Result.success(tokens.access!!)
            } catch (e: Exception) {
                RegionDiagnosticsLog.log(TAG, "refresh failed: ${e.javaClass.simpleName}: ${e.message}")
                Result.failure(e)
            }
        }
    }

    /** Не чаще одного раза в 20 секунд — чтобы не долбить сервер при 401-шторме. */
    fun canAttemptRefresh(): Boolean =
        System.currentTimeMillis() - lastRefreshFailureAt > 20_000L

    // ------------------------------ Внутреннее ------------------------------

    private data class Tokens(
        val access: String?,
        val refresh: String?,
        val tokenType: String? = null
    )

    private fun extractTokens(root: com.google.gson.JsonElement?): Tokens {
        val candidates = buildList {
            RuobrJson.obj(root)?.let { add(it) }
            RuobrJson.unwrap(root, "data", "result", "user", "tokens")?.let { add(it) }
            RuobrJson.unwrap(root, "data")?.let { inner ->
                RuobrJson.unwrap(inner, "tokens", "user")?.let { add(it) }
            }
            // {"token": {"token_type": "Bearer", "token": "..."}}
            RuobrJson.unwrap(root, "token")?.let { add(it) }
            RuobrJson.unwrap(root, "data", "result")?.let { outer ->
                RuobrJson.unwrap(outer, "token")?.let { add(it) }
            }
        }
        var access: String? = null
        var refresh: String? = null
        var tokenType: String? = null
        for (obj in candidates) {
            if (access == null) {
                access = RuobrJson.str(
                    obj, "access_token", "widget_access_token", "accessToken",
                    "token", "jwt", "token_user", "access"
                )
            }
            if (refresh == null) {
                refresh = RuobrJson.str(obj, "refresh_token", "refreshToken", "refresh")
            }
            if (tokenType == null) {
                tokenType = RuobrJson.str(obj, "token_type", "tokenType")
            }
        }
        return Tokens(access, refresh, tokenType)
    }

    private fun persistTokens(tokens: Tokens) {
        tokens.access?.let { sessionManager.authToken = it }
        tokens.tokenType?.let { sessionManager.authTokenType = it }
        if (!tokens.refresh.isNullOrBlank()) {
            sessionManager.ruobrRefreshToken = tokens.refresh
        }
    }

    /**
     * `/jwt/user/?is_student=True` в живой сессии возвращает плоский объект:
     * `id`, `first_name`, `last_name`, `group`, `group_num`, `user_img`.
     * Раньше читались только `fio`/`uuid_esia`/`default_child`, поэтому имя,
     * класс и childId в сессию не попадали — расписание уходило без `child=`.
     */
    private fun applyUserInfo(root: com.google.gson.JsonElement?) {
        val obj = RuobrJson.unwrap(root, "data", "result", "user") ?: return
        val userId = RuobrJson.long(obj, "id", "user_id")
        if (userId != null && userId > 0L) {
            sessionManager.ruobrUserId = userId
            sessionManager.personId = userId
            sessionManager.studentId = userId
            sessionManager.profileId = userId.toString()
            // В оригинале `child=3547991` совпадает с `id` из /jwt/user/.
            // accounts может уточнить childId позже, но пустой child больше не будет.
            if (sessionManager.ruobrChildId <= 0L) sessionManager.ruobrChildId = userId
        }

        val firstName = RuobrJson.str(obj, "first_name", "name")
        val lastName = RuobrJson.str(obj, "last_name", "surname")
        val middleName = RuobrJson.str(obj, "middle_name", "patronymic")
        firstName?.let { sessionManager.ruobrUserFirstName = it }
        lastName?.let { sessionManager.ruobrUserLastName = it }
        middleName?.let { sessionManager.ruobrUserMiddleName = it }

        val fio = RuobrJson.str(obj, "fio")
            ?: listOfNotNull(lastName, firstName, middleName)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .takeIf { it.isNotBlank() }
        if (!fio.isNullOrBlank()) sessionManager.ruobrUserName = fio

        val group = RuobrJson.str(obj, "group", "class_num", "class_name")
            ?: run {
                val num = RuobrJson.int(obj, "group_num")
                val lit = RuobrJson.str(obj, "group_lit")
                if (num == null && lit.isNullOrBlank()) null
                else "${num ?: ""}${lit.orEmpty()}".trim().takeIf { it.isNotBlank() }
            }
        if (!group.isNullOrBlank()) {
            sessionManager.ruobrUserGroup = group
            sessionManager.ruobrClassName = group
        }

        // Школа: в живом ответе это `school` (например, «МБОУ СОШ №1»).
        RuobrJson.str(obj, "school", "school_name", "edu_org_name", "org_name")
            ?.takeIf { it.isNotBlank() }
            ?.let { sessionManager.ruobrSchoolName = it }

        // Роль: `status` = «ученик» / «родитель» / «учитель».
        RuobrJson.str(obj, "status", "role", "user_status")
            ?.takeIf { it.isNotBlank() }
            ?.let { sessionManager.ruobrUserStatus = it }

        RuobrJson.str(obj, "birth_date", "birthday", "date_birth")
            ?.takeIf { it.isNotBlank() }
            ?.let { sessionManager.ruobrUserBirthDate = it }

        RuobrJson.long(obj, "school_terrirtory_id", "school_territory_id", "territory_id")
            ?.takeIf { it > 0L }
            ?.let { sessionManager.ruobrSchoolTerritoryId = it }

        jsonFlag(obj, "school_is_food")?.let { sessionManager.ruobrSchoolIsFood = it }
        jsonFlag(obj, "school_is_tourniquet")?.let { sessionManager.ruobrSchoolIsTourniquet = it }

        RuobrJson.str(obj, "uuid_esia", "esia_uuid")?.let { sessionManager.ruobrEsiaUuid = it }
        RuobrJson.long(obj, "default_child", "child_id", "id_child")?.takeIf { it > 0L }
            ?.let { sessionManager.ruobrChildId = it }
        RuobrJson.str(obj, "user_img", "photo")?.let { sessionManager.ruobrUserAvatar = it }

        RegionDiagnosticsLog.log(
            TAG,
            "user info parsed: id=${userId ?: 0L}, name=${fio ?: "-"}, " +
                "group=${group ?: "-"}, school=${sessionManager.ruobrSchoolName ?: "-"}, " +
                "status=${sessionManager.ruobrUserStatus ?: "-"}, " +
                "childId=${sessionManager.ruobrChildId}"
        )
        RegionDiagnosticsLog.log(
            TAG,
            "/jwt/user/ keys=[${obj.keySet().joinToString(",")}]"
        )
    }

    /** Флаг из JSON: приходит и `true/false`, и `1/0`, и строкой. */
    private fun jsonFlag(o: JsonObject, vararg keys: String): Boolean? {
        for (key in keys) {
            val v = o.get(key) ?: continue
            if (!v.isJsonPrimitive) continue
            val p = v.asJsonPrimitive
            if (p.isBoolean) return p.asBoolean
            val raw = p.asString.trim()
            raw.toIntOrNull()?.let { return it != 0 }
            if (raw.equals("true", ignoreCase = true)) return true
            if (raw.equals("false", ignoreCase = true)) return false
        }
        return null
    }
}
