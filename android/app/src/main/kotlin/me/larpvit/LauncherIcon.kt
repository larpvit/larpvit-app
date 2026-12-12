package me.larpvit

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import me.larpvit.design.Accent

/**
 * The launcher icon follows the accent: one activity-alias per accent (`.IconRed`,
 * `.IconBlue`…), exactly one enabled. Android closes a window opened through an icon the
 * moment that icon is turned off, so the switch waits until no screen of the app is showing.
 */
object LauncherIcon {
    @Volatile private var started = 0
    @Volatile private var pending: Accent? = null

    fun watch(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started++ }
            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0 && !activity.isChangingConfigurations) pending?.let { pending = null; switch(app, it) }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun apply(context: Context, accent: Accent) {
        if (started > 0) pending = accent else { pending = null; switch(context, accent) }
    }

    private fun alias(context: Context, a: Accent) = ComponentName(context.packageName, "me.larpvit.Icon${a.name}")

    private fun switch(context: Context, accent: Accent) {
        val pm = context.packageManager
        // The new icon on before the old one off, so there's never none.
        Accent.entries.sortedByDescending { it == accent }.forEach { a ->
            val want = if (a == accent) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching {
                if (pm.getComponentEnabledSetting(alias(context, a)) != want) {
                    pm.setComponentEnabledSetting(alias(context, a), want, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }
}
