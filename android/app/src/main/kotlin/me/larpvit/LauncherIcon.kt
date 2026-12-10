package me.larpvit

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import me.larpvit.design.Accent

/**
 * The launcher icon follows the accent: one activity-alias per accent (`.IconRed`,
 * `.IconBlue`…), exactly one enabled. Switching keeps the app running.
 */
object LauncherIcon {
    private fun alias(context: Context, a: Accent) = ComponentName(context.packageName, "me.larpvit.Icon${a.name}")

    fun apply(context: Context, accent: Accent) {
        val pm = context.packageManager
        Accent.entries.forEach { a ->
            val want = if (a == accent) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching {
                if (pm.getComponentEnabledSetting(alias(context, a)) != want) {
                    pm.setComponentEnabledSetting(alias(context, a), want, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }
}
