package org.videolan.television.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile

internal data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val minSdk: Int,
    val signer: String,
    val abis: Set<String> = emptySet(),
) {
    fun verify(own: InstalledApp, release: AppUpdateManifest) {
        if (packageName != own.packageName || packageName != release.packageName ||
            versionCode != release.artifact.versionCode || versionCode <= own.versionCode ||
            versionName != release.versionName || minSdk != release.artifact.minSdk || minSdk > own.sdk ||
            signer != own.signer || signer != release.signer ||
            release.artifact.abi?.let { it !in abis || it !in own.abis } == true ||
            abis.isNotEmpty() && own.abis.none(abis::contains)
        ) throw UpdateFailure(UpdateError.INCOMPATIBLE, "APK identity does not match this installation")
    }

    companion object {
        fun installed(context: Context): InstalledApp {
            val own = context.packageManager.getPackageInfo(context.packageName, signingFlags())
            return InstalledApp(context.packageName, own.actualVersionCode(), own.versionName.orEmpty(),
                Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList(), own.signerHash())
        }

        fun read(context: Context, file: File): ApkIdentity {
            try {
                val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, signingFlags())
                    ?: throw IOException("Android could not parse the signed APK")
                val application = info.applicationInfo ?: throw IOException("APK has no application info")
                return ZipFile(file).use { zip ->
                    val minSdk = if (Build.VERSION.SDK_INT >= 24) application.minSdkVersion else {
                        val entry = zip.getEntry("AndroidManifest.xml") ?: throw IOException("APK manifest missing")
                        // API 23 exposes no PackageManager field for an archive's declared minimum.
                        if (entry.size !in 8..(2 * 1024 * 1024).toLong()) throw IOException("Invalid APK manifest size")
                        val bytes = zip.getInputStream(entry).use { input ->
                            val data = ByteArray(entry.size.toInt())
                            java.io.DataInputStream(input).readFully(data)
                            if (input.read() != -1) throw IOException("Unexpected APK manifest size")
                            data
                        }
                        binaryMinSdk(bytes)
                    }
                    val abis = zip.entries().asSequence().mapNotNull { entry ->
                        val path = entry.name.split('/')
                        path.getOrNull(1)?.takeIf { path.size == 3 && path[0] == "lib" && path[2].endsWith(".so") }
                    }.toSet()
                    ApkIdentity(info.packageName, info.actualVersionCode(), info.versionName.orEmpty(),
                        minSdk, info.signerHash(), abis)
                }
            } catch (invalid: Exception) {
                throw UpdateFailure(UpdateError.INCOMPATIBLE, "Invalid signed APK identity", invalid)
            }
        }

        @Suppress("DEPRECATION")
        private fun signingFlags(): Int =
            if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

        @Suppress("DEPRECATION")
        private fun PackageInfo.actualVersionCode(): Long =
            if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

        @Suppress("DEPRECATION")
        private fun PackageInfo.signerHash(): String {
            val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
            val signer = signers?.singleOrNull() ?: throw SecurityException("A single current APK signer is required")
            val hash = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
            return hash.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }
}

/** Read the typed minSdkVersion attribute from the binary Android manifest on API 23. */
internal fun binaryMinSdk(bytes: ByteArray): Int {
    require(bytes.size >= 8)
    val xml = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun shortAt(offset: Int) = xml.getShort(offset).toInt() and 0xffff
    fun intAt(offset: Int) = xml.getInt(offset)
    require(shortAt(0) == 0x0003 && shortAt(2) == 8 && intAt(4) == bytes.size)
    var pool: ManifestStringPool? = null
    var minSdkName = -1
    var cursor = 8
    var depth = 0
    var minimum: Int? = null
    while (cursor <= bytes.size - 8) {
        val kind = shortAt(cursor)
        val header = shortAt(cursor + 2)
        val size = intAt(cursor + 4)
        require(header in 8..size && size <= bytes.size - cursor)
        when (kind) {
            0x0001 -> {
                require(pool == null)
                pool = ManifestStringPool(xml, cursor, header, size)
            }
            0x0180 -> { // Resource ID table, indexed by attribute name's string-pool index.
                require(header == 8 && size % 4 == 0)
                for (index in 0 until (size - header) / 4) {
                    if (intAt(cursor + header + index * 4) == android.R.attr.minSdkVersion) {
                        require(minSdkName < 0)
                        minSdkName = index
                    }
                }
            }
            0x0102 -> { // Start-element node; attributes start relative to its extension.
                require(header == 16 && size >= header + 20)
                val extension = cursor + header
                val start = shortAt(extension + 8)
                val stride = shortAt(extension + 10)
                val count = shortAt(extension + 12)
                require(start >= 20 && stride >= 20 && start <= size - header &&
                    count <= (size - header - start) / stride)
                val strings = checkNotNull(pool)
                if (depth == 1 && minSdkName >= 0 && strings.matches(intAt(extension + 4), "uses-sdk")) {
                    for (index in 0 until count) {
                        val attr = extension + start + index * stride
                        if (intAt(attr + 4) == minSdkName && strings.matches(intAt(attr), ANDROID_NAMESPACE)) {
                            require(minimum == null && shortAt(attr + 12) == 8 && bytes[attr + 15].toInt() in 0x10..0x11)
                            minimum = intAt(attr + 16)
                        }
                    }
                }
                depth++
            }
            0x0103 -> {
                require(depth > 0)
                depth--
            }
        }
        cursor += size
    }
    require(cursor == bytes.size && depth == 0)
    return minimum ?: 1
}

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

private class ManifestStringPool(
    private val xml: ByteBuffer,
    private val offset: Int,
    private val header: Int,
    private val size: Int,
) {
    private val limit = offset + size
    private val count: Int
    private val start: Int
    private val utf8: Boolean

    init {
        require(header >= 28)
        count = xml.getInt(offset + 8)
        val stringsOffset = xml.getInt(offset + 20)
        require(count in 0..(size - header) / 4 && stringsOffset in (header + count * 4)..size)
        start = offset + stringsOffset
        utf8 = xml.getInt(offset + 16) and 0x100 != 0
    }

    fun matches(index: Int, ascii: String): Boolean {
        if (index !in 0 until count) return false
        val relative = xml.getInt(offset + header + index * 4)
        if (relative !in 0 until limit - start) return false
        val at = start + relative
        // Both queried names are short ASCII strings, so their lengths use one code unit.
        if (utf8) {
            if (limit - at < ascii.length + 3 || xml.get(at).toInt() != ascii.length ||
                xml.get(at + 1).toInt() != ascii.length || xml.get(at + 2 + ascii.length).toInt() != 0) return false
            return ascii.indices.all { xml.get(at + 2 + it).toInt() == ascii[it].code }
        }
        if (limit - at < ascii.length * 2 + 4 || xml.getShort(at).toInt() != ascii.length ||
            xml.getShort(at + 2 + ascii.length * 2).toInt() != 0) return false
        return ascii.indices.all { xml.getShort(at + 2 + it * 2).toInt() == ascii[it].code }
    }
}
