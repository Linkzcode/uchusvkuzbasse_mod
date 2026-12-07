package ru.mesh.expressive.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.Url
import java.net.URI

data class MoskvenokSettings(
    @SerializedName("profile") val profile: List<Int>? = null,
    @SerializedName("favorites") val favorites: List<Int>? = null
)

data class MoskvenokObjectsResponse(
    @SerializedName("groups") val groups: List<MoskvenokGroup>? = null,
    @SerializedName("refresh") val refresh: Int? = null,
    @SerializedName("message") val message: String? = null
)

data class MoskvenokGroup(
    @SerializedName("title") val title: String? = null,
    @SerializedName("items") val items: List<MoskvenokItem>? = null
)

data class MoskvenokItem(
    @SerializedName("type") val type: String? = null,
    @SerializedName("id") val id: String? = null
)

data class MoskvenokDocumentResponse(
    @SerializedName("doc_name") val docName: String? = null,
    @SerializedName("barcode_payload") val barcodePayload: String? = null,
    @SerializedName("barcode_valid_time") val barcodeValidTime: Long? = null,
    @SerializedName("fields") val fields: List<MoskvenokField>? = null,
    @SerializedName("refresh") val refresh: Int? = null,
    @SerializedName("message") val message: String? = null
)

data class MoskvenokField(
    @SerializedName("type") val type: String? = null,
    @SerializedName("label") val label: String? = null,
    @SerializedName("value") val value: String? = null
)

/**
 * REST-контракт id.mos.ru для карты «Москвёнок».
 *
 * Авторизация здесь не OAuth-токен, а заголовки x-sessionid/x-deviceid.
 * Сессия получается отдельно в [MoskvenokApi.obtainSession] по cookie МЭШ.
 */
interface MoskvenokApiService {
    @GET("api/v3/edm/mp/objects")
    suspend fun objects(@HeaderMap headers: Map<String, String>): Response<MoskvenokObjectsResponse>

    @GET("api/v3/edm/mp/settings/docs")
    suspend fun settings(@HeaderMap headers: Map<String, String>): Response<MoskvenokSettings>

    @POST("api/v3/edm/mp/settings/docs")
    suspend fun saveSettings(
        @HeaderMap headers: Map<String, String>,
        @Body body: MoskvenokSettings
    ): Response<JsonElement>

    @GET
    suspend fun document(
        @Url url: String,
        @HeaderMap headers: Map<String, String>
    ): Response<MoskvenokDocumentResponse>
}

object MoskvenokApi {

    const val BASE = "https://id.mos.ru"
    const val MOSKVENOK_DOC_ID = 22
    private const val PLATFORM = "android"
    private const val CALLBACK_MARK = "/api/v1/edm/auth/login_callback/"

    private const val API_UA = "mosdoc/2.17.0-store.3005 (Android; ONEPLUS CPH2719; 16)"
    private const val OAUTH_UA =
        "Mozilla/5.0 (X11; Linux x86_64; rv:160.0) Gecko/20100101 Firefox/160.0"

    private val EPHEMERAL = setOf("fm", "origin", "oauth_az", "css", "forLinking")
    private val MOSID_LINK = Regex("mosid://[^\"'\\s<>]+")
    private val SESSION_ID_PARAM = Regex("[?&]session_id=([^&\"'\\s<>]+)")
    private val UUID_FORMAT =
        Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

    data class SessionResult(
        val sessionId: String,
        val cookies: Map<String, String>
    )

