package ru.mesh.expressive.ui.widgets

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Adaptive layout classes mapped directly from real launcher widget dimensions via SizeMode.Exact.
 */
enum class WidgetLayoutMode {
    COMPACT_ROW,     // 2x1: width < 215dp, height < 100dp
    WIDE_STRIP,      // 3x1 / 4x1: width >= 215dp, height < 100dp
    SQUARE_OR_TALL,  // 2x2 / 2x3 / 2x4: width < 215dp, height >= 100dp (1 column + scroll)
    MEDIUM_WIDE,     // 3x2: width 215..275dp, height 100..185dp (1 column header + scroll)
    WIDE_SPLIT,      // 4x2: width >= 275dp, height 100..185dp (2 columns with scroll)
    EXPANDED         // 3x3 / 4x3 / 4x4: width >= 215dp, height >= 185dp (full header + scroll)
}

object WidgetBreakpoints {
    fun resolveMode(size: DpSize): WidgetLayoutMode {
        val w = size.width
        val h = size.height
        return when {
            h < 100.dp && w < 215.dp -> WidgetLayoutMode.COMPACT_ROW
            h < 100.dp -> WidgetLayoutMode.WIDE_STRIP
            w < 215.dp -> WidgetLayoutMode.SQUARE_OR_TALL
            h >= 185.dp -> WidgetLayoutMode.EXPANDED
            w < 275.dp -> WidgetLayoutMode.MEDIUM_WIDE
            else -> WidgetLayoutMode.WIDE_SPLIT
        }
    }
}
