package ru.mesh.expressive.data.remote.ruobr

import android.webkit.CookieManager
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.mesh.expressive.util.RegionDiagnosticsLog
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Сетевой клиент ruobr.
 *
 * Отличия от МЭШ-слоя:
 *  - один базовый хост (`api3d.ruobr.ru`) вместо девяти;
 *  - авторизация `Authorization: Bearer <access_token>`, а если JWT получить
 *    не удалось — сессионные cookie веб-кабинета;
 *  - при отказе api3d принимать веб-сессию базовый хост переключается на
 *    `cabinet.ruobr.ru` (см. [apiBaseUrl]);
 *  - cookie нужны только на этапе входа через WebView (ЕСИА), поэтому
 *    cookie-jar есть лишь у auth-клиента.
 */
object RuobrNetwork {

    private const val TAG = "RUOBR_HTTP"
    private const val TAG_AUTH = "RUOBR_AUTH"
    private const val TAG_BODY = "RUOBR_BODY"
    private const val BODY_LOG_LIMIT = 500

    /** Поставщик текущего access-token (обычно `SessionManager.authToken`). */
    @Volatile
    var tokenProvider: () -> String? = { null }

    /**
     * Поставщик сессионных cookie кабинета.
     *
     * Если `/jwt/user/` не отдал JWT, авторизация держится на cookie
     * `cabinet.ruobr.ru` + `ruobr.ru` — их и отправляем в заголовке `Cookie`.
     */
    @Volatile
    var cookieProvider: () -> String? = { null }

    /** `csrftoken` из cookie — уходит в `X-CSRFToken` для cookie-запросов. */
    @Volatile
    var csrfProvider: () -> String? = { null }

    /** Уведомление об истёкшей сессии (для UI). */
    @Volatile
    var onUnauthorized: (() -> Unit)? = null

    /**
     * Первичная инициализация сессии завершена.
     *
     * Пока флаг `false`, любой 401 трактуется как «сессия ещё не поднята» и
     * **не** приводит к выкидыванию пользователя на экран входа. Именно этот
     * флаг убирает мгновенный вылет сразу после входа через WebView.
     */
    @Volatile
    var sessionReady: Boolean = false

    /** Идёт первичный обмен cookie → JWT; 401 в это время игнорируются. */
    @Volatile
    var bootstrapInProgress: Boolean = false

    /**
     * Базовый хост для запросов данных.
     *
     * Стартует с [RuobrConfig.BASE_URL]; если api3d отвечает 401 на cookie-сессию,
     * [RuobrAuthManager] переключает его на [RuobrConfig.CABINET_API_BASE].
     */
    @Volatile
    var apiBaseUrl: String = RuobrConfig.BASE_URL

    private const val TIMEOUT_SECONDS = 25L

    /** UA, который сервер ruobr не отбрасывает WAF-ом (проверено запросами). */
    private const val USER_AGENT = "okhttp/4.12.0"

    private val unauthorizedCounter = AtomicInteger(0)

    @Volatile
    private var lastUnauthorizedAt: Long = 0L

    val gson: Gson = GsonBuilder().setLenient().create()

