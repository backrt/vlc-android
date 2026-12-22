package org.videolan.television.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

internal const val APK_MIME = "application/vnd.android.package-archive"
private const val INSTALL_PACKAGES = "android.permission.INSTALL_PACKAGES"

internal data class InstallerIntent(
    val action: String,
    val data: String,
    val type: String? = null,
    val flags: Int = 0,
    val clipUri: String? = null,
    val needsInstallPermission: Boolean = false,
) {
    fun androidIntent(): Intent = Intent(action).apply {
        val uri = Uri.parse(this@InstallerIntent.data)
        if (this@InstallerIntent.type == null) data = uri else setDataAndType(uri, this@InstallerIntent.type)
        addFlags(this@InstallerIntent.flags)
        this@InstallerIntent.clipUri?.let { clipData = ClipData.newRawUri(UPDATE_APK_NAME, Uri.parse(it)) }
    }
}

internal object AppInstaller {
    fun authorized(sdk: Int, canInstall: () -> Boolean): Boolean = sdk < 26 || canInstall()

    fun authorized(activity: Activity): Boolean =
        authorized(Build.VERSION.SDK_INT) { activity.packageManager.canRequestPackageInstalls() }

    fun permissionIntent(packageName: String) =
        InstallerIntent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName")

    @Suppress("DEPRECATION")
    fun installIntents(packageName: String, channel: String, key: String): List<InstallerIntent> {
        val uri = "content://$packageName.updates/$channel/$key/$UPDATE_APK_NAME"
        val view = InstallerIntent(Intent.ACTION_VIEW, uri, APK_MIME, Intent.FLAG_GRANT_READ_URI_PERMISSION,
            uri, needsInstallPermission = true)
        return listOf(view.copy(action = Intent.ACTION_INSTALL_PACKAGE, needsInstallPermission = false), view)
    }

    fun resumeAfterPermission(pendingKey: String?, verifiedKey: String?, authorized: Boolean): Boolean =
        authorized && pendingKey != null && pendingKey == verifiedKey

    fun systemHandler(flags: Int, exported: Boolean, enabled: Boolean, meetsPermission: Boolean): Boolean =
        exported && enabled && meetsPermission &&
            flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

    fun launch(activity: Activity, channel: String, key: String) {
        val manager = activity.packageManager
        val directed = installIntents(activity.packageName, channel, key).flatMap { request ->
            val intent = request.androidIntent()
            manager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).mapNotNull { candidate ->
                val info = candidate.activityInfo ?: return@mapNotNull null
                val application = info.applicationInfo ?: return@mapNotNull null
                val permitted = !request.needsInstallPermission ||
                    manager.checkPermission(INSTALL_PACKAGES, info.packageName) == PackageManager.PERMISSION_GRANTED
                if (systemHandler(application.flags, info.exported, info.enabled && application.enabled, permitted))
                    Intent(intent).setComponent(ComponentName(info.packageName, info.name)) else null
            }
        }
        launchFirst(directed, activity::startActivity)
    }

    internal fun <T> launchFirst(candidates: List<T>, launch: (T) -> Unit) {
        for (candidate in candidates) {
            try {
                launch(candidate)
                return
            } catch (_: ActivityNotFoundException) {
                // The handler may have been disabled since package resolution.
            } catch (_: SecurityException) {
                // Try the next explicitly resolved system installer.
            }
        }
        throw ActivityNotFoundException("No system APK installer available")
    }
}
