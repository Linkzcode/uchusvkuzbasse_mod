package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.AcademicClassRankItem
import ru.mesh.expressive.data.model.ClassmateItem
import ru.mesh.expressive.data.model.PerformanceExtras
import ru.mesh.expressive.data.model.RatingInfo
import ru.mesh.expressive.data.model.RatingSubjectPlace
import ru.mesh.expressive.data.model.StudentProfile
import ru.mesh.expressive.data.model.SubjectSummary
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.components.M3ConnectedButtonGroup
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.ui.viewmodel.RatingPeriodMode
import java.util.Locale

internal data class GroupedRankEntry(
    val rankPlace: Int,
    val averageMark: Double,
    val studentCount: Int,
    val containsMe: Boolean,
    val myStatus: String,
    val resolvedNames: List<String>,
    val widthFraction: Float,
    val customTitle: String? = null
)

private fun isMeRankItem(item: AcademicClassRankItem, profile: StudentProfile): Boolean =
    item.isCurrentUser ||
        (profile.contingentGuid.isNotBlank() && item.personId.equals(profile.contingentGuid, ignoreCase = true)) ||
        item.displayName.contains("(Вы)", ignoreCase = true) ||
        item.displayName.equals("Вы", ignoreCase = true)

private fun isPlaceholderRankName(name: String): Boolean {
    val trimmed = name.trim()
    if (trimmed.isBlank()) return true
    if (trimmed.equals("Одноклассник", ignoreCase = true) || trimmed.equals("Ученик", ignoreCase = true)) return true
    return Regex("^Ученик\\s+\\d+$", RegexOption.IGNORE_CASE).matches(trimmed)
}

internal fun buildDisplayRanks(
    ranks: List<AcademicClassRankItem>,
    profile: StudentProfile,
    fallbackClassRank: Int = 0
): Pair<List<GroupedRankEntry>, Boolean> {
    if (ranks.isEmpty()) return emptyList<GroupedRankEntry>() to false

    val hasDeanonymizedNames = ranks.any { !isMeRankItem(it, profile) && !isPlaceholderRankName(it.displayName) }
    if (!hasDeanonymizedNames) {
        return groupAndStackClassRanks(ranks, profile, fallbackClassRank) to true
    }

    val validMarks = ranks.map { it.averageMark }.filter { it > 0.0 }
    val maxMark = validMarks.maxOrNull() ?: 5.0
    val minMark = validMarks.minOrNull() ?: 2.0
    val hasAnyExplicitMe = ranks.any { isMeRankItem(it, profile) }
    var assignedFallbackMe = false

    val sorted = ranks.sortedWith(
        compareBy<AcademicClassRankItem> { if (it.rankPlace > 0) it.rankPlace else Int.MAX_VALUE }
            .thenByDescending { it.averageMark }
            .thenByDescending { isMeRankItem(it, profile) }
    )

    val entries = sorted.map { item ->
        val explicitMe = isMeRankItem(item, profile)
        val isMe = if (explicitMe) {
            true
        } else if (!hasAnyExplicitMe && !assignedFallbackMe && fallbackClassRank > 0 && item.rankPlace == fallbackClassRank) {
            assignedFallbackMe = true
            true
        } else {
            false
        }
        val avg = item.averageMark
        val widthFraction = if (avg > 0.0 && maxMark >= minMark) {
            (((avg - minMark) + 2.5) / ((maxMark - minMark) + 2.5)).toFloat().coerceIn(0.34f, 1f)
        } else {
            0.34f
        }
        val title = if (isMe) {
            val rawName = item.displayName.trim()
            when {
                rawName.isNotBlank() && !isPlaceholderRankName(rawName) ->
                    if (rawName.contains("(Вы)", ignoreCase = true) || rawName.equals("Вы", ignoreCase = true)) rawName else "$rawName (Вы)"
                profile.lastName.isNotBlank() || profile.firstName.isNotBlank() ->
                    "${profile.lastName} ${profile.firstName}".trim() + " (Вы)"
                else -> "Вы"
            }
        } else {
            item.displayName.trim().takeIf { !isPlaceholderRankName(it) } ?: "Одноклассник"
        }

        GroupedRankEntry(
            rankPlace = if (item.rankPlace > 0) item.rankPlace else 0,
            averageMark = avg,
            studentCount = 1,
            containsMe = isMe,
            myStatus = item.rankStatus,
            resolvedNames = listOf(title),
            widthFraction = widthFraction,
            customTitle = title
        )
    }

    return entries to false
}

