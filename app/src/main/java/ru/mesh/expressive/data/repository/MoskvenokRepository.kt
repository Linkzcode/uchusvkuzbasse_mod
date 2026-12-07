package ru.mesh.expressive.data.repository

import android.content.Context
import android.provider.Settings
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.mesh.expressive.data.local.CookieJarStore
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.MeshNetworkClient
import ru.mesh.expressive.data.remote.MoskvenokApi
import ru.mesh.expressive.data.remote.MoskvenokDocumentResponse
import ru.mesh.expressive.data.remote.MoskvenokObjectsResponse
import ru.mesh.expressive.data.remote.MoskvenokSettings

data class MoskvenokSnapshot(
    val enabled: Boolean = false,
    val processing: Boolean = false,
    val docName: String = "Москвёнок",
    val fields: List<Pair<String, String>> = emptyList(),
    val barcodePayload: String? = null,
    val validTimeMs: Long = 0L
)

data class MoskvenokUiState(
    val snapshot: MoskvenokSnapshot = MoskvenokSnapshot(),
    val isLoading: Boolean = false,
    val isEnabling: Boolean = false,
    val isRefreshingQr: Boolean = false,
    val error: String? = null
)

class MoskvenokException(
    message: String,
    val requiresRelogin: Boolean = false
) : Exception(message)

/**
 * Загрузка карты «Москвёнок» и включение сервиса без потери остальных
 * подключённых документов.
 *
 * Включение в официальном приложении — это не POST только с id Москвёнка:
 * сначала читается полный список `profile`/`favorites`, затем в него
 * добавляется нужный документ и настройки сохраняются целиком.
 */
