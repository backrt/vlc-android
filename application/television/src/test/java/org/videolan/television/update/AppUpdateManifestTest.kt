package org.videolan.television.update

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Suppress("DEPRECATION")
class AppUpdateManifestTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun dynamicMirrorPrefixesNormalizeAndFilterWithoutChangingApkIdentity() {
        val values = listOf(
            "https://GH-PROXY.ORG", "https://gh-proxy.org/", "https://mirror.example.org/update",
            "http://mirror.example.org/", "https://127.0.0.1/", "https://10.0.0.1/", "https://[::1]/",
            "https://test.localhost/", "https://proxy.internal/", "https://mirror.example.org:443/",
            "https://user@mirror.example.org/", "https://mirror.example.org/?token=1", "https://mirror.example.org/#top",
            "https://mirror.example.org/../", "https://mirror.example.org/%2e/", "https://mirror.example.org//path/",
            "https://mirror.example.org/https://github.com/", " https://mirror.example.org/",
        )
        val mirrors = JsonArray(values.map(::JsonPrimitive) + JsonPrimitive(123))
        val release = AppUpdateManifest.parse(updateJson("mirrorPrefixes" to mirrors), installed)
        assertEquals(listOf("https://gh-proxy.org/", "https://mirror.example.org/update/"), release.mirrorPrefixes)
        val old = AppUpdateManifest.parse(updateJson("mirrorPrefixes" to JsonPrimitive("invalid shape")), installed)
        assertTrue(old.mirrorPrefixes.isEmpty())
        assertTrue(release.sameApk(old))
        validateManifestContinuity(release, old)
    }

    @Test fun acceptsVlcVersionNamesAndOptionalNotes() {
        for (name in listOf("3.80.0", "3.80.0-Alpha-7", "3.80.0 Alpha 7")) {
            val parsed = AppUpdateManifest.parse(updateJson(
                "versionName" to JsonPrimitive(name), "releaseNotes" to JsonPrimitive("修正播放\n第二行"),
                "minSupportedVersionCode" to JsonPrimitive(102),
            ), installed)
            assertEquals(name, parsed.versionName)
            assertEquals("修正播放\n第二行", parsed.notes)
            assertTrue(parsed.required)
            assertFalse(AppUpdateManifest.parse(parsed.json, installed.copy(versionCode = 106)).required)
        }
    }

    @Test fun selectsByDeviceAbiAndUsesEachApksVersionCodeAndMinSdk() {
        val variants = JsonObject(mapOf(
            "arm64-v8a" to variant("arm64-v8a", 108, 29),
            "armeabi-v7a" to variant("armeabi-v7a", 107, 23),
        ))
        val body = updateJson("abis" to variants)
        val first = AppUpdateManifest.parse(body, installed).artifact
        assertEquals("arm64-v8a", first.abi)
        assertEquals(108, first.versionCode)
        assertEquals(29, first.minSdk)
        assertEquals("armeabi-v7a", AppUpdateManifest.parse(body, installed.copy(sdk = 26)).artifact.abi)
        assertEquals(107, AppUpdateManifest.parse(body, installed.copy(abis = installed.abis.reversed())).artifact.versionCode)
        assertNull(AppUpdateManifest.parse(body, installed.copy(abis = listOf("x86"))).artifact.abi)
        val splitOnly = updateJson("abis" to variants, "url" to null, "sha256" to null, "sizeBytes" to null)
        assertEquals(first, AppUpdateManifest.parse(splitOnly, installed).artifact)
        assertThrows(IllegalArgumentException::class.java) { AppUpdateManifest.parse(splitOnly, installed.copy(abis = listOf("x86"))) }
    }

    @Test fun rejectsUntrustedMetadataAndUrlEncodings() {
        for ((key, value) in listOf(
            "packageName" to JsonPrimitive("other.package"),
            "signingCertificateSha256" to JsonPrimitive("b".repeat(64)),
            "versionCode" to JsonPrimitive("106"),
            "versionCode" to JsonPrimitive(0),
            "versionName" to JsonPrimitive("3.80.0\nAlpha"),
            "minSdk" to JsonPrimitive(33),
            "sizeBytes" to JsonPrimitive(0),
            "sha256" to JsonPrimitive("0".repeat(63)),
            "forceUpdate" to JsonPrimitive("true"),
            "minSupportedVersionCode" to JsonPrimitive(107),
            "releaseNotes" to JsonPrimitive("X\u202eY"),
            "url" to JsonPrimitive(RELEASE_PREFIX + "../file.apk"),
            "url" to JsonPrimitive(RELEASE_PREFIX + "tag/%2e%2e.apk"),
            "url" to JsonPrimitive(RELEASE_PREFIX + "tag/file.apk?fake=1"),
            "url" to JsonPrimitive("https://github.com/backrt/vlc-android-evil/releases/download/tag/file.apk"),
            "url" to JsonPrimitive("https://github.com@other.invalid/backrt/vlc-android/releases/download/tag/file.apk"),
            "url" to JsonPrimitive(RELEASE_PREFIX + "tag/file.apk#fragment"),
        )) assertThrows("accepted $key=$value", RuntimeException::class.java) {
            AppUpdateManifest.parse(updateJson(key to value), installed)
        }
    }

    @Test fun checksActualApkIdentityAgainstOfferAndInstalledPackage() {
        val release = AppUpdateManifest.parse(updateJson("abis" to JsonObject(
            mapOf("arm64-v8a" to variant("arm64-v8a", 106, 23)))), installed)
        val apk = ApkIdentity(installed.packageName, 106, release.versionName, 23, installed.signer, setOf("arm64-v8a"))
        apk.verify(installed, release)
        for ((field, bad) in listOf("packageName" to apk.copy(packageName = "other.package"), "versionCode" to apk.copy(versionCode = 105),
            "versionName" to apk.copy(versionName = "wrong"), "minSdk" to apk.copy(minSdk = 24),
            "signingCertificateSha256" to apk.copy(signer = "b".repeat(64)), "abi" to apk.copy(abis = setOf("armeabi-v7a")))) {
            val error = assertThrows(UpdateFailure::class.java) { bad.verify(installed, release) }
            assertEquals(UpdateError.INCOMPATIBLE, error.kind)
            assertTrue(error.message.orEmpty().contains("field=$field"))
            assertFalse(error.message.orEmpty().contains("b".repeat(64)))
        }
        assertThrows(UpdateFailure::class.java) { apk.verify(installed.copy(versionCode = 106), release) }
    }

    @Test fun api28RequestsCertificateCollectionEvenWhenSigningInfoIsUnavailable() {
        val archive = archiveFile()
        val (cert, hash) = certificate("current")
        val info = archiveInfo()
        val manager = mockk<PackageManager>()
        every { manager.getPackageArchiveInfo(archive.absolutePath, any<Int>()) } answers {
            // Android 9 collects archive certificates only when the legacy flag is present.
            info.signatures = if (secondArg<Int>() and PackageManager.GET_SIGNATURES != 0) arrayOf(cert) else null
            info
        }

        val actual = ApkIdentity.read(manager, archive, sdk = 28)
        verify(exactly = 1) {
            manager.getPackageArchiveInfo(archive.absolutePath, PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES)
        }
        assertEquals(13800085L, actual.versionCode)
        assertEquals(installed.packageName, actual.packageName)
        assertEquals(setOf("armeabi-v7a"), actual.abis)
        assertEquals(hash, actual.signer)
    }

    @Test fun api28PrefersCurrentSignerAndUsesNewestVerifiedHistoryEntryAsFallback() {
        val archive = archiveFile()
        val (current, hash) = certificate("current")
        val (old, _) = certificate("old")
        val info = archiveInfo()
        val signing = mockk<SigningInfo>(relaxed = true)
        info.signingInfo = signing
        info.signatures = arrayOf(old)
        every { signing.apkContentsSigners } returns arrayOf(current)
        val manager = archiveManager(archive, info)
        assertEquals(hash, ApkIdentity.read(manager, archive, sdk = 28).signer)
        verify(exactly = 0) { signing.signingCertificateHistory }

        every { signing.apkContentsSigners } returns emptyArray()
        every { signing.signingCertificateHistory } returns arrayOf(old, current)
        assertEquals(hash, ApkIdentity.read(manager, archive, sdk = 28).signer)
    }

    @Test fun api28RejectsMissingOrMultipleSignersAndIncompleteRotationHistory() {
        val archive = archiveFile()
        val (current, _) = certificate("current")
        val (other, _) = certificate("other")
        val info = archiveInfo()
        val manager = archiveManager(archive, info)
        fun assertSignerRejected() {
            val error = assertThrows(UpdateFailure::class.java) { ApkIdentity.read(manager, archive, sdk = 28) }
            assertEquals(UpdateError.INCOMPATIBLE, error.kind)
            assertTrue(error.message.orEmpty().contains("field=signingCertificateSha256"))
        }

        assertSignerRejected()
        info.signatures = arrayOf(current, other)
        assertSignerRejected()
        info.signatures = arrayOf(current)
        val signing = mockk<SigningInfo>(relaxed = true)
        info.signingInfo = signing
        every { signing.apkContentsSigners } returns arrayOf(current, other)
        assertSignerRejected()

        every { signing.apkContentsSigners } returns emptyArray()
        every { signing.signingCertificateHistory } returns emptyArray()
        every { signing.hasPastSigningCertificates() } returns true
        assertSignerRejected()
    }

    @Test fun archiveMinSdkFallsBackOnlyWhenPlatformValueIsUnavailable() {
        val archive = archiveFile()
        val (cert, _) = certificate("current")
        val info = archiveInfo()
        info.signatures = arrayOf(cert)
        val manager = archiveManager(archive, info)
        val app = checkNotNull(info.applicationInfo)
        app.minSdkVersion = 0
        assertEquals(23, ApkIdentity.read(manager, archive, sdk = 28).minSdk)
        app.minSdkVersion = -1
        assertEquals(23, ApkIdentity.read(manager, archive, sdk = 28).minSdk)
        app.minSdkVersion = 29
        assertEquals(29, ApkIdentity.read(manager, archive, sdk = 28).minSdk)
        assertEquals(23, ApkIdentity.read(manager, archive, sdk = 23).minSdk)
        verify(exactly = 1) { manager.getPackageArchiveInfo(archive.absolutePath, PackageManager.GET_SIGNATURES) }
    }

    @Test fun binaryManifestMinSdkOnApi23RequiresWellFormedTypedAttribute() {
        val (valid, sdkElement) = binaryManifestFixture()
        assertEquals(23, binaryMinSdk(valid))
        assertThrows(IllegalArgumentException::class.java) { binaryMinSdk(valid.copyOf(valid.size - 1)) }
        val anotherElement = ByteBuffer.wrap(valid.copyOf()).order(ByteOrder.LITTLE_ENDIAN)
        anotherElement.putInt(sdkElement + 20, 0)
        assertEquals(1, binaryMinSdk(anotherElement.array()))
        val untyped = valid.copyOf().apply { this[sdkElement + 51] = 0x03 }
        assertThrows(IllegalArgumentException::class.java) { binaryMinSdk(untyped) }
    }

    private fun binaryManifestFixture(): Pair<ByteArray, Int> {
        val bytes = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
        fun header(type: Int, head: Int, size: Int) {
            bytes.putShort(type.toShort()).putShort(head.toShort()).putInt(size)
        }
        fun element(name: Int, vararg attrs: Int) {
            header(0x0102, 16, 36 + attrs.size * 20)
            bytes.putInt(0).putInt(-1).putInt(-1).putInt(name).putShort(20).putShort(20)
                .putShort(attrs.size.toShort()).putShort(0).putShort(0).putShort(0)
            attrs.forEach { value ->
                bytes.putInt(2).putInt(3).putInt(-1).putShort(8).put(0).put(0x10).putInt(value)
            }
        }
        fun end() {
            header(0x0103, 16, 24)
            bytes.putInt(0).putInt(-1).putInt(-1).putInt(1)
        }
        header(0x0003, 8, 0)
        val names = listOf("manifest", "uses-sdk", "http://schemas.android.com/apk/res/android", "minSdkVersion")
        val stringBytes = names.sumOf { it.length + 3 }
        val stringHeader = 28 + names.size * 4
        header(0x0001, 28, stringHeader + stringBytes)
        bytes.putInt(names.size).putInt(0).putInt(0x100).putInt(stringHeader).putInt(0)
        var offset = 0
        names.forEach {
            bytes.putInt(offset)
            offset += it.length + 3
        }
        names.forEach { bytes.put(it.length.toByte()).put(it.length.toByte()).put(it.encodeToByteArray()).put(0) }
        header(0x0180, 8, 24)
        bytes.putInt(0).putInt(0).putInt(0).putInt(android.R.attr.minSdkVersion)
        element(0)
        val usesSdk = bytes.position()
        element(1, 23)
        end()
        end()
        val length = bytes.position()
        bytes.putInt(4, length)
        return bytes.array().copyOf(length) to usesSdk
    }

    private fun archiveFile(): File = temp.newFile("0.part").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(binaryManifestFixture().first)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("lib/armeabi-v7a/libvlc.so"))
            zip.closeEntry()
        }
    }

    private fun archiveInfo(): PackageInfo = mockk<PackageInfo>().also { info ->
        info.packageName = installed.packageName
        info.versionCode = 13800085
        every { info.longVersionCode } returns 13800085L
        info.versionName = "3.80.0 Alpha 8"
        info.applicationInfo = mockk<ApplicationInfo>().apply { minSdkVersion = 23 }
    }

    private fun archiveManager(file: File, info: PackageInfo): PackageManager = mockk<PackageManager>().also { manager ->
        every { manager.getPackageArchiveInfo(file.absolutePath, any<Int>()) } returns info
    }

    private fun certificate(label: String): Pair<Signature, String> {
        val bytes = label.encodeToByteArray()
        val signature = mockk<Signature>()
        every { signature.toByteArray() } returns bytes
        return signature to digest(bytes)
    }

    private fun variant(abi: String, version: Int, minimum: Int) = JsonObject(mapOf(
        "url" to JsonPrimitive(RELEASE_PREFIX + "tag/$abi.apk"),
        "sha256" to JsonPrimitive(digest(payload)), "sizeBytes" to JsonPrimitive(payload.size),
        "versionCode" to JsonPrimitive(version), "minSdk" to JsonPrimitive(minimum),
    ))
}
