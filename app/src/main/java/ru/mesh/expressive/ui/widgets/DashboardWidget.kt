package ru.mesh.expressive.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ru.mesh.expressive.ui.viewmodel.MainTab
import java.util.Locale

class DashboardWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateReader.read(context)
        val palette = WidgetThemeResolver.resolvePalette(context)
        provideContent {
            MeshGlanceTheme(palette) {
                DashboardWidgetContent(snapshot = snapshot, palette = palette)
            }
        }
    }
}

class DashboardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DashboardWidget()
}

@Composable
fun DashboardWidgetContent(
    snapshot: WidgetSnapshot,
    palette: WidgetPalette
) {
    if (!snapshot.isLoggedIn && snapshot.schedule.lessonsList.isEmpty() && snapshot.subjects.isEmpty()) {
        WidgetAuthRequiredContent(
            title = ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.diaryTitle,
            palette = palette
        )
        return
    }
    when (WidgetBreakpoints.resolveMode(LocalSize.current)) {
        WidgetLayoutMode.COMPACT_ROW -> DashboardCompactRow(snapshot, palette)
        WidgetLayoutMode.WIDE_STRIP -> DashboardWideStrip(snapshot, palette)
        WidgetLayoutMode.SQUARE_OR_TALL,
        WidgetLayoutMode.MEDIUM_WIDE -> DashboardBento(snapshot, palette)
        WidgetLayoutMode.WIDE_SPLIT -> DashboardWideSplit(snapshot, palette)
        WidgetLayoutMode.EXPANDED -> DashboardExpanded(snapshot, palette)
    }
}

