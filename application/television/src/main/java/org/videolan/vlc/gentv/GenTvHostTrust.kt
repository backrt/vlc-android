package org.videolan.vlc.gentv

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

/** Eligibility for public shortcuts only. Recheck every message, including reused bindings. */
internal object GenTvHostTrust {
    private const val OFFICIAL = "com.gentv.tv"
    private val homeCategories = listOf(
        Intent.CATEGORY_HOME, "android.intent.category.COMMON_HOME", "android.intent.category.HOME.CC",
    )

    // Prime the platform package cache during binding, never cache an authorization decision.
    fun prepare(pm: PackageManager) {
        packageInfo(pm, OFFICIAL)
    }

    @Suppress("DEPRECATION")
    private fun packageInfo(pm: PackageManager, name: String): PackageInfo? = try {
        pm.getPackageInfo(name, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    @Suppress("DEPRECATION")
    fun accepts(pm: PackageManager, uid: Int): Boolean {
        if (uid <= 0) return false
        return try {
            val packages = pm.getPackagesForUid(uid) ?: return false
            if (packages.size != 1) return false
            val name = packages[0]
            if (name.isNullOrEmpty()) return false
            val info = packageInfo(pm, name) ?: return false
            val app = info.applicationInfo ?: return false
            if (!app.enabled || app.uid != uid || info.sharedUserId != null) return false
            name == OFFICIAL || homeCategories.any { category ->
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0).any component@{ match ->
                    val activity = match.activityInfo ?: return@component false
                    if (!activity.exported || activity.packageName != name || activity.name.isNullOrEmpty()) return@component false
                    when (pm.getComponentEnabledSetting(ComponentName(name, activity.name))) {
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> activity.enabled
                        else -> false
                    }
                }
            }
        } catch (_: RuntimeException) {
            // A package may disappear or become invisible between PackageManager calls.
            false
        }
    }
}
