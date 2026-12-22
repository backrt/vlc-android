package org.videolan.television.update

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AppUpdateManifestTest {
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
        for (bad in listOf(apk.copy(packageName = "other.package"), apk.copy(versionCode = 105),
            apk.copy(versionName = "wrong"), apk.copy(minSdk = 24), apk.copy(signer = "b".repeat(64)),
            apk.copy(abis = setOf("armeabi-v7a")))) {
            val error = assertThrows(UpdateFailure::class.java) { bad.verify(installed, release) }
            assertEquals(UpdateError.INCOMPATIBLE, error.kind)
        }
        assertThrows(UpdateFailure::class.java) { apk.verify(installed.copy(versionCode = 106), release) }
    }

    @Test fun binaryManifestMinSdkOnApi23RequiresWellFormedTypedAttribute() {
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
        val valid = bytes.array().copyOf(length)
        assertEquals(23, binaryMinSdk(valid))
        assertThrows(IllegalArgumentException::class.java) { binaryMinSdk(valid.copyOf(length - 1)) }
        val anotherElement = ByteBuffer.wrap(valid.copyOf()).order(ByteOrder.LITTLE_ENDIAN)
        anotherElement.putInt(usesSdk + 20, 0)
        assertEquals(1, binaryMinSdk(anotherElement.array()))
        bytes.put(usesSdk + 51, 0x03)
        assertThrows(IllegalArgumentException::class.java) { binaryMinSdk(bytes.array().copyOf(length)) }
    }

    private fun variant(abi: String, version: Int, minimum: Int) = JsonObject(mapOf(
        "url" to JsonPrimitive(RELEASE_PREFIX + "tag/$abi.apk"),
        "sha256" to JsonPrimitive(digest(payload)), "sizeBytes" to JsonPrimitive(payload.size),
        "versionCode" to JsonPrimitive(version), "minSdk" to JsonPrimitive(minimum),
    ))
}
