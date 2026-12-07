package ru.mesh.expressive.data.model

/**
 * Доменные модели разделов «Учусь в Кузбассе», которых раньше не было в клиенте:
 * достижения, задолженности, почта, активность и расширенная успеваемость.
 *
 * Формы ответов (проверены запросами с Bearer):
 *  - `/ba/achievements/?child=`  → `data.do_direction[]`, `data.project_list`, `data.gto_id`;
 *  - `/ba/studies/arrears/?child=` → `data[]` (`topic`, `due_date`, `date`, `question_type`, `subject`);
 *  - `/ba/mail/?child=`          → `messages[]` (`author`, `subject`, `last_msg_text`, `post_date`, `read`, `type_id`);
 *  - `/ba/activity/?child=`      → `events[]` (`tag`, `date`, `text`, `subject`, `mark`), `has_more`, `page`;
 *  - `/ba/period_summary/?child=` → `data.overview`, `data.top_subjects`, `data.marks_distribution`,
 *    `data.dynamics`, `data.recommendations`, `data.strengths`, `data.weaknesses`.
 */

/** Направление дополнительного образования в достижениях. */
data class AchievementDirection(
    /** `direction_str` — название направления. */
    val title: String = "",
    /** `percent` — прогресс 0..100. */
    val percent: Int = 0,
    /** `cnt` — сколько активностей/достижений в направлении. */
    val count: Int = 0
)

/** Проект из `data.project_list`. Набор полей в разных школах отличается. */
data class AchievementProject(
    val title: String = "",
    val status: String? = null,
    val detail: String? = null
)

/** Ответ `/ba/achievements/`. */
data class AchievementsInfo(
    val directions: List<AchievementDirection> = emptyList(),
    val projects: List<AchievementProject> = emptyList(),
    /** `data.gto_id` — id комплекса ГТО, если ребёнок зарегистрирован. */
    val gtoId: Int? = null,
    val gtoLabel: String? = null
) {
    val isEmpty: Boolean
        get() = directions.isEmpty() && projects.isEmpty() && gtoId == null
}

/** Задолженность по предмету из `/ba/studies/arrears/`. */
data class ArrearItem(
    val subject: String = "",
    val topic: String = "",
    /** `due_date` — срок сдачи. */
    val dueDate: String? = null,
    /** `date` — дата возникновения/урока. */
    val date: String? = null,
    /** `question_type` — тип задания (тест, задача, сочинение…). */
    val questionType: String? = null,
    val id: Long? = null
)

/** Письмо из `/ba/mail/`. */
data class MailMessageItem(
    val id: Long? = null,
    val author: String = "",
    val subject: String = "",
    /** `last_msg_text` — превью последнего сообщения. */
    val preview: String = "",
    /** `post_date` — дата в формате сервера. */
    val postDate: String? = null,
    val isRead: Boolean = false,
    /** `type_id` — тип сообщения (системное, от учителя, чат). */
    val typeId: Int? = null
)

/** Событие из `/ba/activity/`. */
data class ActivityEventItem(
    val id: Long? = null,
    /** `tag` — тип события (оценка, задание, замечание…). */
    val tag: String = "",
    val date: String? = null,
    val text: String = "",
    val subject: String? = null,
    /** `mark` — оценка, если событие про оценку. */
    val mark: String? = null
)

/** Постраничная лента активности. */
data class ActivityFeed(
    val events: List<ActivityEventItem> = emptyList(),
    val hasMore: Boolean = false,
    val page: Int = 1
)

/** Точка динамики среднего балла по периодам. */
data class DynamicsPoint(
    val label: String = "",
    val value: Double = 0.0
)

/** Предмет из `top_subjects` / `strengths` / `weaknesses`. */
data class SubjectHighlight(
    val subject: String = "",
    val value: Double? = null,
    val note: String? = null
)

/**
 * Расширение `/ba/period_summary/`, которого не было в клиенте:
 * динамика, рекомендации, сильные и слабые стороны.
 */
data class PerformanceExtras(
    val dynamics: List<DynamicsPoint> = emptyList(),
    val recommendations: List<String> = emptyList(),
    val strengths: List<SubjectHighlight> = emptyList(),
    val weaknesses: List<SubjectHighlight> = emptyList(),
    val topSubjects: List<SubjectHighlight> = emptyList(),
    /** `data.overview.arrears_count` — сколько задолженностей видит сервер. */
    val arrearsCount: Int? = null
) {
    val isEmpty: Boolean
        get() = dynamics.isEmpty() &&
            recommendations.isEmpty() &&
            strengths.isEmpty() &&
            weaknesses.isEmpty() &&
            topSubjects.isEmpty() &&
            arrearsCount == null
}