internal fun groupAndStackClassRanks(
    ranks: List<AcademicClassRankItem>,
    profile: StudentProfile,
    fallbackClassRank: Int = 0
): List<GroupedRankEntry> {
    if (ranks.isEmpty()) return emptyList()

    val validMarks = ranks.map { it.averageMark }.filter { it > 0.0 }
    val maxMark = validMarks.maxOrNull() ?: 5.0
    val minMark = validMarks.minOrNull() ?: 2.0

    val hasAnyExplicitMe = ranks.any { isMeRankItem(it, profile) }

    // Группируем по rankPlace, сохраняя порядок мест
    val grouped = linkedMapOf<Int, MutableList<AcademicClassRankItem>>()
    ranks.forEach { item ->
        val key = if (item.rankPlace > 0) item.rankPlace else Int.MAX_VALUE
        grouped.getOrPut(key) { mutableListOf() }.add(item)
    }

    return grouped.entries.map { (placeKey, members) ->
        val meItem = members.firstOrNull { isMeRankItem(it, profile) }
        val containsMe = meItem != null ||
            (!hasAnyExplicitMe && fallbackClassRank > 0 && placeKey == fallbackClassRank)
        val avg = meItem?.averageMark?.takeIf { it > 0.0 }
            ?: members.maxOfOrNull { it.averageMark } ?: 0.0
        val widthFraction = if (avg > 0.0 && maxMark >= minMark) {
            (((avg - minMark) + 2.5) / ((maxMark - minMark) + 2.5)).toFloat().coerceIn(0.34f, 1f)
        } else {
            0.34f
        }

        GroupedRankEntry(
            rankPlace = if (placeKey == Int.MAX_VALUE) 0 else placeKey,
            averageMark = avg,
            studentCount = members.size,
            containsMe = containsMe,
            myStatus = meItem?.rankStatus ?: members.first().rankStatus,
            resolvedNames = emptyList(),
            widthFraction = widthFraction
        )
    }.sortedWith(
        compareBy<GroupedRankEntry> { if (it.rankPlace > 0) it.rankPlace else Int.MAX_VALUE }
            .thenByDescending { it.averageMark }
    )
}

private fun pluralizeStudents(count: Int): String {
    val mod100 = count % 100
    val mod10 = count % 10
    return when {
        mod100 in 11..14 -> "учеников"
        mod10 == 1 -> "ученик"
        mod10 in 2..4 -> "ученика"
        else -> "учеников"
    }
}

@Composable
fun RatingScreen(viewModel: MeshMainViewModel) {
    val rating by viewModel.ratingInfo.collectAsState()
    val academicRanks by viewModel.academicClassRanks.collectAsState()
    val semesterAcademicRanks by viewModel.semesterAcademicRanks.collectAsState()
    val classmates by viewModel.classmates.collectAsState()
    val profile by viewModel.studentProfile.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    val subjectSummaries by viewModel.subjectSummaries.collectAsState()
    val selectedRatingSubjectId by viewModel.selectedRatingSubjectId.collectAsState()
    val subjectAcademicRanks by viewModel.subjectAcademicRanks.collectAsState()
    val isSubjectRankLoading by viewModel.isSubjectRankLoading.collectAsState()
    val ratingPeriodMode by viewModel.ratingPeriodMode.collectAsState()
    val performanceExtras by viewModel.performanceExtras.collectAsState()

    LaunchedEffect(Unit) {
        if (academicRanks.isEmpty()) {
            viewModel.refreshData()
        }
    }

    RatingScreenContent(
        rating = rating,
        academicRanks = academicRanks,
        semesterAcademicRanks = semesterAcademicRanks,
        classmates = classmates,
        profile = profile,
        isRefreshing = isRefreshing,
        subjectSummaries = subjectSummaries,
        selectedRatingSubjectId = selectedRatingSubjectId,
        subjectAcademicRanks = subjectAcademicRanks,
        isSubjectRankLoading = isSubjectRankLoading,
        ratingPeriodMode = ratingPeriodMode,
        performanceExtras = performanceExtras,
        onRefresh = { viewModel.refreshData() },
        onSelectPeriodMode = { viewModel.selectRatingPeriodMode(it) },
        onSelectSubject = { viewModel.selectRatingSubject(it) }
    )
}

