package org.videolan.television.update

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.DataInputStream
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
        val expected = release.artifact
        val mismatch = when {
            packageName != own.packageName || packageName != release.packageName ->
                "field=packageName actual=$packageName installed=${own.packageName} expected=${release.packageName}"
            versionCode != expected.versionCode || versionCode <= own.versionCode ->
                "field=versionCode actual=$versionCode installed=${own.versionCode} expected=${expected.versionCode}"
            versionName != release.versionName -> "field=versionName empty=${versionName.isEmpty()}"
            minSdk != expected.minSdk || minSdk !in 1..own.sdk ->
                "field=minSdk actual=$minSdk expected=${expected.minSdk} device=${own.sdk}"
            signer != own.signer || signer != release.signer ->
                "field=signingCertificateSha256 actual=${signer.take(8)} installed=${own.signer.take(8)} expected=${release.signer.take(8)}"
            expected.abi?.let { it !in abis || it !in own.abis } == true ||
                abis.isNotEmpty() && own.abis.none(abis::contains) -> "field=abi apkAbisEmpty=${abis.isEmpty()}"
            else -> return
        }
        throw incompatible(mismatch)
    }

    companion object {
        fun installed(context: Context): InstalledApp {
            val sdk = Build.VERSION.SDK_INT
            val own = context.packageManager.getPackageInfo(context.packageName, signingFlags(sdk))
            return InstalledApp(context.packageName, own.actualVersionCode(sdk), own.versionName.orEmpty(),
                sdk, Build.SUPPORTED_ABIS.toList(), own.signerHash(sdk))
        }

        fun read(manager: PackageManager, file: File, sdk: Int = Build.VERSION.SDK_INT): ApkIdentity {
            val info = try {
                manager.getPackageArchiveInfo(file.absolutePath, signingFlags(sdk))
            } catch (error: Exception) {
                throw incompatible("field=archiveInfo readFailed=true device=$sdk", error)
            } ?: throw incompatible("field=archiveInfo missing=true device=$sdk")
            val signer = info.signerHash(sdk)
            val versionCode = info.actualVersionCode(sdk)
            return try {
                ZipFile(file).use { zip ->
                    val abis = zip.entries().asSequence().mapNotNull { entry ->
                        val path = entry.name.split('/')
                        path.getOrNull(1)?.takeIf { path.size == 3 && path[0] == "lib" && path[2].endsWith(".so") }
                    }.toSet()
                    ApkIdentity(info.packageName.orEmpty(), versionCode, info.versionName.orEmpty(), info.archiveMinSdk(zip, sdk), signer, abis)
                }
            } catch (failure: UpdateFailure) {
                throw failure
            } catch (error: IOException) {
                throw incompatible("field=archiveZip readFailed=true packageName=${info.packageName} versionCode=$versionCode", error)
            }
        }

        @SuppressLint("NewApi") // API 23 and missing OEM archive metadata use the signed binary manifest.
        private fun PackageInfo.archiveMinSdk(zip: ZipFile, sdk: Int): Int {
            val reported = if (sdk >= 24) applicationInfo?.minSdkVersion else null
            if (reported != null && reported > 0) return reported
            try {
                val entry = zip.getEntry("AndroidManifest.xml") ?: throw IOException("APK manifest missing")
                if (entry.size !in 8..(2 * 1024 * 1024).toLong()) throw IOException("Invalid APK manifest size")
                val bytes = zip.getInputStream(entry).use { input ->
                    val data = ByteArray(entry.size.toInt())
                    DataInputStream(input).readFully(data)
                    if (input.read() != -1) throw IOException("Unexpected APK manifest size")
                    data
                }
                return binaryMinSdk(bytes)
            } catch (error: Exception) {
                throw incompatible("field=minSdk readFailed=true reported=$reported packageName=$packageName", error)
            }
        }

        @Suppress("DEPRECATION")
        private fun signingFlags(sdk: Int): Int = if (sdk >= 28) {
            // Android 9's archive parser only collects certificates when GET_SIGNATURES is set.
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else PackageManager.GET_SIGNATURES

        @SuppressLint("NewApi") // The caller supplies the device SDK.
        @Suppress("DEPRECATION")
        private fun PackageInfo.actualVersionCode(sdk: Int): Long =
            if (sdk >= 28) longVersionCode else versionCode.toLong()

        @SuppressLint("NewApi") // The caller supplies the device SDK.
        @Suppress("DEPRECATION")
        private fun PackageInfo.signerHash(sdk: Int): String {
            val modern = if (sdk >= 28) signingInfo else null
            val contents = modern?.apkContentsSigners
            val multiple = modern?.hasMultipleSigners() == true || (contents?.size ?: 0) > 1
            val signer = when {
                multiple -> null
                !contents.isNullOrEmpty() -> contents.single()
                else -> modern?.signingCertificateHistory?.lastOrNull()
                    // Legacy signatures may report the oldest certificate for a rotated key.
                    ?: signatures?.singleOrNull()?.takeUnless { modern?.hasPastSigningCertificates() == true }
            } ?: throw incompatible(
                "field=signingCertificateSha256 packageName=$packageName signingInfoMissing=${modern == null} " +
                    "contentsSignersEmpty=${contents.isNullOrEmpty()} legacySignersEmpty=${signatures.isNullOrEmpty()} multipleSigners=$multiple",
            )
            val hash = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
            return hash.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }

        private fun incompatible(details: String, cause: Exception? = null) =
            UpdateFailure(UpdateError.INCOMPATIBLE, "APK identity check failed $details", cause)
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
