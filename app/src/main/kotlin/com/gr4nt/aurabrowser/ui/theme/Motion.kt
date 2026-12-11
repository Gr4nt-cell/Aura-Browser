package com.gr4nt.aurabrowser.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/** Spring curves used everywhere, tuned to feel close to the system's fluid motion. */
object Springs {
    fun <T> smooth(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 420f)
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.68f, stiffness = 380f)
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f)
    val offset: SpringSpec<IntOffset> = spring(dampingRatio = 0.82f, stiffness = 420f)
    val size: SpringSpec<IntSize> = spring(dampingRatio = 0.86f, stiffness = 420f)
}
