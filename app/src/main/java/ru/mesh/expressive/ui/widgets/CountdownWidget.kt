package ru.mesh.expressive.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ru.mesh.expressive.ui.viewmodel.MainTab

class CountdownWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateReader.read(context)
        val palette = WidgetThemeResolver.resolvePalette(context)
        provideContent {
            MeshGlanceTheme(palette) {
                CountdownWidgetContent(snapshot = snapshot, palette = palette)
            }
        }
    }
}

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
}

@Composable
fun CountdownWidgetContent(
    snapshot: WidgetSnapshot,
    palette: WidgetPalette
) {
    if (!snapshot.isLoggedIn && snapshot.schedule.lessonsList.isEmpty() && snapshot.upcomingVacation == null) {
        WidgetAuthRequiredContent(title = "Звонки и каникулы", palette = palette)
        return
    }
    when (WidgetBreakpoints.resolveMode(LocalSize.current)) {
        WidgetLayoutMode.COMPACT_ROW -> CountdownCompactRow(snapshot, palette)
        WidgetLayoutMode.WIDE_STRIP -> CountdownWideStrip(snapshot, palette)
        WidgetLayoutMode.SQUARE_OR_TALL,
        WidgetLayoutMode.MEDIUM_WIDE -> CountdownCompactCard(snapshot, palette)
        WidgetLayoutMode.WIDE_SPLIT -> CountdownWideSplit(snapshot, palette)
        WidgetLayoutMode.EXPANDED -> CountdownExpanded(snapshot, palette)
    }
}

