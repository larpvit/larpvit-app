package me.larpvit.design

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

object RisoMotion {
    /** Small UI moves: a tile sinking, a bar filling, a toggle. */
    fun <T> quick() = spring<T>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)

    /** Something arriving: a sheet, a block that changed. */
    fun <T> settle() = spring<T>(dampingRatio = 0.8f, stiffness = 380f)
}

/** Your Less motion setting: true for less, false for full, null to follow the phone. */
val LocalLessMotion = staticCompositionLocalOf<Boolean?> { null }

/** Your Haptics setting: false for none, null to follow the phone's touch feedback. */
val LocalHapticsOn = staticCompositionLocalOf<Boolean?> { null }

/**
 * False with Less motion on, or, following the phone, when its animation scale is 0
 * ("Remove animations"). Every animation checks this and snaps to its end instead.
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    LocalLessMotion.current?.let { return !it }
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}
