package io.github.sudantha1.nexus.ui.theme

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import io.github.sudantha1.nexus.core.model.AnimationMode

@Immutable
data class PerformanceProfile(
    val isLowRamDevice: Boolean,
    val isBatterySaverOn: Boolean,
    val reducedAnimations: Boolean,
    val useOpaqueSurfacesForGpuSaving: Boolean,
) {
    val transitionDurationMs: Int
        get() = if (reducedAnimations) 0 else 180
}

val LocalPerformanceProfile = staticCompositionLocalOf {
    PerformanceProfile(
        isLowRamDevice = false,
        isBatterySaverOn = false,
        reducedAnimations = false,
        useOpaqueSurfacesForGpuSaving = false,
    )
}

@Composable
fun rememberPerformanceProfile(animationMode: AnimationMode): PerformanceProfile {
    val context = LocalContext.current
    val isLowRam = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }

    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    var isPowerSave by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }

    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                isPowerSave = powerManager?.isPowerSaveMode == true
            }
        }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val systemAnimDisabled = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            !ValueAnimator.areAnimatorsEnabled()
        } else {
            false
        }
    }

    val shouldReduce = when (animationMode) {
        AnimationMode.FULL -> false
        AnimationMode.MINIMAL -> true
        AnimationMode.AUTO -> isLowRam || isPowerSave || systemAnimDisabled
    }

    return remember(isLowRam, isPowerSave, shouldReduce) {
        PerformanceProfile(
            isLowRamDevice = isLowRam,
            isBatterySaverOn = isPowerSave,
            reducedAnimations = shouldReduce,
            useOpaqueSurfacesForGpuSaving = isLowRam || isPowerSave,
        )
    }
}
