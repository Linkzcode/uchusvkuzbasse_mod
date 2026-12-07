package ru.mesh.expressive.ui.components

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
fun rememberDiaryFlingBehavior(): FlingBehavior {
    val platformFling = ScrollableDefaults.flingBehavior()
    return remember(platformFling) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float =
                with(platformFling) { performFling(initialVelocity * 0.85f) }
        }
    }
}
