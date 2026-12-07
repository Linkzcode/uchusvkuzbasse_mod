package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AssignmentLate
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.ArrearItem
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

/**
 * «Задолженности» — `/ba/studies/arrears/?child=<id>`.
 *
 * Элементы `data[]`: `subject`, `topic`, `due_date`, `date`, `question_type`.
 */
@Composable
fun ArrearsScreen(viewModel: MeshMainViewModel) {
    val items by viewModel.arrears.collectAsState()
    val isRefreshing by viewModel.isSchoolExtrasLoading.collectAsState()

    LaunchedEffect(Unit) { viewModel.refreshArrears() }

    ArrearsContent(
        items = items,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshArrears() }
    )
}

@Composable
fun ArrearsContent(
    items: List<ArrearItem>,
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
            if (items.isEmpty()) {
                item {
                    ExpressiveEmptyState(
                        title = if (isRefreshing) "Загрузка..." else "Задолженностей нет",
                        subtitle = if (isRefreshing) {
                            "Проверяем несданные работы"
                        } else {
                            "Все работы сданы в срок"
                        },
                        icon = Icons.Rounded.AssignmentLate
                    )
                }
            } else {
                item {
                    Text(
                        text = "Не сдано: ${items.size}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                items(items, key = { "arr_${it.id}_${it.subject}_${it.topic}" }) { item ->
                    ArrearCard(item)
                }
            }
        }
    }
}

@Composable
private fun ArrearCard(item: ArrearItem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.EventBusy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.subject,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (item.topic.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.topic,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.dueDate?.takeIf { it.isNotBlank() }?.let {
                    AssistChip(onClick = {}, label = { Text("Срок: ${shortDate(it)}") })
                }
                item.questionType?.takeIf { it.isNotBlank() }?.let {
                    AssistChip(onClick = {}, label = { Text(it) })
                }
            }
        }
    }
}

/** `2026-12-04` → `04.12.2026`; всё остальное возвращаем как есть. */
private fun shortDate(raw: String): String {
    val parts = raw.take(10).split("-")
    return if (parts.size == 3 && parts[0].length == 4) {
        "${parts[2]}.${parts[1]}.${parts[0]}"
    } else {
        raw
    }
}
