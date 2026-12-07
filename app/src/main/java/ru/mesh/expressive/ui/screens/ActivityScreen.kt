package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.ActivityEventItem
import ru.mesh.expressive.data.model.ActivityFeed
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

/**
 * «Активность» — `/ba/activity/?child=<id>`.
 *
 * Элементы `events[]`: `tag`, `date`, `text`, `subject`, `mark`;
 * на верхнем уровне — `has_more` и `page`.
 */
@Composable
fun ActivityScreen(viewModel: MeshMainViewModel) {
    val feed by viewModel.activityFeed.collectAsState()
    val isRefreshing by viewModel.isSchoolExtrasLoading.collectAsState()

    LaunchedEffect(Unit) { viewModel.refreshActivity() }

    ActivityContent(
        feed = feed,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshActivity() },
        onLoadMore = { viewModel.refreshActivity(feed.page + 1) }
    )
}

@Composable
fun ActivityContent(
    feed: ActivityFeed,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit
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
            if (feed.events.isEmpty()) {
                item {
                    ExpressiveEmptyState(
                        title = if (isRefreshing) "Загрузка..." else "Событий пока нет",
                        subtitle = if (isRefreshing) {
                            "Получаем ленту активности"
                        } else {
                            "Оценки, замечания и задания появятся здесь"
                        },
                        icon = Icons.Rounded.Timeline
                    )
                }
            } else {
                item {
                    Text(
                        text = "Событий: ${feed.events.size}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                items(feed.events, key = { "act_${it.id}_${it.date.orEmpty()}" }) { event ->
                    ActivityCard(event)
                }
                if (feed.hasMore) {
                    item {
                        TextButton(
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.ExpandMore, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Показать ещё")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityCard(event: ActivityEventItem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (event.tag.isNotBlank()) {
                    TagChip(event.tag)
                    Spacer(Modifier.width(8.dp))
                }
                event.subject?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } ?: Spacer(Modifier.weight(1f))
                event.mark?.takeIf { it.isNotBlank() }?.let {
                    MarkBadge(it)
                    Spacer(Modifier.width(8.dp))
                }
                event.date?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it.take(16),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (event.text.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = event.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TagChip(tag: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MarkBadge(mark: String) {
    val numeric = mark.trim().toIntOrNull()
    val color = when {
        numeric == null -> MaterialTheme.colorScheme.primary
        numeric >= 5 -> ScoreGreen
        numeric == 4 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.error
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Text(
            text = mark,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
