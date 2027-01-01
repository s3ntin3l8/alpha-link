package dev.alpharemote.app.ui

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay

@Composable
fun rememberReducedMotion(): Boolean {
    val inspection = LocalInspectionMode.current
    val context = LocalContext.current
    var motionScale by remember {
        mutableFloatStateOf(
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ),
        )
    }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                motionScale = Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                )
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return inspection || motionScale == 0f
}

@Composable
fun rememberPressScale(pressed: Boolean, pressedScale: Float = 0.96f): Float {
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) pressedScale else 1f,
        animationSpec = tween(durationMillis = if (pressed) 80 else 140),
        label = "press-scale",
    )
    return scale
}

@Composable
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = rememberPressScale(pressed && enabled, pressedScale)
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun Modifier.pressClick(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return pressScale(interaction, enabled)
        .clickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = LocalIndication.current,
            role = Role.Button,
            onClick = onClick,
        )
}

@Composable
fun rememberShotFlash(shotKey: Any?): Float {
    val reduced = rememberReducedMotion()
    var seen by remember { mutableStateOf(false) }
    var previous by remember { mutableStateOf(shotKey) }
    var flashing by remember { mutableStateOf(false) }
    LaunchedEffect(shotKey) {
        if (!seen) {
            seen = true
            previous = shotKey
            return@LaunchedEffect
        }
        val changed = shotKey != null && shotKey != previous
        previous = shotKey
        if (!changed || reduced) return@LaunchedEffect
        flashing = true
        delay(90)
        flashing = false
    }
    val alpha by animateFloatAsState(
        targetValue = if (flashing && !reduced) 1f else 0f,
        animationSpec = if (flashing || reduced) snap() else tween(durationMillis = 160),
        label = "shot-flash",
    )
    return alpha
}

@Composable
fun rememberStepTicker(step: Int): (Int) -> Unit {
    val view = LocalView.current
    val last = remember { mutableIntStateOf(step) }
    val committed = remember { mutableIntStateOf(step) }
    SideEffect {
        if (step != committed.intValue) {
            committed.intValue = step
            last.intValue = step
        }
    }
    return { next ->
        if (next != last.intValue) {
            view.stepTick()
            last.intValue = next
        }
    }
}

fun View.touchTick() {
    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
}

fun View.confirmTick() {
    val type = if (Build.VERSION.SDK_INT >= 30) {
        HapticFeedbackConstants.CONFIRM
    } else {
        HapticFeedbackConstants.CONTEXT_CLICK
    }
    performHapticFeedback(type)
}

fun View.stepTick() {
    val type = if (Build.VERSION.SDK_INT >= 34) {
        HapticFeedbackConstants.SEGMENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    performHapticFeedback(type)
}

fun View.lockTick() {
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
}
