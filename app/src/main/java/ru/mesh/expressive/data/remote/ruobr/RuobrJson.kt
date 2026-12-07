package ru.mesh.expressive.data.remote.ruobr

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Толерантный доступ к JSON ruobr.
 *
 * Зачем: сервер отдаёт один и тот же ресурс то массивом, то объектом-обёрткой
 * (`{"data": [...]}`, `{"results": [...]}`), а имена полей в разных школах
 * отличаются (`child_name` / `fio`, `int_mark` / `mark`). Поэтому разбор идёт
 * по списку ключей-синонимов, а не строго через `@SerializedName`.
 */
object RuobrJson {

    val EMPTY: JsonElement = JsonObject()

    fun parse(raw: String?): JsonElement? {
        if (raw.isNullOrBlank()) return null
        return runCatching { JsonParser.parseString(raw) }.getOrNull()
    }

    fun obj(el: JsonElement?): JsonObject? = el?.takeIf { it.isJsonObject }?.asJsonObject

    /** Массив из элемента: сам массив, либо первый массив внутри объекта. */
    fun array(el: JsonElement?): List<JsonElement> {
        if (el == null || el.isJsonNull) return emptyList()
        if (el.isJsonArray) return el.asJsonArray.toList()
        val o = obj(el) ?: return emptyList()
        val preferred = listOf(
            "data", "results", "items", "list", "rows", "records", "accounts", "children",
            "lessons", "days", "marks", "periods", "subjects", "history", "operations",
            "payments", "dishes", "journal", "attendance", "timetable"
        )
        for (key in preferred) {
            val v = o.get(key)
            if (v != null && v.isJsonArray) return v.asJsonArray.toList()
        }
        // Вложенная обёртка: {"data": {"marks": [...]}} / {"result": {...}}.
        for (key in listOf("data", "result", "results", "payload")) {
            val v = o.get(key) ?: continue
            if (v.isJsonObject) {
                val nested = array(v)
                if (nested.isNotEmpty()) return nested
            }
        }
        // Любой первый массив в объекте.
        for ((_, v) in o.entrySet()) {
            if (v != null && v.isJsonArray) return v.asJsonArray.toList()
        }
        return emptyList()
    }

    /** Разворачивает обёртку: `{"data": {...}}` → `{...}`. */
    fun unwrap(el: JsonElement?, vararg keys: String): JsonObject? {
        val o = obj(el) ?: return null
        for (key in keys) {
            val v = o.get(key)
            if (v != null && v.isJsonObject) return v.asJsonObject
        }
        return o
    }

    fun str(o: JsonObject?, vararg keys: String): String? {
        if (o == null) return null
        for (key in keys) {
            val v = o.get(key) ?: continue
            if (v.isJsonNull) continue
            if (v.isJsonPrimitive) {
                val s = v.asString
                if (s.isNotBlank()) return s
            }
        }
        return null
    }

    fun strOrNull(o: JsonObject?, vararg keys: String): String? = str(o, *keys)

    fun int(o: JsonObject?, vararg keys: String): Int? {
        val raw = str(o, *keys) ?: return null
        return raw.trim().toIntOrNull()
            ?: raw.trim().toDoubleOrNull()?.toInt()
    }

    fun long(o: JsonObject?, vararg keys: String): Long? {
        val raw = str(o, *keys) ?: return null
        return raw.trim().toLongOrNull()
            ?: raw.trim().toDoubleOrNull()?.toLong()
    }

    fun double(o: JsonObject?, vararg keys: String): Double? {
        val raw = str(o, *keys) ?: return null
        return raw.trim().replace(',', '.').toDoubleOrNull()
    }

    fun bool(o: JsonObject?, vararg keys: String): Boolean? {
        if (o == null) return null
        for (key in keys) {
            val v = o.get(key) ?: continue
            if (v.isJsonNull) continue
            if (v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isBoolean) return p.asBoolean
                val s = p.asString.trim().lowercase()
                if (s == "true" || s == "1" || s == "yes" || s == "y") return true
                if (s == "false" || s == "0" || s == "no" || s == "n") return false
            }
        }
        return null
    }

    /** Первый непустой объект из массива, подходящий под фильтр. */
    fun firstMatch(el: JsonElement?, predicate: (JsonObject) -> Boolean): JsonObject? =
        array(el).mapNotNull { obj(it) }.firstOrNull(predicate)

    fun asArrayOrNull(el: JsonElement?): JsonArray? =
        el?.takeIf { it.isJsonArray }?.asJsonArray
}
