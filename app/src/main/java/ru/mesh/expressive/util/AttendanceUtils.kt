package ru.mesh.expressive.util

import ru.mesh.expressive.data.model.SchoolVisitRecord

/**
 * Группирует проходы по дню, сохраняя все посещения и порядок, в котором их
 * вернул API.
 *
 * За день может быть несколько входов/выходов (например, ребёнок уходил и
 * возвращался), поэтому нельзя оставлять только последний проход.
 */
internal fun groupVisitsByDate(
    visits: List<SchoolVisitRecord>
): Map<String, List<SchoolVisitRecord>> =
    visits
        .filter { it.rawDate.isNotBlank() }
        .groupBy { it.rawDate }