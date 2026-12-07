package ru.mesh.expressive.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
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

class MarksWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateReader.read(context)
        val palette = WidgetThemeResolver.resolvePalette(context)
        provideContent {
            MeshGlanceTheme(palette) {
                MarksWidgetContent(snapshot = snapshot, palette = palette)
            }
        }
    }
}

class MarksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MarksWidget()
}

@Composable
fun MarksWidgetContent(
    snapshot: WidgetSnapshot,
    palette: WidgetPalette
) {
    if (!snapshot.isLoggedIn && snapshot.subjects.isEmpty()) {
        WidgetAuthRequiredContent(title = "Оценки", palette = palette)
        return
    }
    when (WidgetBreakpoints.resolveMode(LocalSize.current)) {
        WidgetLayoutMode.COMPACT_ROW -> MarksCompactRow(snapshot, palette)
        WidgetLayoutMode.WIDE_STRIP -> MarksWideStrip(snapshot, palette)
        WidgetLayoutMode.SQUARE_OR_TALL,
        WidgetLayoutMode.MEDIUM_WIDE -> MarksSubjectsList(snapshot, palette, compact = true)
        WidgetLayoutMode.WIDE_SPLIT -> MarksWideSplit(snapshot, palette)
        WidgetLayoutMode.EXPANDED -> MarksSubjectsList(snapshot, palette, compact = false)
    }
}

