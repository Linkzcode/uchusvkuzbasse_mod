package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.AchievementDirection
import ru.mesh.expressive.data.model.AchievementProject
import ru.mesh.expressive.data.model.AchievementsInfo
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

/**
 * «Достижения» — `/ba/achievements/?child=<id>`.
 *
 * Показывает прогресс по направлениям (`do_direction[]`), проекты
 * (`project_list`) и отметку ГТО (`gto_id`).
 */
@Composable
fun AchievementsScreen(viewModel: MeshMainViewModel) {
    val info by viewModel.achievements.collectAsState()
    val isRefreshing by viewModel.isSchoolExtrasLoading.collectAsState()

    LaunchedEffect(Unit) { viewModel.refreshAchievements() }

    AchievementsContent(
        info = info,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshAchievements() }
    )
}

@Composable
fun AchievementsContent(
    info: AchievementsInfo,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    ExpressivePullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 120.dp)
        ) {
            if (info.isEmpty) {
                item {
                    ExpressiveEmptyState(
                        title = if (isRefreshing) "Загрузка..." else "Достижений пока нет",
                        subtitle = if (isRefreshing) {
                            "Запрашиваем достижения в дневнике"
                        } else {
                            "Направления и проекты появятся после первых результатов"
                        },
                        icon = Icons.Rounded.MilitaryTech
                    )
                }
            }

            if (info.directions.isNotEmpty()) {
                item { SectionHeader("Направления", info.directions.size) }
                items(info.directions, key = { "dir_${it.title}" }) { direction ->
                    DirectionCard(direction)
                }
            }

            if (info.projects.isNotEmpty()) {
                item { SectionHeader("Проекты", info.projects.size) }
                items(info.projects, key = { "prj_${it.title}_${it.status.orEmpty()}" }) { project ->
                    ProjectCard(project)
                }
            }

            if (info.gtoId != null || info.gtoLabel != null) {
                item { GtoCard(info.gtoId, info.gtoLabel) }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DirectionCard(direction: AchievementDirection) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = direction.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${direction.percent}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ScoreGreen
                )
            }
            Spacer(Modifier.height(10.dp))
            ProgressBar(fraction = direction.percent / 100f)
            if (direction.count > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Активностей: ${direction.count}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float) {
    val safe = fraction.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(safe)
                .fillMaxHeight()
                .clip(RoundedCornerShape(4.dp))
                .background(ScoreGreen)
        )
    }
}

@Composable
private fun ProjectCard(project: AchievementProject) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.EmojiEvents,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title.ifBlank { "Проект" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                project.detail?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            project.status?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.width(8.dp))
                AssistChip(onClick = {}, label = { Text(it) })
            }
        }
    }
}

@Composable
private fun GtoCard(gtoId: Int?, label: String?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.MilitaryTech,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "ГТО",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = label?.takeIf { it.isNotBlank() }
                        ?: gtoId?.let { "Комплекс №$it" }
                        ?: "Участие подтверждено",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}