    /** Cookie-jar, разделяющий cookies с WebView (нужен для ЕСИА-входа). */
    val webViewCookieJar: CookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            runCatching {
                val cm = CookieManager.getInstance()
                val urlStr = url.toString()
                cookies.forEach { cm.setCookie(urlStr, it.toString()) }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val raw = runCatching { CookieManager.getInstance().getCookie(url.toString()) }.getOrNull()
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(";").mapNotNull { Cookie.parse(url, it.trim()) }
        }
    }

    private val logging = HttpLoggingInterceptor { message ->
        RegionDiagnosticsLog.log(TAG, message.take(1200))
    }.apply { level = HttpLoggingInterceptor.Level.BASIC }

    /**
     * Точечный дамп первых [BODY_LOG_LIMIT] байт ответов, без которых нельзя
     * понять, почему UI пустой при HTTP 200. BASIC-логера достаточно для
     * статусов, но тела он не показывает, а общий BODY залил бы лог токенами.
     */
    private val bodyLogger = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        val path = request.url.encodedPath
        val isAccounts = path == "/${RuobrConfig.ACCOUNTS_PATH}"
        val isTimetable = path == "/${RuobrConfig.TIMETABLE_PATH}" ||
            path == "/${RuobrConfig.TIMETABLE_V1_PATH}"
        if (isAccounts || isTimetable) {
            val body = response.body
            if (body != null) {
                runCatching {
                    val source = body.source()
                    source.request(Long.MAX_VALUE)
                    val preview = String(
                        source.buffer.clone().readByteArray(BODY_LOG_LIMIT.toLong()),
                        Charsets.UTF_8
                    ).replace('\n', ' ').replace('\r', ' ')
                    RegionDiagnosticsLog.log(
                        TAG_BODY,
                        "$path?${request.url.query.orEmpty()} -> HTTP ${response.code}, " +
                            "body ${body.contentLength()}b, first${BODY_LOG_LIMIT}b=$preview"
                    )
                }.onFailure { e ->
                    RegionDiagnosticsLog.log(
                        TAG_BODY,
                        "$path body log failed: ${e.javaClass.simpleName}: ${e.message}"
                    )
                }
            }
        }
        response
    }

    // ---------------------- Доверие к НУЦ Минцифры РФ ----------------------

    /**
     * Сертификаты `*.ruobr.ru` и `*.gosuslugi.ru` выпущены НУЦ Минцифры.
     * Основные корни уже подключены в `network_security_config.xml`
     * (`russian_trusted_root_ca`, `ministry_of_digital_root`), но на части
     * устройств цепочка всё равно не собирается (старый Android, отсутствующий
     * промежуточный сертификат). Поэтому дополнительно принимаем цепочки,
     * выпущенные российскими УЦ, и пишем это в диагностический лог.
     */
    private val russianCaMarkers = listOf(
        "russian trusted",
        "ministry of digital",
        "mincifry",
        "минцифры",
        "the ministry of digital development"
    )

    private val trustManager: X509TrustManager by lazy {
        val standard = TrustManagerFactory
            .getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .firstOrNull()
        object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                standard?.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                try {
                    standard?.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    if (isRussianCaChain(chain)) {
                        RegionDiagnosticsLog.log(
                            "RUOBR_TLS",
                            "chain accepted by Russian CA fallback (${chain?.firstOrNull()?.subjectDN?.name ?: "-"})"
                        )
                    } else {
                        throw e
                    }
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> =
                standard?.acceptedIssuers ?: emptyArray()
        }
    }

    private fun isRussianCaChain(chain: Array<out X509Certificate>?): Boolean {
        if (chain.isNullOrEmpty()) return false
        return chain.any { cert ->
            val dn = "${cert.subjectDN?.name} ${cert.issuerDN?.name}".lowercase()
            russianCaMarkers.any { dn.contains(it) }
        }
    }

    private val sslSocketFactory: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }.socketFactory
    }

    /**
     * Базовый клиент.
     *
     * @param attachSession подмешивать ли `Authorization` / `Cookie`.
     * Для auth-клиента (`/esia/v2/auth/`, `/alt/login/`, `/jwt/user/`,
     * `/token-refresh/`) это нужно выключить: оригинальный Flutter-клиент
     * отправляет эти запросы без сессионных заголовков, а сервер сам
     * связывает попытку входа по `esia_uuid` и cookie, поставленным WebView.
     */
    private fun baseBuilder(attachSession: Boolean = true): OkHttpClient.Builder = OkHttpClient.Builder()
        .sslSocketFactory(sslSocketFactory, trustManager)
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                // Набор заголовков соответствует оригинальному клиенту:
                // Authorization: Bearer / Accept / User-Agent / Content-Type.
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Accept-Language", "ru")

            if (attachSession) {
                val token = tokenProvider()?.trim()?.takeIf { it.isNotBlank() }
                val cookieSession = token == RuobrConfig.COOKIE_SESSION_TOKEN
                // Во время обмена cookie → JWT не подмешиваем старый Bearer:
                // сервер может отклонить запрос из-за конфликта двух способов авторизации.
                if (!token.isNullOrBlank() && !cookieSession && !bootstrapInProgress &&
                    original.header("Authorization") == null
                ) {
                    builder.header("Authorization", RuobrConfig.bearer(token))
                }

                // Cookie нужны только для резервного входа через веб-кабинет.
                // CSRF/Referer в оригинальном мобильном клиенте не используются,
                // поэтому в общие запросы их больше не добавляем.
                val cookies = cookieProvider()?.takeIf { it.isNotBlank() }
                if (cookies != null && original.header("Cookie") == null) {
                    builder.header("Cookie", cookies)
                }
            }
            chain.proceed(builder.build())
        }
        .addInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            if (response.code == 401) {
                val authKind = when {
                    request.header("Authorization") != null -> "bearer"
                    request.header("Cookie") != null -> "cookie"
                    else -> "none"
                }
                RegionDiagnosticsLog.log(
                    TAG,
                    "401 ${request.method} ${request.url.encodedPath} auth=$authKind " +
                        "ready=$sessionReady bootstrap=$bootstrapInProgress " +
                        "www-auth=${response.header("WWW-Authenticate").orEmpty()}"
                )
            }
            response
        }
        .addInterceptor(bodyLogger)
        .addInterceptor(logging)

    /** Клиент API (Bearer либо Cookie). */
    val apiClient: OkHttpClient by lazy { baseBuilder().build() }

    /**
     * Клиент авторизации.
     *
     * Не подмешивает ни Bearer, ни cookie из [cookieProvider]: cookie берутся
     * из [webViewCookieJar], который синхронизирует их с CookieManager WebView.
     * Именно так работает оригинальный клиент: `/alt/login/` использует cookie,
     * поставленные WebView при редиректе с ЕСИА, и уже после этого отдаёт
     * токены через `/jwt/user/`.
     */
    val authClient: OkHttpClient by lazy {
        baseBuilder(attachSession = false)
            // Диагностика заголовков: значения не пишем, только имена.
            .addInterceptor { chain ->
                val names = chain.request().headers.names().sorted().joinToString(",")
                RegionDiagnosticsLog.log(TAG_AUTH, "auth request ${chain.request().method} " +
                    "${chain.request().url.encodedPath} headers=[$names]")
                chain.proceed(chain.request())
            }
            .cookieJar(webViewCookieJar)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val retrofitCache = ConcurrentHashMap<String, Retrofit>()

    private fun retrofit(client: OkHttpClient, baseUrl: String = apiBaseUrl): Retrofit =
        retrofitCache.getOrPut("$baseUrl|${System.identityHashCode(client)}") {
            Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
        }

    /**
     * Переключает базовый хост и сбрасывает кэш Retrofit —
     * иначе запросы продолжат уходить на старый хост.
     */
    fun useBase(baseUrl: String) {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        if (apiBaseUrl != normalized) {
            RegionDiagnosticsLog.log(TAG, "api base switched: $apiBaseUrl -> $normalized")
            apiBaseUrl = normalized
            retrofitCache.clear()
        }
    }

    val cabinetApi: RuobrCabinetApi get() = retrofit(apiClient).create(RuobrCabinetApi::class.java)
    val timetableApi: RuobrTimetableApi get() = retrofit(apiClient).create(RuobrTimetableApi::class.java)
    val marksApi: RuobrMarksApi get() = retrofit(apiClient).create(RuobrMarksApi::class.java)
    val servicesApi: RuobrServicesApi get() = retrofit(apiClient).create(RuobrServicesApi::class.java)
    val schoolApi: RuobrSchoolApi get() = retrofit(apiClient).create(RuobrSchoolApi::class.java)
    val authApi: RuobrAuthApi get() = retrofit(authClient).create(RuobrAuthApi::class.java)

    /**
     * Вызов с одной повторной попыткой после обновления токена.
     *
     * Поведение при 401:
     *  1. если сессия ещё не инициализирована ([sessionReady] == false) —
     *     просто логируем и возвращаем ответ: UI не должен выкидывать пользователя
     *     на экран входа, пока идёт первичный обмен cookie → JWT;
     *  2. иначе пробуем продлить токен и повторить запрос;
     *  3. только если и повтор дал 401 — уведомляем UI **один раз**
     *     (счётчик сбрасывается при любом успешном ответе).
     */
    suspend fun <T> withAuthRetry(
        refresh: suspend () -> String?,
        call: suspend () -> Response<T>
    ): Response<T> {
        var response = call()
        if (response.isSuccessful) {
            unauthorizedCounter.set(0)
            lastUnauthorizedAt = 0L
            if (!sessionReady) {
                sessionReady = true
                RegionDiagnosticsLog.log(TAG, "session marked ready after first 2xx")
            }
            return response
        }
        if (response.code() != 401) return response

        if (!sessionReady || bootstrapInProgress) {
            RegionDiagnosticsLog.log(
                TAG_AUTH,
                "401 ignored: session not ready yet (ready=$sessionReady, bootstrap=$bootstrapInProgress)"
            )
            return response
        }

        val newToken = runCatching { refresh() }.getOrNull()
        if (!newToken.isNullOrBlank()) {
            response = call()
            if (response.isSuccessful) {
                unauthorizedCounter.set(0)
                return response
            }
        }
        if (response.code() == 401) {
            val now = System.currentTimeMillis()
            if (now - lastUnauthorizedAt < 15_000L) {
                RegionDiagnosticsLog.log(
                    TAG_AUTH,
                    "401 after refresh suppressed by 15s guard (${now - lastUnauthorizedAt}ms since last event)"
                )
                return response
            }
            lastUnauthorizedAt = now
            val count = unauthorizedCounter.incrementAndGet()
            RegionDiagnosticsLog.log(
                TAG_AUTH,
                "401 after refresh (attempt=$count) -> unauthorized event"
            )
            onUnauthorized?.invoke()
        }
        return response
    }

    /** Текст ошибки из тела ответа ruobr (`{"errors":[...]}`). */
    fun errorMessage(response: Response<*>): String {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty()
        val parsed = RuobrJson.parse(raw)
        val fromArray = RuobrJson.array(parsed).mapNotNull { it.takeIf { e -> e.isJsonPrimitive }?.asString }
        if (fromArray.isNotEmpty()) return fromArray.joinToString("; ")
        val obj = RuobrJson.obj(parsed)
        RuobrJson.str(obj, "error", "detail", "message")?.let { return it }
        return if (raw.isBlank()) "HTTP ${response.code()}" else raw.take(200)
    }
}