@Composable
private fun MarksCompactRow(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val (gpaBg, gpaFg) = WidgetThemeResolver.gpaColors(snapshot.gpa, palette.isDarkActive)
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val ratedCount = snapshot.subjects.count { it.getEffectiveAverage(snapshot.showWeightedGpa) > 0.0 || it.marks.isNotEmpty() }
    ExpressiveWidgetScaffold(
        targetTab = MainTab.MARKS,
        palette = palette,
        outerPadding = 10.dp,
        cornerRadius = WidgetTokens.CompactRadius
    ) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = GlanceModifier
                    .cornerRadius(12.dp)
                    .background(ColorProvider(gpaBg))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = gpaStr,
                    style = TextStyle(color = ColorProvider(gpaFg), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "Средний балл",
                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = "${snapshot.activePeriodTitle} · $ratedCount предм.",
                    style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MarksWideStrip(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val (gpaBg, gpaFg) = WidgetThemeResolver.gpaColors(snapshot.gpa, palette.isDarkActive)
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val subjects = snapshot.subjects

    ExpressiveWidgetScaffold(
        targetTab = MainTab.MARKS,
        palette = palette,
        outerPadding = 8.dp,
        cornerRadius = WidgetTokens.CompactRadius,
        clickableRoot = false
    ) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ExpressiveInnerCard(
                palette = palette,
                containerColor = gpaBg,
                radius = 12.dp,
                padding = 8.dp,
                onClick = openAppTabAction(MainTab.MARKS),
                modifier = GlanceModifier.width(92.dp).fillMaxHeight()
            ) {
                Text(text = snapshot.activePeriodTitle, style = TextStyle(color = ColorProvider(gpaFg.copy(alpha = 0.8f)), fontSize = 9.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                Text(text = gpaStr, style = TextStyle(color = ColorProvider(gpaFg), fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.width(8.dp))
            if (subjects.isEmpty()) {
                Box(
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight().clickable(openAppTabAction(MainTab.MARKS)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Нет предметов", style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 11.sp))
                }
            } else {
                LazyColumn(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    itemsIndexed(subjects, itemId = { idx, s -> (s.subjectId.takeIf { it != 0L } ?: (s.subject.hashCode().toLong() shl 16) + idx) }) { _, subj ->
                        val avg = subj.getEffectiveAverage(snapshot.showWeightedGpa)
                        val (sBg, sFg) = WidgetThemeResolver.gpaColors(if (avg > 0.0) avg else 4.0, palette.isDarkActive)
                        Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .cornerRadius(8.dp)
                                    .background(ColorProvider(palette.active.surfaceContainerHigh))
                                    .clickable(openAppTabAction(MainTab.MARKS))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = subj.subject,
                                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Spacer(GlanceModifier.width(6.dp))
                                Box(
                                    modifier = GlanceModifier
                                        .cornerRadius(6.dp)
                                        .background(ColorProvider(if (avg > 0.0) sBg else palette.active.surfaceContainerHighest))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (avg > 0.0) String.format(Locale.US, "%.2f", avg) else "—",
                                        style = TextStyle(
                                            color = ColorProvider(if (avg > 0.0) sFg else palette.active.onSurfaceVariant),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarksWideSplit(snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val (gpaBg, gpaFg) = WidgetThemeResolver.gpaColors(snapshot.gpa, palette.isDarkActive)
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val subjects = snapshot.subjects

    ExpressiveWidgetScaffold(targetTab = MainTab.MARKS, palette = palette, clickableRoot = false) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ExpressiveInnerCard(
                palette = palette,
                containerColor = gpaBg,
                radius = WidgetTokens.InnerRadius,
                onClick = openAppTabAction(MainTab.MARKS),
                modifier = GlanceModifier.width(104.dp).fillMaxHeight()
            ) {
                Text(
                    text = snapshot.activePeriodTitle,
                    style = TextStyle(color = ColorProvider(gpaFg), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    text = gpaStr,
                    style = TextStyle(color = ColorProvider(gpaFg), fontSize = 24.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Spacer(GlanceModifier.defaultWeight())
                val subLabel = if (snapshot.activePointsCount > 0) "Точек: ${snapshot.activePointsCount}" else "${subjects.size} предм."
                Text(
                    text = subLabel,
                    style = TextStyle(color = ColorProvider(gpaFg.copy(alpha = 0.85f)), fontSize = 10.sp),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            if (subjects.isEmpty()) {
                Box(
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight().clickable(openAppTabAction(MainTab.MARKS)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Оценок пока нет", style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 12.sp))
                }
            } else {
                LazyColumn(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    itemsIndexed(subjects, itemId = { idx, s -> (s.subjectId.takeIf { it != 0L } ?: (s.subject.hashCode().toLong() shl 16) + idx) }) { idx, subj ->
                        val avg = subj.getEffectiveAverage(snapshot.showWeightedGpa)
                        val (sBg, sFg) = WidgetThemeResolver.gpaColors(if (avg > 0.0) avg else 4.0, palette.isDarkActive)
                        Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
                            ExpressiveSegmentedRow(
                                index = idx,
                                count = subjects.size,
                                palette = palette,
                                horizontalPadding = 8.dp,
                                verticalPadding = 5.dp,
                                onClick = openAppTabAction(MainTab.MARKS)
                            ) {
                                Text(
                                    text = subj.subject,
                                    style = TextStyle(color = ColorProvider(palette.active.onSurface), fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                                Spacer(GlanceModifier.width(6.dp))
                                Box(
                                    modifier = GlanceModifier
                                        .cornerRadius(6.dp)
                                        .background(ColorProvider(if (avg > 0.0) sBg else palette.active.surfaceContainerHighest))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (avg > 0.0) String.format(Locale.US, "%.2f", avg) else "—",
                                        style = TextStyle(
                                            color = ColorProvider(if (avg > 0.0) sFg else palette.active.onSurfaceVariant),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarksSubjectsList(snapshot: WidgetSnapshot, palette: WidgetPalette, compact: Boolean) {
    val (gpaBg, gpaFg) = WidgetThemeResolver.gpaColors(snapshot.gpa, palette.isDarkActive)
    val gpaStr = if (snapshot.gpa > 0.0) String.format(Locale.US, "%.2f", snapshot.gpa) else "—"
    val subjects = snapshot.subjects

    ExpressiveWidgetScaffold(
        targetTab = MainTab.MARKS,
        palette = palette,
        outerPadding = if (compact) 10.dp else 12.dp,
        clickableRoot = false
    ) {
        ExpressiveWidgetHeader(
            title = if (compact) "Оценки" else "Успеваемость",
            subtitle = if (compact) null else snapshot.activePeriodTitle,
            palette = palette,
            badgeText = if (compact) gpaStr else "GPA $gpaStr",
            badgeContainerColor = gpaBg,
            badgeContentColor = gpaFg,
            showRefresh = !compact,
            onClick = openAppTabAction(MainTab.MARKS)
        )
        Spacer(GlanceModifier.height(if (compact) 6.dp else 8.dp))

        if (subjects.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight().clickable(openAppTabAction(MainTab.MARKS)),
                contentAlignment = Alignment.Center
            ) {
                Text("Оценок пока нет", style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 12.sp))
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                itemsIndexed(subjects, itemId = { idx, s -> (s.subjectId.takeIf { it != 0L } ?: (s.subject.hashCode().toLong() shl 16) + idx) }) { idx, subj ->
                    val avg = subj.getEffectiveAverage(snapshot.showWeightedGpa)
                    val (sBg, sFg) = WidgetThemeResolver.gpaColors(if (avg > 0.0) avg else 4.0, palette.isDarkActive)
                    Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 3.dp)) {
                        ExpressiveSegmentedRow(
                            index = idx,
                            count = subjects.size,
                            palette = palette,
                            horizontalPadding = if (compact) 8.dp else 12.dp,
                            verticalPadding = if (compact) 6.dp else 8.dp,
                            onClick = openAppTabAction(MainTab.MARKS)
                        ) {
                            Column(modifier = GlanceModifier.defaultWeight()) {
                                Text(
                                    text = subj.subject,
                                    style = TextStyle(
                                        color = ColorProvider(palette.active.onSurface),
                                        fontSize = if (compact) 11.sp else 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                val recentStr = subj.marks.take(6).joinToString(" ") { it.rawValue.ifBlank { it.value.toString() } }
                                if (recentStr.isNotBlank()) {
                                    Text(
                                        text = recentStr,
                                        style = TextStyle(color = ColorProvider(palette.active.onSurfaceVariant), fontSize = 10.sp),
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(GlanceModifier.width(6.dp))
                            Box(
                                modifier = GlanceModifier
                                    .cornerRadius(7.dp)
                                    .background(ColorProvider(if (avg > 0.0) sBg else palette.active.surfaceContainerHighest))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (avg > 0.0) String.format(Locale.US, "%.2f", avg) else subj.finalMark ?: "—",
                                    style = TextStyle(
                                        color = ColorProvider(if (avg > 0.0) sFg else palette.active.onSurfaceVariant),
                                        fontSize = if (compact) 11.sp else 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
