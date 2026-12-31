/*****************************************************************************
 * AccessControl.kt
 *
 * Copyright © 2021 VLC authors and VideoLAN
 *
 * This program is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation; either version 2.1 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 */

package org.videolan.vlc.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.videolan.resources.AppContextProvider
import org.videolan.resources.util.getPackageInfoCompat
import org.videolan.vlc.BuildConfig
import org.videolan.vlc.R
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException

private const val TAG = "VLC/AccessControl"

data class CertInfo(val name: String, val keys: List<String>)

object AccessControl {
    private val certificateAllowList by lazy { runBlocking { loadAuthorizedKeys() } }

    // Never cache authorization by uid. Shared uids can have multiple packages and uids are reused.
    fun isAuthorized(callingUid: Int, clientPackageName: String? = null): Boolean {
        if (callingUid == Process.myUid() || callingUid == Process.SYSTEM_UID) return true
        val ctx = AppContextProvider.appContext
        return try {
            val pkg = getCallingPackage(ctx, callingUid, clientPackageName) ?: return false
            if (ctx.packageManager.checkSignatures("android", pkg) == PackageManager.SIGNATURE_MATCH)
                return true
            val keys = certificateAllowList[pkg]?.keys ?: return false
            val signature = getSignature(ctx, pkg) ?: return false
            keys.any { it.equals(signature, ignoreCase = true) }
        } catch (_: SecurityException) {
            false
        }
    }

    fun getCallingPackage(ctx: Context, callingUid: Int, clientPackageName: String? = null): String? {
        val packages = ctx.packageManager.getPackagesForUid(callingUid) ?: return null
        return if (clientPackageName == null) packages.firstOrNull()
        else clientPackageName.takeIf { it.isNotBlank() && it in packages }
    }

    /**
     * Read authorized keys into memory. Keys are stored in a JSON data file.
     */
    private suspend fun loadAuthorizedKeys(): Map<String, CertInfo> {
        return withContext(Dispatchers.IO) {
            val certificateAllowList = mutableMapOf<String, CertInfo>()
            val jsonData = AppContextProvider.appResources.openRawResource(R.raw.authorized_keys).bufferedReader().use {
                it.readText()
            }
            val signatures = JSONArray(jsonData)
            for (i in 0 until signatures.length()) {
                val s = signatures[i] as JSONObject
                val keys = s.getJSONArray("keys")
                val keyList = arrayListOf<String>()
                for (j in 0 until keys.length()) {
                    val key = keys.getJSONObject(j)
                    if (BuildConfig.DEBUG || key.optBoolean("release")) keyList.add(key.getString("keyId"))
                }
                val name = s.getString("name")
                val packageName = s.getString("package")
                certificateAllowList[packageName] = CertInfo(name, keyList)
            }
            certificateAllowList
        }
    }

    @Suppress("deprecation")
    private fun getSignature(ctx: Context, callingPackage: String): String? {
        try {
            val packageInfo = ctx.packageManager.getPackageInfoCompat(callingPackage, PackageManager.GET_SIGNATURES)
            val signatures = packageInfo.signatures
            if (signatures != null && signatures.size == 1) {
                return genSigSha256(signatures[0].toByteArray())
            }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.e(TAG, "Calling package name not found: $callingPackage", e)
        }
        return null
    }

    private fun genSigSha256(certificate: ByteArray): String? {
        try {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(certificate)
            return md.digest().joinToString(":") { String.format("%02x", it) }
        } catch (e: NoSuchAlgorithmException) {
            Log.e(TAG, "Message digest algorithm SHA-256 not found", e)
        }
        return null
    }
}