class MoskvenokRepository(
    context: Context,
    private val sessionManager: SessionManager
) {

    private val appContext = context.applicationContext
    private val gson = Gson()

    private val api by lazy {
        MoskvenokApi.service(MeshNetworkClient.noRedirectOkHttpClient)
    }

    private val deviceId: String by lazy {
        runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.uppercase()
            ?: "unknown"
    }

    private data class ApiResult<T>(val code: Int, val body: T?)

    suspend fun load(forceRefresh: Boolean = false): MoskvenokSnapshot = withContext(Dispatchers.IO) {
        withSessionRetry { session ->
            var objectsResult = fetchObjects(session, forceRefresh)
            var attempts = 0
            while (objectsResult.isProcessing() && attempts < OBJECT_POLL_ATTEMPTS) {
                delay(POLL_DELAY_MS)
                attempts++
                objectsResult = fetchObjects(session, forceRefresh = false)
            }
            if (objectsResult.isProcessing()) {
                return@withSessionRetry MoskvenokSnapshot(processing = true)
            }

            val objects = objectsResult.body
                ?: throw MoskvenokException("Сервер не вернул список сервисов.")
            if (!MoskvenokApi.isEnabled(objects)) {
                return@withSessionRetry MoskvenokSnapshot(enabled = false)
            }

            val docId = MoskvenokApi.meshDocId(
                response = objects,
                studentUuid = sessionManager.cachedProfile?.contingentGuid
            ) ?: return@withSessionRetry MoskvenokSnapshot(enabled = true)

            var documentResult = fetchDocument(session, docId, forceRefresh)
            attempts = 0
            while (
                (documentResult.isProcessing() || MoskvenokApi.barcodePayload(documentResult.body) == null) &&
                attempts < DOCUMENT_POLL_ATTEMPTS
            ) {
                delay(POLL_DELAY_MS)
                attempts++
                val refresh = !documentResult.isProcessing()
                documentResult = fetchDocument(session, docId, refresh)
            }

            val document = documentResult.body
            if (documentResult.isProcessing()) {
                return@withSessionRetry MoskvenokSnapshot(enabled = true, processing = true)
            }
            if (document == null) {
                throw MoskvenokException("Сервер не вернул документ «Москвёнок».")
            }
            snapshotFrom(document)
        }
    }

    suspend fun enable(): MoskvenokSnapshot = withContext(Dispatchers.IO) {
        withSessionRetry { session ->
            val current = fetchSettings(session)
            if (!MoskvenokApi.canMergeSettings(current)) {
                throw MoskvenokException(
                    "Сервер вернул пустые настройки сервисов. " +
                        "Включение отменено, чтобы не отключить остальные сервисы."
                )
            }
            val merged = MoskvenokApi.withDocEnabled(current)
            saveSettings(session, merged)
        }

        for (index in 0 until ENABLE_POLL_ATTEMPTS) {
            if (index > 0) delay(POLL_DELAY_MS)
            val snapshot = load(forceRefresh = index == 0)
            if (snapshot.enabled || snapshot.processing) return@withContext snapshot
        }
        val last = load(forceRefresh = true)
        if (last.enabled) last else MoskvenokSnapshot(enabled = true, processing = true)
    }

    private fun snapshotFrom(document: MoskvenokDocumentResponse): MoskvenokSnapshot =
        MoskvenokSnapshot(
            enabled = true,
            docName = document.docName?.trim().orEmpty().ifBlank { "Москвёнок" },
            fields = MoskvenokApi.currentFields(document),
            barcodePayload = MoskvenokApi.barcodePayload(document),
            validTimeMs = MoskvenokApi.validTimeMs(document)
        )

    private suspend fun <T> withSessionRetry(block: suspend (String) -> T): T {
        val firstSession = ensureSession()
        return try {
            block(firstSession)
        } catch (error: MoskvenokException) {
            if (!error.requiresRelogin) throw error
            sessionManager.mosIdSession = null
            block(ensureSession(forceNew = true))
        }
    }

    private suspend fun ensureSession(forceNew: Boolean = false): String {
        if (!forceNew) {
            sessionManager.mosIdSession
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }

        val jar = CookieJarStore.collect(appContext, sessionManager)
        if (jar.isEmpty()) {
            throw MoskvenokException(
                "Нет cookie-сессии МЭШ. Войдите через QR или вставьте cookie.",
                requiresRelogin = true
            )
        }

        val result = MoskvenokApi.obtainSession(
            jar = jar,
            device = deviceId,
            client = MeshNetworkClient.noRedirectOkHttpClient
        ) ?: throw MoskvenokException(
            "Не удалось получить сессию id.mos.ru. Войдите заново.",
            requiresRelogin = true
        )

        sessionManager.mosIdSession = result.sessionId
        if (result.cookies.isNotEmpty()) {
            sessionManager.authCookies = gson.toJson(result.cookies)
        }
        return result.sessionId
    }

    private suspend fun fetchObjects(session: String, forceRefresh: Boolean): ApiResult<MoskvenokObjectsResponse> {
        val response = api.objects(MoskvenokApi.headers(session, deviceId, forceRefresh))
        ensureAuthorized(response.code())
        if (!response.isSuccessful) {
            throw MoskvenokException("Не удалось загрузить сервисы (HTTP ${response.code()}).")
        }
        return ApiResult(response.code(), response.body())
    }

    private suspend fun fetchDocument(
        session: String,
        docId: String,
        forceRefresh: Boolean
    ): ApiResult<MoskvenokDocumentResponse> {
        val response = api.document(
            url = MoskvenokApi.documentUrl(docId),
            headers = MoskvenokApi.headers(session, deviceId, forceRefresh)
        )
        ensureAuthorized(response.code())
        if (!response.isSuccessful) {
            throw MoskvenokException("Не удалось загрузить документ (HTTP ${response.code()}).")
        }
        return ApiResult(response.code(), response.body())
    }

    private suspend fun fetchSettings(session: String): MoskvenokSettings {
        val response = api.settings(MoskvenokApi.headers(session, deviceId))
        ensureAuthorized(response.code())
        if (!response.isSuccessful) {
            throw MoskvenokException("Не удалось получить настройки сервисов (HTTP ${response.code()}).")
        }
        return response.body()
            ?: throw MoskvenokException("Сервер не вернул настройки сервисов.")
    }

    private suspend fun saveSettings(session: String, settings: MoskvenokSettings) {
        val response = api.saveSettings(MoskvenokApi.headers(session, deviceId), settings)
        ensureAuthorized(response.code())
        // 3xx для settings/docs официальное приложение тоже считает успехом.
        if (response.code() !in 200..399) {
            throw MoskvenokException("Не удалось сохранить настройки сервисов (HTTP ${response.code()}).")
        }
    }

    private fun ensureAuthorized(code: Int) {
        if (code == 401 || code == 403) {
            throw MoskvenokException("Сессия id.mos.ru истекла.", requiresRelogin = true)
        }
    }

    private fun ApiResult<*>.isProcessing(): Boolean =
        code == 202 || MoskvenokApi.isProcessing(body as? MoskvenokObjectsResponse) ||
            MoskvenokApi.isProcessing(body as? MoskvenokDocumentResponse)

    private companion object {
        const val POLL_DELAY_MS = 1_500L
        const val OBJECT_POLL_ATTEMPTS = 8
        const val DOCUMENT_POLL_ATTEMPTS = 8
        const val ENABLE_POLL_ATTEMPTS = 5
    }
}
