package ru.mesh.expressive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.mesh.expressive.ui.theme.MeshExpressiveTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Профили форм M3 Expressive Loading Indicator:
 * (число лепестков/сторон, основная амплитуда, вторая гармоника для сглаживания граней, сжатие X/Y).
 */
private data class MorphShapeProfile(
    val lobes: Float,
    val amplitude: Float,
    val harmonic2: Float,
    val scaleX: Float,
    val scaleY: Float
)

private val M3_LOADING_SHAPES = listOf(
    MorphShapeProfile(lobes = 10f, amplitude = 0.14f, harmonic2 = 0.02f, scaleX = 1.0f, scaleY = 1.0f),   // Soft burst
    MorphShapeProfile(lobes = 5f, amplitude = 0.08f, harmonic2 = 0.025f, scaleX = 1.0f, scaleY = 1.0f),   // Rounded pentagon
    MorphShapeProfile(lobes = 9f, amplitude = 0.09f, harmonic2 = 0.01f, scaleX = 1.0f, scaleY = 1.0f),    // 9-sided cookie
    MorphShapeProfile(lobes = 2f, amplitude = 0.13f, harmonic2 = 0.02f, scaleX = 1.08f, scaleY = 0.74f),  // Pill / oval
    MorphShapeProfile(lobes = 4f, amplitude = 0.15f, harmonic2 = 0.03f, scaleX = 1.0f, scaleY = 1.0f),    // 4-sided cookie
    MorphShapeProfile(lobes = 7f, amplitude = 0.11f, harmonic2 = 0.015f, scaleX = 1.0f, scaleY = 1.0f)    // 7-sided cookie
)

/**
 * M3 Expressive Contained Loading Indicator (тип 2: 48dp круглый контейнер + 38dp морфящаяся фигура).
 * Использует тактовую пружинную физику M3 Expressive: быстрый морф-импульс с лёгким overshoot
 * и синхронным доворотом на 90° каждые 650 мс.
 */
@Composable
fun ExpressiveContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    isAnimating: Boolean = true,
    pullProgress: Float = 1f,
    containerSize: Dp = 48.dp,
    indicatorSize: Dp = 38.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val morphStepAnim = remember { Animatable(0f) }
    val stepRotationAnim = remember { Animatable(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "m3_loading_base_rot")
    val baseRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "base_rotation"
    )

    LaunchedEffect(isAnimating) {
        if (isAnimating) {
            var step = morphStepAnim.value.toInt()
            while (true) {
                step += 1
                val targetMorph = step.toFloat()
                val targetRot = step * 90f
                val morphJob = launch {
                    morphStepAnim.animateTo(
                        targetValue = targetMorph,
                        animationSpec = spring(
                            dampingRatio = 0.62f,
                            stiffness = 220f
                        )
                    )
                }
                val rotJob = launch {
                    stepRotationAnim.animateTo(
                        targetValue = targetRot,
                        animationSpec = spring(
                            dampingRatio = 0.68f,
                            stiffness = 190f
                        )
                    )
                }
                delay(650L)
                morphJob.join()
                rotJob.join()
            }
        }
    }

    val activePhase = if (isAnimating) morphStepAnim.value else (pullProgress.coerceIn(0f, 1f) * 2f)
    val activeRotation = if (isAnimating) (stepRotationAnim.value + baseRotation) else (pullProgress.coerceIn(0f, 1f) * 180f)

    Box(
        modifier = modifier
            .size(containerSize)
            .shadow(elevation = 3.dp, shape = CircleShape, clip = false)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(indicatorSize)) {
            val count = M3_LOADING_SHAPES.size
            val baseIdx = floor(activePhase).toInt()
            val idx0 = ((baseIdx % count) + count) % count
            val idx1 = (idx0 + 1) % count
            // Не обрезаем overshoot [0..1], чтобы пружина давала живой импульс формы
            val t = activePhase - baseIdx

            val p0 = M3_LOADING_SHAPES[idx0]
            val p1 = M3_LOADING_SHAPES[idx1]

            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseRadius = size.minDimension * 0.37f
            val rotRad = activeRotation * (PI / 180.0)
            val steps = 80
            val path = Path()

            for (i in 0 until steps) {
                val theta = (2.0 * PI * i) / steps
                val r0 = 1f + p0.amplitude * cos(p0.lobes * theta).toFloat() +
                    p0.harmonic2 * cos(2f * p0.lobes * theta).toFloat()
                val r1 = 1f + p1.amplitude * cos(p1.lobes * theta).toFloat() +
                    p1.harmonic2 * cos(2f * p1.lobes * theta).toFloat()
                val r = baseRadius * (r0 + (r1 - r0) * t)
                val sx = p0.scaleX + (p1.scaleX - p0.scaleX) * t
                val sy = p0.scaleY + (p1.scaleY - p0.scaleY) * t

                val lx = r * cos(theta).toFloat() * sx
                val ly = r * sin(theta).toFloat() * sy

                val rx = (lx * cos(rotRad) - ly * sin(rotRad)).toFloat() + cx
                val ry = (lx * sin(rotRad) + ly * cos(rotRad)).toFloat() + cy

                if (i == 0) path.moveTo(rx, ry) else path.lineTo(rx, ry)
            }
            path.close()
            drawPath(path = path, color = indicatorColor)
        }
    }
}