@Composable
private fun DashboardCompactRow(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val focus = st.currentLesson ?: st.nextLesson
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    ExpressiveWidgetScaffold(
        targetTab = MainTab.DASHBOARD,
        palette = palette,
        outerPadding = 10.dp,
        cornerRadius = WidgetTokens.CompactRadius
    ) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = focus?.subject ?: "Нет уроков",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = "ДЗ: ${snapshot.tomorrowPendingCount} · ${focus?.startTime ?: "Свободно"}",
                    style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                    maxLines = 1
                )
            }
            Box(
                modifier = GlanceModifier
                    .cornerRadius(10.dp)
                    .background(ColorProvider(palette.active.primaryContainer))
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    text = gpaStr,
                    style = TextStyle(color = ColorProvider(palette.active.onPrimaryContainer), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun DashboardWideStrip(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val focus = st.currentLesson ?: st.nextLesson
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val bal = if (snapshot.hideBalance) "••• ₽" else snapshot.mealsBalance?.clientBalanceRub?.toInt()?.let { "$it ₽" } ?: "—"

    ExpressiveWidgetScaffold(
        targetTab = MainTab.DASHBOARD,
        palette = palette,
        outerPadding = 8.dp,
        cornerRadius = WidgetTokens.CompactRadius
    ) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ExpressiveInnerCard(
                palette = palette,
                containerColor = palette.active.primaryContainer,
                radius = 12.dp,
                padding = 8.dp,
                onClick = openAppTabAction(MainTab.SCHEDULE),
                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
            ) {
                Text("Урок", style = TextStyle(color = ColorProvider(palette.active.onPrimaryContainer.copy(alpha = 0.75f)), fontSize = 9.sp))
                Text(focus?.subject ?: "Нет", style = TextStyle(color = ColorProvider(palette.active.onPrimaryContainer), fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.width(4.dp))
            ExpressiveInnerCard(
                palette = palette,
                containerColor = palette.active.tertiaryContainer,
                radius = 12.dp,
                padding = 8.dp,
                onClick = openAppTabAction(MainTab.HOMEWORK),
                modifier = GlanceModifier.width(74.dp).fillMaxHeight()
            ) {
                Text("ДЗ", style = TextStyle(color = ColorProvider(palette.active.onTertiaryContainer.copy(alpha = 0.75f)), fontSize = 9.sp))
                Text("${snapshot.tomorrowPendingCount}", style = TextStyle(color = ColorProvider(palette.active.onTertiaryContainer), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.width(4.dp))
            ExpressiveInnerCard(
                palette = palette,
                radius = 12.dp,
                padding = 8.dp,
                onClick = openAppTabAction(MainTab.MARKS),
                modifier = GlanceModifier.width(74.dp).fillMaxHeight()
            ) {
                Text("GPA", style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 9.sp))
                Text(gpaStr, style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.width(4.dp))
            ExpressiveInnerCard(
                palette = palette,
                radius = 12.dp,
                padding = 8.dp,
                onClick = openAppTabAction(MainTab.MOSKVENOK),
                modifier = GlanceModifier.width(74.dp).fillMaxHeight()
            ) {
                Text("Питание", style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 9.sp))
                Text(bal, style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
    }
}

@Composable
private fun BentoTile(
    label: String,
    value: String,
    bgColor: Color,
    labelColor: Color,
    valueColor: Color,
    topLeftPx: Float,
    topRightPx: Float,
    bottomRightPx: Float,
    bottomLeftPx: Float,
    targetTab: MainTab,
    modifier: GlanceModifier = GlanceModifier
) {
    val bmp = WidgetBackgroundRenderer.renderAsymmetricCardBitmap(
        widthPx = 280,
        heightPx = 140,
        fillColor = bgColor,
        topLeftPx = topLeftPx,
        topRightPx = topRightPx,
        bottomRightPx = bottomRightPx,
        bottomLeftPx = bottomLeftPx
    )
    Box(
        modifier = modifier.fillMaxHeight().clickable(openAppTabAction(targetTab)),
        contentAlignment = Alignment.CenterStart
    ) {
        Image(
            provider = ImageProvider(bmp),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize()
        )
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = TextStyle(color = ColorProvider(labelColor), fontSize = 9.sp),
                maxLines = 1
            )
            Text(
                text = value,
                style = TextStyle(color = ColorProvider(valueColor), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DashboardBento(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val focus = st.currentLesson ?: st.nextLesson
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val bal = if (snapshot.hideBalance) "••• ₽" else snapshot.mealsBalance?.clientBalanceRub?.toInt()?.let { "$it ₽" } ?: "—"
    val rOut = 42f
    val rIn = 18f

    ExpressiveWidgetScaffold(targetTab = MainTab.DASHBOARD, palette = palette, outerPadding = 10.dp) {
        Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            BentoTile(
                label = "Урок",
                value = focus?.subject ?: "Нет",
                bgColor = palette.active.primaryContainer,
                labelColor = palette.active.onPrimaryContainer.copy(alpha = 0.75f),
                valueColor = palette.active.onPrimaryContainer,
                topLeftPx = rOut, topRightPx = rIn, bottomRightPx = rIn, bottomLeftPx = rIn,
                targetTab = MainTab.SCHEDULE,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(4.dp))
            BentoTile(
                label = "ДЗ ${snapshot.tomorrowDayTitle}",
                value = "${snapshot.tomorrowPendingCount} ост.",
                bgColor = palette.active.tertiaryContainer,
                labelColor = palette.active.onTertiaryContainer.copy(alpha = 0.75f),
                valueColor = palette.active.onTertiaryContainer,
                topLeftPx = rIn, topRightPx = rOut, bottomRightPx = rIn, bottomLeftPx = rIn,
                targetTab = MainTab.HOMEWORK,
                modifier = GlanceModifier.defaultWeight()
            )
        }
        Spacer(GlanceModifier.height(4.dp))
        Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            BentoTile(
                label = "GPA",
                value = gpaStr,
                bgColor = palette.active.surfaceContainerHigh,
                labelColor = palette.active.onSurfaceVariant,
                valueColor = palette.active.onSurface,
                topLeftPx = rIn, topRightPx = rIn, bottomRightPx = rIn, bottomLeftPx = rOut,
                targetTab = MainTab.MARKS,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(4.dp))
            BentoTile(
                label = "Питание",
                value = bal,
                bgColor = palette.active.surfaceContainerHigh,
                labelColor = palette.active.onSurfaceVariant,
                valueColor = palette.active.onSurface,
                topLeftPx = rIn, topRightPx = rIn, bottomRightPx = rOut, bottomLeftPx = rIn,
                targetTab = MainTab.MOSKVENOK,
                modifier = GlanceModifier.defaultWeight()
            )
        }
    }
}

@Composable
private fun DashboardWideSplit(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val focus = st.currentLesson ?: st.nextLesson
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    ExpressiveWidgetScaffold(targetTab = MainTab.DASHBOARD, palette = palette) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            val bgBmp = WidgetBackgroundRenderer.renderProgressBackgroundBitmap(
                widthPx = 300,
                heightPx = 220,
                cornerRadiusPx = 32f,
                progress = if (snapshot.liveProgressBg && (st.currentLesson != null || st.isBreak)) st.progress else 0f,
                trackColor = palette.active.surfaceContainerHigh,
                fillColor = palette.active.primaryContainer,
                outlineColor = palette.active.outline,
                wavyEdge = st.currentLesson != null && snapshot.wavyProgress && snapshot.liveProgressBg
            )
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                Image(provider = ImageProvider(bgBmp), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxSize())
                Column(modifier = GlanceModifier.fillMaxSize().padding(10.dp)) {
                    Text(
                        text = if (st.currentLesson != null) "Сейчас" else if (st.isShowingTomorrow) "Завтра" else "Далее",
                        style = TextStyle(color = ColorProvider(palette.active.primary), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        text = focus?.subject ?: "Уроки окончены",
                        style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        maxLines = 2
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        text = st.phaseLabel,
                        style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                        maxLines = 1
                    )
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                ExpressiveInnerCard(
                    palette = palette,
                    containerColor = palette.active.tertiaryContainer,
                    padding = 8.dp,
                    onClick = openAppTabAction(MainTab.HOMEWORK),
                    modifier = GlanceModifier.fillMaxWidth()
                ) {
                    Text(
                        text = "ДЗ ${snapshot.tomorrowDayTitle}: ${snapshot.tomorrowPendingCount}",
                        style = TextStyle(color = ColorProvider(palette.active.onTertiaryContainer), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                ExpressiveInnerCard(
                    palette = palette,
                    padding = 8.dp,
                    onClick = openAppTabAction(MainTab.MARKS),
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight()
                ) {
                    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "GPA $gpaStr",
                            style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            modifier = GlanceModifier.defaultWeight()
                        )
                        snapshot.recentMarks.take(3).forEach { m ->
                            Spacer(GlanceModifier.width(3.dp))
                            ExpressiveMarkPill(
                                text = m.rawValue.ifBlank { m.value.toString() },
                                markValue = m.value,
                                isDark = palette.isDarkActive,
                                size = 22.dp,
                                cornerRadius = 6.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardExpanded(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val st = snapshot.schedule
    val focus = st.currentLesson ?: st.nextLesson
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val bal = if (snapshot.hideBalance) "••• ₽" else snapshot.mealsBalance?.clientBalanceRub?.toInt()?.let { "$it ₽" } ?: "—"

    ExpressiveWidgetScaffold(targetTab = MainTab.DASHBOARD, palette = palette) {
        ExpressiveWidgetHeader(
            title = "${snapshot.studentName}${snapshot.className.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}",
            subtitle = "Обновлено в ${snapshot.updatedAtTime}",
            palette = palette,
            badgeText = "GPA $gpaStr",
            showRefresh = true
        )
        Spacer(GlanceModifier.height(8.dp))

        val bgBmp = WidgetBackgroundRenderer.renderProgressBackgroundBitmap(
            widthPx = 560,
            heightPx = 140,
            cornerRadiusPx = 32f,
            progress = if (snapshot.liveProgressBg && (st.currentLesson != null || st.isBreak)) st.progress else 0f,
            trackColor = palette.active.surfaceContainerHigh,
            fillColor = palette.active.primaryContainer,
            outlineColor = palette.active.outline,
            wavyEdge = st.currentLesson != null && snapshot.wavyProgress && snapshot.liveProgressBg
        )
        Box(modifier = GlanceModifier.fillMaxWidth().height(58.dp)) {
            Image(provider = ImageProvider(bgBmp), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxSize())
            Row(modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = focus?.subject ?: "Уроки окончены",
                        style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        text = st.phaseLabel,
                        style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 11.sp),
                        maxLines = 1
                    )
                }
                if (snapshot.showRoom) {
                    focus?.room?.takeIf { it.isNotBlank() }?.let { r ->
                        Text(
                            text = "к. $r",
                            style = TextStyle(color = ColorProvider(palette.active.primary), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }

        Spacer(GlanceModifier.height(8.dp))

        Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            ExpressiveInnerCard(
                palette = palette,
                onClick = openAppTabAction(MainTab.HOMEWORK),
                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
            ) {
                Text(
                    text = "ДЗ ${snapshot.tomorrowDayTitle} (${snapshot.tomorrowPendingCount})",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Spacer(GlanceModifier.height(4.dp))
                snapshot.tomorrowPendingHomeworks.take(3).forEach { hw ->
                    Text(
                        text = "• ${hw.subject}",
                        style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 11.sp),
                        maxLines = 1
                    )
                }
                if (snapshot.tomorrowPendingHomeworks.isEmpty()) {
                    Text(
                        text = if (snapshot.tomorrowAllHomeworks.isEmpty()) "Заданий нет" else "Всё готово",
                        style = TextStyle(color = ColorProvider(palette.active.primary), fontSize = 11.sp)
                    )
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            ExpressiveInnerCard(
                palette = palette,
                onClick = openAppTabAction(MainTab.MARKS),
                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
            ) {
                Text(
                    text = "Предметы",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(GlanceModifier.height(4.dp))
                snapshot.subjects.take(2).forEach { subj ->
                    val avg = subj.getEffectiveAverage(snapshot.showWeightedGpa)
                    Text(
                        text = "${subj.subject}: ${if (avg > 0.0) String.format(Locale.US, "%.2f", avg) else "—"}",
                        style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    text = "${ru.mesh.expressive.data.remote.RegionRegistry.currentRegion.mealsTabTitle}: $bal",
                    style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                    maxLines = 1
                )
            }
        }
    }
}
