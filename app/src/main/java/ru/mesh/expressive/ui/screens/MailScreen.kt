package ru.mesh.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.data.model.MailMessageItem
import ru.mesh.expressive.ui.components.ExpressiveEmptyState
import ru.mesh.expressive.ui.components.ExpressivePullToRefreshBox
import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel

/**
 * «Почта» — `/ba/mail/?child=<id>`.
 *
 * Элементы `messages[]`: `author`, `subject`, `last_msg_text`, `post_date`,
 * `read`, `type_id`.
 */
@Composable
fun MailScreen(viewModel: MeshMainViewModel) {
    val messages by viewModel.mailMessages.collectAsState()
    val isRefreshing by viewModel.isSchoolExtrasLoading.collectAsState()

    LaunchedEffect(Unit) { viewModel.refreshMail() }

    MailContent(
        messages = messages,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshMail() }
    )
}

@Composable
fun MailContent(
    messages: List<MailMessageItem>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val unread = remember(messages) { messages.count { !it.isRead } }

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
            if (messages.isEmpty()) {
                item {
                    ExpressiveEmptyState(
                        title = if (isRefreshing) "Загрузка..." else "Сообщений нет",
                        subtitle = if (isRefreshing) {
                            "Получаем почту дневника"
                        } else {
                            "Учителя и школа пока ничего не писали"
                        },
                        icon = Icons.Rounded.Mail
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Всего: ${messages.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (unread > 0) {
                            Badge(containerColor = MaterialTheme.colorScheme.error) {
                                Text(unread.toString())
                            }
                        }
                    }
                }
                items(messages, key = { "mail_${it.id}" }) { message ->
                    MailCard(message)
                }
            }
        }
    }
}

@Composable
private fun MailCard(message: MailMessageItem) {
    val container = if (message.isRead) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!message.isRead) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Icon(
                    imageVector = if (message.isRead) Icons.Rounded.MarkEmailRead else Icons.Rounded.Mail,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = message.author,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (message.isRead) FontWeight.Medium else FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                message.postDate?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = it.take(16),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (message.subject.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message.subject,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (message.preview.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