/**
 * Pull-to-refresh для Material3 1.2.x с M3 Expressive Contained Loading Indicator (тип 2).
 *
 * `clipToBounds()` гарантирует, что скрытый в покое индикатор не вылезает поверх соседних
 * элементов (например, вкладок над списком), а `visible` исключает залипание кружка.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressivePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    var startedProgrammatically by remember { mutableStateOf(false) }

    LaunchedEffect(state.isRefreshing) {
        if (state.isRefreshing) {
            if (startedProgrammatically) {
                startedProgrammatically = false
            } else {
                onRefresh()
            }
        }
    }

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            if (!state.isRefreshing) {
                startedProgrammatically = true
                state.startRefresh()
            }
        } else if (state.isRefreshing) {
            delay(250)
            state.endRefresh()
        }
    }

    val isVisible = state.isRefreshing || state.progress > 0.01f
    val targetScale = when {
        state.isRefreshing -> 1f
        state.progress > 0.01f -> state.progress.coerceIn(0.25f, 1f)
        else -> 0f
    }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pull_indicator_scale"
    )

    val density = LocalDensity.current
    val maxOffsetPx = with(density) { 64.dp.toPx() }
    val hiddenOffsetPx = with(density) { (-56).dp.toPx() }
    val rawOffset = if (state.isRefreshing) {
        maxOffsetPx * 0.72f
    } else {
        (hiddenOffsetPx + (maxOffsetPx * 0.72f - hiddenOffsetPx) * state.progress.coerceIn(0f, 1.2f))
    }

    Box(
        modifier = (if (enabled) modifier.nestedScroll(state.nestedScrollConnection) else modifier)
            .clipToBounds()
    ) {
        content()

        if (isVisible || animatedScale > 0.02f) {
            ExpressiveContainedLoadingIndicator(
                isAnimating = state.isRefreshing,
                pullProgress = state.progress,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = rawOffset
                        scaleX = animatedScale
                        scaleY = animatedScale
                        alpha = animatedScale.coerceIn(0f, 1f)
                    }
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF121212)
@Composable
private fun M3ContainedLoadingIndicatorDarkPreview() {
    MeshExpressiveTheme(darkTheme = true, accentId = "MONOCHROME") {
        Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            ExpressiveContainedLoadingIndicator(isAnimating = false, pullProgress = 0.35f)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFDFDFD)
@Composable
private fun M3ContainedLoadingIndicatorLightPreview() {
    MeshExpressiveTheme(darkTheme = false, accentId = "MONOCHROME") {
        Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            ExpressiveContainedLoadingIndicator(isAnimating = false, pullProgress = 0.35f)
        }
    }
}