@Composable
private fun CountdownCompactRow(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val vac = snapshot.upcomingVacation
    val isLiveLesson = st.currentLesson != null || st.isBreak
    val headline = when {
        st.currentLesson != null -> "${st.minutesLeft} мин"
        st.isBreak -> "${st.minutesLeft} мин"
        vac != null -> if (vac.isCurrent) "Каникулы!" else "${vac.daysUntilStart ?: 0} дн."
        else -> "Звонки"
    }
    val sub = when {
        st.currentLesson != null -> "до конца ${st.currentLesson.lessonNumber} ур."
        st.isBreak -> "перемена до ${st.nextLesson?.startTime ?: ""}"
        vac != null -> vac.title
        else -> st.phaseLabel
    }

    ExpressiveWidgetScaffold(
        targetTab = MainTab.SCHEDULE,
        palette = palette,
        outerPadding = 10.dp,
        cornerRadius = WidgetTokens.CompactRadius
    ) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (isLiveLesson) {
                val ringBmp = WidgetBackgroundRenderer.renderCircularProgressBitmap(
                    sizePx = 96,
                    progress = st.progress,
                    trackColor = palette.active.surfaceContainerHighest,
                    indicatorColor = palette.active.primary
                )
                Box(modifier = GlanceModifier.size(34.dp), contentAlignment = Alignment.Center) {
                    Image(provider = ImageProvider(ringBmp), contentDescription = null, modifier = GlanceModifier.fillMaxSize())
                }
                Spacer(GlanceModifier.width(8.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = headline,
                    style = TextStyle(color = ColorProvider(palette.active.primary), fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = sub,
                    style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CountdownWideStrip(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val vac = snapshot.upcomingVacation
    ExpressiveWidgetScaffold(
        targetTab = MainTab.SCHEDULE,
        palette = palette,
        outerPadding = 8.dp,
        cornerRadius = WidgetTokens.CompactRadius
    ) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val ringBmp = WidgetBackgroundRenderer.renderCircularProgressBitmap(
                sizePx = 104,
                progress = if (st.currentLesson != null || st.isBreak) st.progress else 0.15f,
                trackColor = palette.active.surfaceContainerHighest,
                indicatorColor = palette.active.primary
            )
            Box(modifier = GlanceModifier.size(40.dp), contentAlignment = Alignment.Center) {
                Image(provider = ImageProvider(ringBmp), contentDescription = null, modifier = GlanceModifier.fillMaxSize())
                Text(
                    text = if (st.minutesLeft > 0) "${st.minutesLeft}м" else "—",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = st.currentLesson?.subject ?: st.nextLesson?.subject ?: "Уроки окончены",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = st.phaseLabel,
                    style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                    maxLines = 1
                )
            }
            if (vac != null) {
                Spacer(GlanceModifier.width(8.dp))
                Box(
                    modifier = GlanceModifier
                        .cornerRadius(12.dp)
                        .background(ColorProvider(palette.active.secondaryContainer))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (vac.isCurrent) "Каникулы" else "${vac.daysUntilStart ?: 0} дн. до кан.",
                        style = TextStyle(color = ColorProvider(palette.active.onSecondaryContainer), fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CountdownCompactCard(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val vac = snapshot.upcomingVacation
    ExpressiveWidgetScaffold(targetTab = MainTab.SCHEDULE, palette = palette, outerPadding = 10.dp, clickableRoot = false) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(openAppTabAction(MainTab.SCHEDULE)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ringBmp = WidgetBackgroundRenderer.renderCircularProgressBitmap(
                sizePx = 112,
                progress = if (st.currentLesson != null || st.isBreak) st.progress else 0.15f,
                trackColor = palette.active.surfaceContainerHighest,
                indicatorColor = palette.active.primary
            )
            Box(modifier = GlanceModifier.size(40.dp), contentAlignment = Alignment.Center) {
                Image(provider = ImageProvider(ringBmp), contentDescription = null, modifier = GlanceModifier.fillMaxSize())
                Text(
                    text = if (st.minutesLeft > 0) "${st.minutesLeft}м" else "—",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = st.currentLesson?.subject ?: st.nextLesson?.subject ?: "Свободно",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = st.phaseLabel,
                    style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                    maxLines = 1
                )
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        ExpressiveInnerCard(
            palette = palette,
            containerColor = palette.active.secondaryContainer,
            padding = 7.dp,
            onClick = openAppTabAction(MainTab.SCHEDULE),
            modifier = GlanceModifier.fillMaxWidth()
        ) {
            val vacText = when {
                vac == null -> "Нет данных о каникулах"
                vac.isCurrent -> "${vac.title} · сейчас"
                else -> "${vac.title} · ${vac.daysUntilStart ?: 0} дн."
            }
            Text(
                text = vacText,
                style = TextStyle(color = ColorProvider(palette.active.onSecondaryContainer), fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
        if (st.lessonsList.isNotEmpty()) {
            Spacer(GlanceModifier.height(6.dp))
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                itemsIndexed(st.lessonsList, itemId = { idx, it -> (it.id.ifBlank { "$idx" }).hashCode().toLong() }) { idx, lesson ->
                    val isCurrent = st.currentLesson?.id == lesson.id
                    Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
                        ExpressiveSegmentedRow(
                            index = idx,
                            count = st.lessonsList.size,
                            palette = palette,
                            containerColor = if (isCurrent) palette.active.primaryContainer else palette.active.surfaceContainerHigh,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            onClick = openAppTabAction(MainTab.SCHEDULE)
                        ) {
                            Text(
                                text = "${lesson.lessonNumber}. ${lesson.subject}",
                                style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 10.sp, fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            Text(
                                text = "${lesson.startTime}–${lesson.endTime}",
                                style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 9.5.sp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownWideSplit(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val vac = snapshot.upcomingVacation
    val exam = snapshot.nextExam
    ExpressiveWidgetScaffold(targetTab = MainTab.SCHEDULE, palette = palette) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ExpressiveInnerCard(
                palette = palette,
                containerColor = palette.active.primaryContainer,
                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
            ) {
                Text(
                    text = if (st.currentLesson != null) "До звонка" else "Следующий звонок",
                    style = TextStyle(color = ColorProvider(palette.active.onPrimaryContainer), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = if (st.minutesLeft > 0) "${st.minutesLeft} мин" else "Окончены",
                    style = TextStyle(color = ColorProvider(palette.active.onPrimaryContainer), fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Spacer(GlanceModifier.height(6.dp))
                val waveBmp = WidgetBackgroundRenderer.renderWavyProgressBitmap(
                    widthPx = 300,
                    heightPx = 22,
                    progress = if (st.currentLesson != null || st.isBreak) st.progress else 0f,
                    trackColor = palette.active.onPrimaryContainer.copy(alpha = 0.18f),
                    indicatorColor = palette.active.primary
                )
                Image(
                    provider = ImageProvider(waveBmp),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(11.dp)
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                ExpressiveInnerCard(
                    palette = palette,
                    containerColor = palette.active.secondaryContainer,
                    padding = 8.dp,
                    modifier = GlanceModifier.fillMaxWidth()
                ) {
                    Text(
                        text = vac?.title ?: "Каникулы",
                        style = TextStyle(color = ColorProvider(palette.active.onSecondaryContainer), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            vac == null -> "Нет расписания"
                            vac.isCurrent -> "Идут сейчас (${vac.daysTotal} дн.)"
                            else -> "Через ${vac.daysUntilStart ?: 0} дн."
                        },
                        style = TextStyle(color = ColorProvider(palette.active.onSecondaryContainer.copy(alpha = 0.85f)), fontSize = 10.sp),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                ExpressiveInnerCard(
                    palette = palette,
                    padding = 8.dp,
                    onClick = openAppTabAction(MainTab.EXAMS),
                    modifier = GlanceModifier.fillMaxWidth()
                ) {
                    Text(
                        text = exam?.name ?: "Экзамены",
                        style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        text = exam?.date?.takeIf { it.isNotBlank() } ?: "Нет назначенных дат",
                        style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CountdownExpanded(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val vac = snapshot.upcomingVacation
    ExpressiveWidgetScaffold(targetTab = MainTab.SCHEDULE, palette = palette, clickableRoot = false) {
        ExpressiveWidgetHeader(
            title = "Звонки и каникулы",
            subtitle = st.phaseLabel,
            palette = palette,
            badgeText = vac?.daysUntilStart?.let { if (vac.isCurrent) "Каникулы" else "${it}д до кан." },
            showRefresh = true,
            onClick = openAppTabAction(MainTab.SCHEDULE)
        )
        Spacer(GlanceModifier.height(8.dp))
        LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            itemsIndexed(st.lessonsList, itemId = { idx, it -> (it.id.ifBlank { "$idx" }).hashCode().toLong() }) { idx, lesson ->
                val isCurrent = st.currentLesson?.id == lesson.id
                Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
                    ExpressiveSegmentedRow(
                        index = idx,
                        count = st.lessonsList.size,
                        palette = palette,
                        containerColor = if (isCurrent) palette.active.primaryContainer else palette.active.surfaceContainerHigh,
                        horizontalPadding = 10.dp,
                        verticalPadding = 7.dp,
                        onClick = openAppTabAction(MainTab.SCHEDULE)
                    ) {
                        Text(
                            text = "${lesson.lessonNumber}.",
                            style = TextStyle(
                                color = ColorProvider(if (isCurrent) palette.active.onPrimaryContainer else palette.active.primary),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = lesson.subject,
                            style = TextStyle(
                                color = ColorProvider(if (isCurrent) palette.active.onPrimaryContainer else palette.active.onSurface),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight()
                        )
                        Text(
                            text = "${lesson.startTime}–${lesson.endTime}",
                            style = TextStyle(
                                color = ColorProvider(if (isCurrent) palette.active.onPrimaryContainer else palette.active.onSurfaceVariant),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}
