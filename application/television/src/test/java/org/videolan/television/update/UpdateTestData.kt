package org.videolan.television.update

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest

internal val installed = InstalledApp("org.videolan.vlc.community", 100, "3.80.0 Alpha 6", 32,
    listOf("arm64-v8a", "armeabi-v7a"), "a".repeat(64))
internal val payload = ByteArray(100) { (it * 11).toByte() }

internal fun digest(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun updateJson(vararg changes: Pair<String, kotlinx.serialization.json.JsonElement?>): String {
    val values = linkedMapOf(
        "versionCode" to JsonPrimitive(106), "versionName" to JsonPrimitive("3.80.0 Alpha 7"),
        "packageName" to JsonPrimitive(installed.packageName),
        "url" to JsonPrimitive(RELEASE_PREFIX + "vlc-tv-v3.80.0-Alpha-7/vlc-tv-3.80.0-Alpha-7.apk"),
        "sha256" to JsonPrimitive(digest(payload)), "sizeBytes" to JsonPrimitive(payload.size),
        "minSdk" to JsonPrimitive(23), "signingCertificateSha256" to JsonPrimitive(installed.signer),
        "forceUpdate" to JsonPrimitive(false), "minSupportedVersionCode" to JsonPrimitive(0),
    ).toMutableMap<String, kotlinx.serialization.json.JsonElement>()
    changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
    return JsonObject(values).toString()
}

internal fun response(
    uri: URI,
    status: Int = 200,
    bytes: ByteArray = payload,
    headers: Map<String, String> = emptyMap(),
    open: () -> InputStream = { ByteArrayInputStream(bytes) },
): UpdateResponse = object : UpdateResponse {
    override val uri = uri
    override val status = status
    override fun header(name: String) = headers[name]
    override fun body() = open()
    override fun close() = Unit
}
