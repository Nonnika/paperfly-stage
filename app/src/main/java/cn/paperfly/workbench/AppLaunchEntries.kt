package cn.paperfly.workbench

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager

/** Looks up effective launch entries while leaving the saved component and window ID intact. */
internal object AppLaunchEntries {
    @JvmStatic
    fun launcherIntent(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    @JvmStatic
    fun isPublicEntry(info: ActivityInfo?): Boolean =
        // These PackageManager queries already apply the user's enabled overrides.
        // ActivityInfo.enabled can still describe the alias's manifest default.
        info != null && info.packageName != null && info.name != null &&
            info.applicationInfo != null && info.applicationInfo.enabled && info.exported

    @JvmStatic
    fun find(packages: PackageManager, saved: ComponentName?): ActivityInfo? {
        if (saved == null) return null
        try {
            try {
                val info = packages.getActivityInfo(saved, 0)
                return if (isPublicEntry(info)) info else null
            } catch (unavailable: PackageManager.NameNotFoundException) {
                // A package update or an icon change can retire the saved entry.
                val launchers = launcherIntent().setPackage(saved.packageName)
                for (result in packages.queryIntentActivities(launchers, 0)) {
                    val info = result.activityInfo
                    if (isPublicEntry(info) && saved.packageName == info.packageName) return info
                }
            }
        } catch (unavailable: RuntimeException) {
            // Treat a failed package lookup as temporarily unavailable, including during updates.
        }
        return null
    }

    @JvmStatic
    fun component(info: ActivityInfo): ComponentName = ComponentName(info.packageName, info.name)

    @JvmStatic
    fun label(packages: PackageManager, info: ActivityInfo): String {
        try {
            val label = info.loadLabel(packages)
            if (label != null && label.isNotEmpty()) return label.toString()
        } catch (unavailable: RuntimeException) {
            // Label resources can change while an app is updating.
        }
        return info.packageName
    }
}