    fun service(client: OkHttpClient): MoskvenokApiService =
        Retrofit.Builder()
            .baseUrl("$BASE/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MoskvenokApiService::class.java)

    fun headers(session: String, device: String, forceRefresh: Boolean = false): Map<String, String> =
        buildMap {
            put("User-Agent", API_UA)
            put("Accept", "application/json")
            put("Content-Type", "application/json")
            put("x-sessionid", session)
            put("x-deviceid", device)
            if (forceRefresh) put("x-force-refresh", "true")
        }

    fun documentUrl(docId: String): String =
        "$BASE/api/v3/edm/mp/documents/$docId?type=mesh"

    /**
     * Возвращает полные настройки сервисов с добавленным [docId].
     *
     * Официальное приложение не отправляет список только из одного документа:
     * POST /settings/docs заменяет настройки целиком. Поэтому перед сохранением
     * нужно сохранить все уже подключённые сервисы из GET /settings/docs.
     */
    /**
     * Защита от разрушительного POST: если сервер не вернул ни одного списка,
     * это не «пустые настройки», а ошибка ответа. Сохранять в таком случае
     * только `{profile:[22],favorites:[22]}` нельзя.
     */
    fun canMergeSettings(settings: MoskvenokSettings?): Boolean =
        settings != null && (settings.profile != null || settings.favorites != null)

    fun withDocEnabled(
        settings: MoskvenokSettings,
        docId: Int = MOSKVENOK_DOC_ID
    ): MoskvenokSettings {
        val profile = settings.profile.orEmpty()
        val favorites = settings.favorites.orEmpty()
        return MoskvenokSettings(
            profile = if (docId in profile) profile else profile + docId,
            favorites = if (docId in favorites) favorites else favorites + docId
        )
    }

    fun isDocEnabled(settings: MoskvenokSettings?, docId: Int = MOSKVENOK_DOC_ID): Boolean =
        settings?.profile.orEmpty().contains(docId)

    fun isEnabled(response: MoskvenokObjectsResponse?): Boolean =
        response?.groups.orEmpty().any { group ->
            group.title == "Москвёнок" ||
                group.items.orEmpty().any { it.type == "mesh" }
        }

    fun isProcessing(response: MoskvenokObjectsResponse?): Boolean =
        response?.refresh?.let { it != 0 } == true && response.message != null

    fun isProcessing(response: MoskvenokDocumentResponse?): Boolean =
        response?.refresh?.let { it != 0 } == true && response.message != null

    fun barcodePayload(document: MoskvenokDocumentResponse?): String? =
        document?.barcodePayload
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    fun validTimeMs(document: MoskvenokDocumentResponse?): Long =
        document?.barcodeValidTime?.takeIf { it > 0L } ?: 0L

    fun currentFields(document: MoskvenokDocumentResponse?): List<Pair<String, String>> =
        document?.fields.orEmpty()
            .filter { it.type == "docname" }
            .map { field ->
                field.label.orEmpty().trim() to field.value.orEmpty().trim()
            }
            .filter { (label, value) -> label.isNotBlank() || value.isNotBlank() }

    fun meshDocId(response: MoskvenokObjectsResponse?, studentUuid: String?): String? {
        val fromServer = response?.groups.orEmpty()
            .asSequence()
            .flatMap { it.items.orEmpty().asSequence() }
            .firstOrNull { it.type == "mesh" }
            ?.id
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (fromServer != null) return fromServer

        // Числовой id МЭШ не подходит: id.mos.ru адресует документы UUID.
        return studentUuid
            ?.trim()
            ?.takeIf { UUID_FORMAT.matches(it) }
            ?.let { "combined/mesh/${it}_mesh_bal" }
    }

    /**
     * Получает sessionid id.mos.ru по cookie-сессии МЭШ.
     *
     * Это протокольный OAuth/cookie-обмен: редиректы отключены, Location и
     * Set-Cookie разбираются вручную. JSON-API выше идёт через Retrofit.
     */
    suspend fun obtainSession(
        jar: Map<String, String>,
        device: String,
        client: OkHttpClient
    ): SessionResult? {
        val cookies = LinkedHashMap(jar).apply { keys.removeAll(EPHEMERAL) }
        val htmlAccept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

        val start = http(
            client = client,
            url = "$BASE/api/v3/edm/auth/login/$device/$PLATFORM",
            cookies = cookies,
            accept = htmlAccept
        ) ?: return null
        if (start.code != 302) return null
        val location = start.location ?: return null
        storeCookies(start, cookies)
        start.cookies["sessionid"]?.takeIf { it.isNotBlank() }?.let { cookies["sessionid"] = it }

        var url = stripParam(location, "prompt")
        var callbackHtml: String? = null
        for (hop in 0 until 15) {
            val response = http(
                client = client,
                url = url,
                cookies = cookies,
                accept = htmlAccept
            ) ?: return null
            storeCookies(response, cookies)
            val next = response.location
            if (response.code in 300..399 && next != null) {
                val target = resolve(url, next)
                if (target.contains(CALLBACK_MARK)) {
                    val callback = http(
                        client = client,
                        url = target,
                        cookies = cookies,
                        accept = htmlAccept
                    ) ?: return null
                    storeCookies(callback, cookies)
                    callbackHtml = callback.body
                    break
                }
                url = target
            } else {
                break
            }
        }

        val html = callbackHtml ?: return null
        val sessionId = sessionFromMosid(html)
            ?: cookies["sessionid"]?.takeIf { it.isNotBlank() }
            ?: return null
        return SessionResult(sessionId, cookies)
    }

    internal fun sessionFromMosid(html: String): String? =
        MOSID_LINK.find(html)?.value?.let { link ->
            SESSION_ID_PARAM.find(link)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        }

    internal fun stripParam(url: String, name: String): String {
        return try {
            val uri = URI(url)
            val query = uri.query ?: return url
            val parts = query.split('&')
            val kept = parts.filterNot { it.startsWith("$name=") }
            if (kept.size == parts.size) {
                url
            } else {
                URI(
                    uri.scheme,
                    uri.authority,
                    uri.path,
                    kept.joinToString("&").ifBlank { null },
                    uri.fragment
                ).toString()
            }
        } catch (_: Exception) {
            url
        }
    }

    private data class HttpResult(
        val code: Int,
        val location: String?,
        val cookies: Map<String, String>,
        val body: String
    )

    private fun http(
        client: OkHttpClient,
        url: String,
        cookies: Map<String, String>,
        accept: String
    ): HttpResult? = runCatching {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", OAUTH_UA)
            .header("Accept", accept)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            .header("Referer", "$BASE/")
        if (cookies.isNotEmpty()) {
            builder.header(
                "Cookie",
                cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            )
        }
        client.newCall(builder.build()).execute().use { response ->
            val setCookies = response.headers("Set-Cookie")
                .mapNotNull { parseSetCookie(it) }
                .toMap()
            HttpResult(
                code = response.code,
                location = response.header("Location"),
                cookies = setCookies,
                body = response.body?.string().orEmpty()
            )
        }
    }.getOrNull()

    private fun storeCookies(result: HttpResult, cookies: MutableMap<String, String>) {
        cookies.putAll(result.cookies)
    }

    private fun parseSetCookie(raw: String): Pair<String, String>? {
        val pair = raw.substringBefore(';').trim()
        val separator = pair.indexOf('=')
        if (separator <= 0) return null
        val name = pair.substring(0, separator).trim()
        val value = pair.substring(separator + 1).trim()
        return if (name.isBlank() || value.isBlank()) null else name to value
    }

    private fun resolve(base: String, location: String): String =
        runCatching { URI(base).resolve(location).toString() }.getOrDefault(location)

    internal fun parseJson(raw: String?): JsonElement? =
        runCatching { raw?.let { JsonParser.parseString(it) } }.getOrNull()
}
