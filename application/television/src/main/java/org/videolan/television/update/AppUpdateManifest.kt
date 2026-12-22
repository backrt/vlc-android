package org.videolan.television.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.util.Locale

internal const val RELEASE_PREFIX = "https://github.com/backrt/vlc-android/releases/download/"
internal const val MANIFEST_PATH = "vlc-tv/config.json"
internal const val MAX_MANIFEST_BYTES = 64 * 1024
private const val MAX_APK_BYTES = 256L * 1024 * 1024
private val hashPattern = Regex("[a-fA-F0-9]{64}")
private val versionPattern = Regex("[0-9A-Za-z][0-9A-Za-z._+ -]{0,79}")
private val tagPattern = Regex("[0-9A-Za-z][0-9A-Za-z._+-]{0,127}")
private val filenamePattern = Regex("[0-9A-Za-z][0-9A-Za-z._+-]{0,155}\\.apk")
private val abiPattern = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,31}")
private val testPattern = Regex("http://127\\.0\\.0\\.1:[1-9][0-9]{0,4}/")

internal data class InstalledApp(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val sdk: Int,
    val abis: List<String>,
    val signer: String,
)

internal data class UpdateArtifact(
    val url: String,
    val sha256: String,
    val size: Long,
    val versionCode: Long,
    val minSdk: Int,
    val abi: String?,
)

internal data class AppUpdateManifest(
    val versionName: String,
    val packageName: String,
    val signer: String,
    val artifact: UpdateArtifact,
    val notes: String?,
    val required: Boolean,
    val json: String,
) {
    val key: String get() = "${artifact.versionCode}-${artifact.sha256}"
    fun sameApk(other: AppUpdateManifest): Boolean =
        artifact == other.artifact && versionName == other.versionName &&
            packageName == other.packageName && signer == other.signer

    companion object {
        fun parse(body: String, own: InstalledApp): AppUpdateManifest {
            require(body.toByteArray(Charsets.UTF_8).size <= MAX_MANIFEST_BYTES)
            val root = Json.parseToJsonElement(body) as? JsonObject ?: error("Expected update object")
            val name = root.text("versionName")
            val packageName = root.text("packageName")
            val signer = root.hash("signingCertificateSha256")
            val version = root.number("versionCode", 1..Int.MAX_VALUE.toLong())
            val sdk = root.number("minSdk", 23..Int.MAX_VALUE.toLong()).toInt()
            val minimum = root.optionalNumber("minSupportedVersionCode", 0..version) ?: 0
            val force = root["forceUpdate"]?.let {
                (it as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.booleanOrNull
                    ?: error("Invalid forceUpdate")
            } ?: false
            val notes = root["releaseNotes"]?.takeUnless { it == JsonNull }?.let {
                root.text("releaseNotes").also { text ->
                    require(text.length <= 4_000 && text.none { char ->
                        (char.isISOControl() && char !in "\n\r\t") ||
                            char in '\u202A'..'\u202E' || char in '\u2066'..'\u2069'
                    })
                }
            }
            require(name == name.trim() && versionPattern.matches(name))
            require(packageName == own.packageName && signer.equals(own.signer, ignoreCase = true))

            val universal = if (listOf("url", "sha256", "sizeBytes").any(root::containsKey)) {
                root.artifact(version, sdk, null)
            } else null
            val variants = root["abis"]?.let {
                val abis = it as? JsonObject ?: error("Invalid ABI map")
                require(abis.size <= 16)
                abis.mapValues { (abi, value) ->
                    require(abiPattern.matches(abi))
                    val entry = value as? JsonObject ?: error("Invalid ABI artifact")
                    entry.artifact(version, sdk, abi)
                }
            }.orEmpty()
            val selected = own.abis.firstNotNullOfOrNull { abi ->
                variants[abi]?.takeIf { it.minSdk <= own.sdk }
            } ?: universal
            require(selected != null && selected.minSdk <= own.sdk)
            require(minimum <= selected.versionCode)
            return AppUpdateManifest(name, packageName, signer, selected, notes,
                selected.versionCode > own.versionCode && (force || own.versionCode < minimum), body)
        }

        private fun JsonObject.artifact(version: Long, sdk: Int, abi: String?): UpdateArtifact {
            val url = text("url")
            require(url.startsWith(RELEASE_PREFIX))
            val parts = url.removePrefix(RELEASE_PREFIX).split('/')
            require(parts.size == 2 && tagPattern.matches(parts[0]) && filenamePattern.matches(parts[1]))
            return UpdateArtifact(
                url, hash("sha256"), number("sizeBytes", 1..MAX_APK_BYTES),
                optionalNumber("versionCode", 1..Int.MAX_VALUE.toLong()) ?: version,
                optionalNumber("minSdk", 23..Int.MAX_VALUE.toLong())?.toInt() ?: sdk, abi,
            )
        }

        private fun JsonObject.text(key: String): String =
            (get(key) as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content
                ?: error("Invalid ${key}")

        private fun JsonObject.hash(key: String): String =
            text(key).also { require(hashPattern.matches(it)) }.lowercase(Locale.ROOT)

        private fun JsonObject.number(key: String, range: LongRange): Long =
            (get(key) as? JsonPrimitive)?.takeUnless(JsonPrimitive::isString)?.longOrNull
                ?.takeIf { it in range } ?: error("Invalid ${key}")

        private fun JsonObject.optionalNumber(key: String, range: LongRange): Long? =
            if (containsKey(key)) number(key, range) else null
    }
}

internal fun loopbackBase(value: String?): String =
    value?.takeIf { testPattern.matches(it) && URI.create(it).port <= 65535 }.orEmpty()

internal fun mirrorBase(value: String): String {
    val uri = runCatching { URI.create(value) }.getOrNull() ?: return ""
    return value.takeIf {
        UpdateHttp.allowed(uri, false) && uri.rawQuery == null &&
            uri.rawPath.endsWith('/') && uri.rawPath.matches(Regex("/[A-Za-z0-9/_.+-]*"))
    }.orEmpty()
}
