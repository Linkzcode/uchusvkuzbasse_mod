package ru.mesh.expressive.data.remote.ruobr

import android.util.Base64
import org.bouncycastle.crypto.digests.GOST3411_2012_256Digest

/**
 * ГОСТ Р 34.11-2012 «Стрибог-256».
 *
 * В оригинальном Flutter-клиенте (`package:uchusvkuzbasse_new`) это
 * `app/esia_services/gost_hash_service.dart` → `computeStreebog256Base64Url`
 * поверх `utils/streebog256.dart`. Именно этот хеш уходит в `code_challenge`
 * при входе через ЕСИА, поэтому SHA-256 здесь не подходит.
 *
 * Реализация — на BouncyCastle (`bcprov-jdk18on`), в Android штатного
 * провайдера с ГОСТ 2012 нет.
 */
object Streebog256 {

    private const val URL_SAFE_FLAGS = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

    /** 32 байта хеша ГОСТ Р 34.11-2012 (256 бит). */
    fun digest(data: ByteArray): ByteArray {
        val d = GOST3411_2012_256Digest()
        d.update(data, 0, data.size)
        val out = ByteArray(d.digestSize)
        d.doFinal(out, 0)
        return out
    }

    fun digest(text: String): ByteArray = digest(text.toByteArray(Charsets.UTF_8))

    /** Base64URL без паддинга — формат `code_challenge` по RFC 7636. */
    fun base64Url(data: ByteArray): String = Base64.encodeToString(data, URL_SAFE_FLAGS)

    /**
     * `code_challenge = BASE64URL-БЕЗ-ПАДДИНГА(STREEBOG-256(code_verifier))`.
     * Аналог `computeStreebog256Base64Url` из дампа.
     */
    fun computeStreebog256Base64Url(codeVerifier: String): String =
        base64Url(digest(codeVerifier.toByteArray(Charsets.US_ASCII)))

    /** Шестнадцатеричное представление — только для логов и тестов. */
    fun hex(data: ByteArray): String {
        val sb = StringBuilder(data.size * 2)
        for (b in data) {
            val v = b.toInt() and 0xFF
            if (v < 0x10) sb.append('0')
            sb.append(Integer.toHexString(v))
        }
        return sb.toString()
    }
}
