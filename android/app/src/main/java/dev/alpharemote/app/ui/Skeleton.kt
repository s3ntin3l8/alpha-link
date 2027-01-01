package dev.alpharemote.app.ui

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import dev.alpharemote.app.ui.theme.Line

@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    SkeletonFill(modifier, shape, rememberSkeletonPulse())
}

@Composable
fun HistogramSkeleton(modifier: Modifier = Modifier) {
    val heights = listOf(0.38f, 0.62f, 0.48f, 0.80f, 0.54f, 0.70f, 0.42f, 0.58f, 0.34f, 0.66f, 0.46f, 0.74f)
    val pulse = rememberSkeletonPulse()
    Row(
        modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEach { height ->
            SkeletonFill(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(height),
                RoundedCornerShape(2.dp),
                pulse,
            )
        }
    }
}

@Composable
private fun SkeletonFill(
    modifier: Modifier,
    shape: Shape,
    pulse: SkeletonPulse,
) {
    Box(
        modifier
            .clip(shape)
            .graphicsLayer { alpha = pulse.alpha() }
            .background(Line),
    )
}

private class SkeletonPulse(
    private val reduced: Boolean,
    private val animated: State<Float>,
) {
    fun alpha(): Float = if (reduced) 0.9f else animated.value
}

@Composable
private fun rememberSkeletonPulse(): SkeletonPulse {
    val inspection = LocalInspectionMode.current
    val context = LocalContext.current
    val motionScale = remember {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }
    val pulse = rememberInfiniteTransition(label = "skeleton")
    val animated = pulse.animateFloat(
        initialValue = 0.62f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeleton-alpha",
    )
    val reduced = inspection || motionScale == 0f
    return remember(reduced, animated) { SkeletonPulse(reduced, animated) }
}

@Composable
fun LiveViewSkeleton(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Color.Black)) {
        SkeletonBlock(Modifier.fillMaxSize(), shape = RoundedCornerShape(0.dp))
    }
}