@Composable
internal fun RatingScreenContent(
    rating: RatingInfo,
    academicRanks: List<AcademicClassRankItem>,
    semesterAcademicRanks: List<AcademicClassRankItem>,
    classmates: List<ClassmateItem>,
    profile: StudentProfile,
    isRefreshing: Boolean,
    subjectSummaries: List<SubjectSummary>,
    selectedRatingSubjectId: Long?,
    subjectAcademicRanks: List<AcademicClassRankItem>,
    isSubjectRankLoading: Boolean,
    ratingPeriodMode: RatingPeriodMode,
    performanceExtras: PerformanceExtras = PerformanceExtras(),
    onRefresh: () -> Unit,
    onSelectPeriodMode: (RatingPeriodMode) -> Unit,
    onSelectSubject: (Long?) -> Unit
) {
    var showGpaInfoDialog by remember { mutableStateOf(false) }

    val rawRanks = remember(selectedRatingSubjectId, ratingPeriodMode, subjectAcademicRanks, semesterAcademicRanks, academicRanks) {
        when {
            selectedRatingSubjectId != null -> subjectAcademicRanks
            ratingPeriodMode == RatingPeriodMode.SEMESTER && semesterAcademicRanks.isNotEmpty() -> semesterAcademicRanks
            else -> academicRanks
        }
    }

    val currentRanks = remember(rawRanks, ratingPeriodMode) {
        if (ratingPeriodMode == RatingPeriodMode.MONTH) {
            rawRanks
                .filter { it.averageMark30 > 0.0 || it.rankPlace30 > 0 }
                .map { item ->
                    item.copy(
                        rankPlace = item.rankPlace30,
                        averageMark = item.averageMark30,
                        rankStatus = item.rankStatus30
                    )
                }
                .sortedWith(
                    compareBy<AcademicClassRankItem> {
                        if (it.rankPlace > 0) it.rankPlace else Int.MAX_VALUE
                    }.thenByDescending { it.averageMark }
                )
        } else {
            rawRanks
        }
    }

    val fallbackRank = if (selectedRatingSubjectId == null && ratingPeriodMode == RatingPeriodMode.YEAR) rating.classRank else 0
    val (groupedRanks, isGroupedByPlace) = remember(currentRanks, profile, fallbackRank) {
        buildDisplayRanks(currentRanks, profile, fallbackRank)
    }

    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 120.dp)
        ) {
            // 1. Hero Rating Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ExpressiveHeroShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    val myRankItem = currentRanks.find { it.isCurrentUser }
                    val effectiveClassRank = myRankItem?.rankPlace?.takeIf { it > 0 }
                        ?: if (selectedRatingSubjectId == null) rating.classRank else 0
                    val hasSubjectPlaces = selectedRatingSubjectId == null &&
                        rating.subjectPlaces.isNotEmpty()
                    val effectiveAvg = when (ratingPeriodMode) {
                        RatingPeriodMode.MONTH -> myRankItem?.averageMark?.takeIf { it > 0.0 }
                            ?: myRankItem?.averageMark30?.takeIf { it > 0.0 } ?: 0.0
                        else -> myRankItem?.averageMark?.takeIf { it > 0.0 }
                            ?: (rating.score / 20.0).takeIf { it > 0.0 }
                            ?: rating.averageMark.takeIf { it > 0.0 }
                            ?: 0.0
                    }
                    val effectiveRankChange = if (myRankItem != null) {
                        if (myRankItem.rankStatus.equals("up", ignoreCase = true)) 1
                        else if (myRankItem.rankStatus.equals("down", ignoreCase = true)) -1
                        else 0
                    } else {
                        if (selectedRatingSubjectId == null) rating.rankChange else 0
                    }
                    val totalRanked = currentRanks.size.takeIf { it > 0 }
                        ?: if (selectedRatingSubjectId == null) rating.totalInClass else 0

                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (selectedRatingSubjectId != null) {
                                        "Рейтинг по предмету • ${ratingPeriodMode.title}"
                                    } else if (hasSubjectPlaces) {
                                        "Рейтинг успеваемости • ${ratingPeriodMode.title}"
                                    } else {
                                        "Рейтинг учащегося • ${ratingPeriodMode.title}"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                                Text(
                                    text = when {
                                        effectiveClassRank > 0 -> "$effectiveClassRank место в классе"
                                        hasSubjectPlaces -> "Места по предметам"
                                        else -> "Нет данных о рейтинге"
                                    },
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = when {
                                        hasSubjectPlaces -> "Предметов: ${rating.subjectPlaces.size}"
                                        totalRanked > 0 ->
                                            "Всего в рейтинге: $totalRanked ${pluralizeStudents(totalRanked)}"
                                        else -> "Список класса недоступен"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(M3Cookie7Shape(7))
                                    .background(StarGold),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        if (effectiveClassRank > 0 || effectiveAvg > 0.0) {
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val avgMarkFormatted = if (effectiveAvg > 0.0) String.format(Locale.US, "%.2f", effectiveAvg) else "—"
                                Surface(
                                    shape = PillShape,
                                    color = ScoreGreenContainer,
                                    modifier = Modifier.clickable { showGpaInfoDialog = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Средний балл: $avgMarkFormatted",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = ScoreGreen
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = "О источнике данных",
                                            tint = ScoreGreen,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                Surface(
                                    shape = PillShape,
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    val statusText = when {
                                        effectiveRankChange > 0 -> "Динамика: ▲"
                                        effectiveRankChange < 0 -> "Динамика: ▼"
                                        else -> "Динамика: —"
                                    }
                                    val statusColor = when {
                                        effectiveRankChange > 0 -> ScoreGreen
                                        effectiveRankChange < 0 -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Text(
                                        text = statusText,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = statusColor
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 1.4. Сводка успеваемости из /ba/period_summary/
            if (
                rating.averageMark > 0.0 ||
                rating.averageMarkYear > 0.0 ||
                rating.marksCount > 0 ||
                rating.arrearsCount > 0 ||
                rating.marksDistribution.any { it > 0 }
            ) {
                item { PerformanceSummaryCard(rating) }
            }

            // 1.5. Rating Period Selector (Год / Полугодие / Месяц)
            item {
                M3ConnectedButtonGroup(
                    items = RatingPeriodMode.entries,
                    selectedItem = ratingPeriodMode,
                    onItemSelected = onSelectPeriodMode,
                    label = { it.title },
                    scrollable = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 2. Subject Filter Row
            if (subjectSummaries.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(
                            text = "Фильтр по предмету",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedRatingSubjectId == null,
                                    onClick = { onSelectSubject(null) },
                                    label = { Text("Все предметы") },
                                    shape = PillShape
                                )
                            }
                            // subjectId может быть 0 у нескольких предметов (старый кэш),
                            // поэтому ключ составной — иначе LazyRow падает с duplicate key.
                            items(
                                subjectSummaries,
                                key = { "${it.subjectId}_${it.subject}" }
                            ) { subj ->
                                FilterChip(
                                    selected = selectedRatingSubjectId == subj.subjectId,
                                    onClick = { onSelectSubject(subj.subjectId) },
                                    label = { Text(subj.subject) },
                                    shape = PillShape
                                )
                            }
                        }
                    }
                }
            }

            // 3. Stacked Leaderboard List (без аватарок, группировка по местам, пропорциональные полосы МЭШ)
            if (isSubjectRankLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(36.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp
                        )
                    }
                }
            } else if (groupedRanks.isEmpty()) {
                item {
                    if (selectedRatingSubjectId != null) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = ExpressiveCardShape,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Пока нет оценок",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "По выбранному предмету за этот период ещё не выставлено оценок ни одному ученику класса.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (isRefreshing) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(36.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp
                            )
                        }
                    } else if (selectedRatingSubjectId == null && rating.subjectPlaces.isNotEmpty()) {
                        SubjectPlacesCard(rating.subjectPlaces)
                    } else {
                        ExpressiveEmptyState(
                            title = "Рейтинг не сформирован",
                            subtitle = "Дневник ещё не рассчитал рейтинг успеваемости для вашего класса",
                            icon = Icons.Rounded.EmojiEvents
                        )
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val activeSubjName = subjectSummaries.find { it.subjectId == selectedRatingSubjectId }?.subject
                        Text(
                            text = if (activeSubjName != null) "Рейтинг: $activeSubjName" else "Места в классе",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = if (isGroupedByPlace) {
                                    "${currentRanks.size} ${pluralizeStudents(currentRanks.size)} • ${groupedRanks.size} мест"
                                } else {
                                    "${groupedRanks.size} ${pluralizeStudents(groupedRanks.size)}"
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // M3 Expressive Segmented List со стакнутыми местами и пропорциональными полосами
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        groupedRanks.forEachIndexed { index, entry ->
                            StackedRankBarRow(
                                entry = entry,
                                index = index,
                                totalCount = groupedRanks.size
                            )
                        }
                    }
                }
            }

            item { PerformanceExtrasSection(performanceExtras) }
        }
    }

    if (showGpaInfoDialog) {
        AlertDialog(
            onDismissRequest = { showGpaInfoDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = "Обновление данных",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Рейтинг и средний балл учащегося приходят из электронного дневника без локальных расчётов.\n\nПоказатели обновляются централизованно, как правило, один раз в сутки ночью. Свежие оценки, выставленные учителями в течение дня, учитываются сервером с задержкой.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showGpaInfoDialog = false },
                    shape = PillShape
                ) {
                    Text("Понятно")
                }
            },
            shape = ExpressiveCardShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
        )
    }
}

@Composable
private fun StackedRankBarRow(
    entry: GroupedRankEntry,
    index: Int,
    totalCount: Int
) {
    val isMe = entry.containsMe
    val rowShape = when {
        isMe -> RoundedCornerShape(24.dp)
        totalCount == 1 -> RoundedCornerShape(20.dp)
        index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
        index == totalCount - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        else -> RoundedCornerShape(6.dp)
    }

    val containerBg = if (isMe) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    val barFillColor = when {
        isMe -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        entry.rankPlace == 1 -> StarGold.copy(alpha = 0.16f)
        entry.rankPlace in 2..3 -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    }

    val badgeBg = when (entry.rankPlace) {
        1 -> StarGold
        2 -> Color(0xFF9EA7B3)
        3 -> Color(0xFFCD7F32)
        else -> if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeFg = when {
        entry.rankPlace in 1..3 -> Color.White
        isMe -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val primaryTextColor = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (isMe) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = rowShape,
        color = containerBg
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Пропорциональная полоса-бар рейтинга по формуле МЭШ (сдвинутая по ширине от балла)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(entry.widthFraction)
                    .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                    .background(barFillColor)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(if (entry.rankPlace in 1..3) CircleShape else RoundedCornerShape(10.dp))
                            .background(badgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (entry.rankPlace > 0) "${entry.rankPlace}" else "—",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        val headline = entry.customTitle ?: when {
                            entry.containsMe && entry.studentCount > 1 -> {
                                "Вы и ещё ${entry.studentCount - 1}"
                            }
                            entry.containsMe -> "Вы"
                            else -> "${entry.studentCount} ${pluralizeStudents(entry.studentCount)}"
                        }

                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isMe) FontWeight.Bold else FontWeight.SemiBold,
                            color = primaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (isMe) {
                            val statusIcon = when (entry.myStatus.lowercase()) {
                                "up" -> Icons.Rounded.ArrowUpward
                                "down" -> Icons.Rounded.ArrowDownward
                                else -> Icons.Rounded.Remove
                            }
                            val statusBg = when (entry.myStatus.lowercase()) {
                                "up" -> ScoreGreenContainer
                                "down" -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                            }
                            val statusColor = when (entry.myStatus.lowercase()) {
                                "up" -> ScoreGreen
                                "down" -> MaterialTheme.colorScheme.onErrorContainer
                                else -> secondaryTextColor
                            }
                            val statusText = when (entry.myStatus.lowercase()) {
                                "up" -> "Поднялись"
                                "down" -> "Опустились"
                                else -> "Без изменений"
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Surface(
                                shape = PillShape,
                                color = statusBg
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = statusIcon,
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = statusColor
                                    )
                                }
                            }
                        } else if (entry.studentCount > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = null,
                                    tint = secondaryTextColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Разделили место",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryTextColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = PillShape,
                    color = when {
                        entry.averageMark >= 4.5 -> ScoreGreenContainer
                        isMe -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ) {
                    val markFormatted = if (entry.averageMark > 0.0) {
                        String.format(Locale.US, "%.2f", entry.averageMark)
                    } else "—"
                    Text(
                        text = markFormatted,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            entry.averageMark >= 4.5 -> ScoreGreen
                            isMe -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

private fun previewSampleRanks(): List<AcademicClassRankItem> = listOf(
    AcademicClassRankItem(rankPlace = 1, averageMark = 4.78, rankStatus = "stable", isCurrentUser = false, personId = "1", displayName = "Ученик 1"),
    AcademicClassRankItem(rankPlace = 2, averageMark = 4.62, rankStatus = "stable", isCurrentUser = false, personId = "2", displayName = "Ученик 2"),
    AcademicClassRankItem(rankPlace = 2, averageMark = 4.62, rankStatus = "stable", isCurrentUser = false, personId = "3", displayName = "Ученик 3"),
    AcademicClassRankItem(rankPlace = 3, averageMark = 4.45, rankStatus = "up", isCurrentUser = true, personId = "4", displayName = "Вы"),
    AcademicClassRankItem(rankPlace = 3, averageMark = 4.45, rankStatus = "stable", isCurrentUser = false, personId = "5", displayName = "Ученик 5"),
    AcademicClassRankItem(rankPlace = 3, averageMark = 4.45, rankStatus = "stable", isCurrentUser = false, personId = "6", displayName = "Ученик 6"),
    AcademicClassRankItem(rankPlace = 4, averageMark = 4.18, rankStatus = "down", isCurrentUser = false, personId = "7", displayName = "Ученик 7"),
    AcademicClassRankItem(rankPlace = 5, averageMark = 3.84, rankStatus = "stable", isCurrentUser = false, personId = "8", displayName = "Ученик 8"),
    AcademicClassRankItem(rankPlace = 5, averageMark = 3.84, rankStatus = "stable", isCurrentUser = false, personId = "9", displayName = "Ученик 9"),
    AcademicClassRankItem(rankPlace = 5, averageMark = 3.84, rankStatus = "stable", isCurrentUser = false, personId = "10", displayName = "Ученик 10")
)

private fun previewSampleSubjects(): List<SubjectSummary> = listOf(
    SubjectSummary(subjectId = 1L, subject = "Алгебра"),
    SubjectSummary(subjectId = 2L, subject = "Физика"),
    SubjectSummary(subjectId = 3L, subject = "История")
)

@Preview(showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun RatingScreenDarkPreview() {
    MeshExpressiveTheme(darkTheme = true, accentId = "MONOCHROME") {
        Surface(color = MaterialTheme.colorScheme.background) {
            RatingScreenContent(
                rating = RatingInfo(classRank = 3, totalInClass = 10, score = 89, rankChange = 1),
                academicRanks = previewSampleRanks(),
                semesterAcademicRanks = emptyList(),
                classmates = emptyList(),
                profile = StudentProfile(firstName = "Артём", lastName = "Соколов"),
                isRefreshing = false,
                subjectSummaries = previewSampleSubjects(),
                selectedRatingSubjectId = null,
                subjectAcademicRanks = emptyList(),
                isSubjectRankLoading = false,
                ratingPeriodMode = RatingPeriodMode.YEAR,
                onRefresh = {},
                onSelectPeriodMode = {},
                onSelectSubject = {}
            )
        }
    }
}

@Composable
private fun SubjectPlacesCard(places: List<RatingSubjectPlace>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ExpressiveCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Рейтинг успеваемости",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Место в классе по предметам",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                places.forEach { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = item.subject,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2
                                )
                                Text(
                                    text = if (item.averageMark > 0.0) {
                                        "Средний балл: " +
                                            String.format(Locale.US, "%.2f", item.averageMark)
                                    } else {
                                        "Средний балл: —"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = PillShape,
                                color = if (item.place in 1..3) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ) {
                                Text(
                                    text = if (item.place > 0) "${item.place} место" else "—",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.place in 1..3) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerformanceSummaryCard(rating: RatingInfo) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ExpressiveCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Успеваемость",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStat(
                    label = "Средний балл",
                    value = if (rating.averageMark > 0.0) {
                        String.format(Locale.US, "%.2f", rating.averageMark)
                    } else "—",
                    modifier = Modifier.weight(1f)
                )
                SummaryStat(
                    label = "Оценок",
                    value = if (rating.marksCount > 0) rating.marksCount.toString() else "—",
                    modifier = Modifier.weight(1f)
                )
                SummaryStat(
                    label = "Задолженности",
                    value = rating.arrearsCount.toString(),
                    accent = if (rating.arrearsCount > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (rating.averageMarkYear > 0.0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "За год: ${String.format(Locale.US, "%.2f", rating.averageMarkYear)}" +
                        if (rating.marksCountYear > 0) " • ${rating.marksCountYear} оц." else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (rating.marksDistribution.any { it > 0 }) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Распределение оценок",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 4, 3, 2).forEach { mark ->
                        val count = rating.marksDistribution.getOrElse(mark - 2) { 0 }
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "$mark: $count",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (rating.subjectMarks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "По предметам",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(
                        rating.subjectMarks
                            .sortedByDescending { it.averageMark }
                            .take(8),
                        key = { "${it.subject}_${it.averageMark}" }
                    ) { subjectMark ->
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = if (subjectMark.averageMark > 0.0) {
                                    "${subjectMark.subject} " +
                                        String.format(Locale.US, "%.2f", subjectMark.averageMark)
                                } else {
                                    subjectMark.subject
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * Блок «Успеваемость» из `/ba/period_summary/`:
 * `dynamics`, `recommendations`, `strengths`, `weaknesses`, `overview.arrears_count`.
 */
@Composable
private fun PerformanceExtrasSection(extras: PerformanceExtras) {
    if (extras.isEmpty) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.TrendingUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Успеваемость",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            extras.arrearsCount?.takeIf { it > 0 }?.let { count ->
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = "Долгов: $count",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        if (extras.dynamics.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Динамика среднего балла",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(12.dp))
                    DynamicsBars(extras)
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (extras.strengths.isNotEmpty() || extras.weaknesses.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    extras.strengths.forEach { highlight ->
                        HighlightRow(
                            label = highlight.subject.ifBlank { "Сильная сторона" },
                            value = highlight.value,
                            color = ScoreGreen
                        )
                    }
                    extras.weaknesses.forEach { highlight ->
                        HighlightRow(
                            label = highlight.subject.ifBlank { "Требует внимания" },
                            value = highlight.value,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (extras.recommendations.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Рекомендации",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    extras.recommendations.forEach { text ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "• $text",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

/** Столбики динамики: высота пропорциональна среднему баллу (2..5). */
@Composable
private fun DynamicsBars(extras: PerformanceExtras) {
    val maxValue = remember(extras.dynamics) {
        extras.dynamics.maxOfOrNull { it.value }?.coerceAtLeast(1.0) ?: 1.0
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        extras.dynamics.forEach { point ->
            val fraction = (point.value / maxValue).coerceIn(0.0, 1.0).toFloat()
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = String.format(Locale.US, "%.2f", point.value),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((56 * fraction).dp.coerceAtLeast(4.dp))
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = point.label.take(6),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun HighlightRow(label: String, value: Double?, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        value?.let {
            Text(
                text = String.format(Locale.US, "%.2f", it),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun RatingScreenLightPreview() {
    MeshExpressiveTheme(darkTheme = false, accentId = "MONOCHROME") {
        Surface(color = MaterialTheme.colorScheme.background) {
            RatingScreenContent(
                rating = RatingInfo(classRank = 3, totalInClass = 10, score = 89, rankChange = 1),
                academicRanks = previewSampleRanks(),
                semesterAcademicRanks = emptyList(),
                classmates = emptyList(),
                profile = StudentProfile(firstName = "Артём", lastName = "Соколов"),
                isRefreshing = false,
                subjectSummaries = previewSampleSubjects(),
                selectedRatingSubjectId = null,
                subjectAcademicRanks = emptyList(),
                isSubjectRankLoading = false,
                ratingPeriodMode = RatingPeriodMode.YEAR,
                onRefresh = {},
                onSelectPeriodMode = {},
                onSelectSubject = {}
            )
        }
    }
}
