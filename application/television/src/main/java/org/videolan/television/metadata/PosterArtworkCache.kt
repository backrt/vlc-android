package org.videolan.television.metadata

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal enum class PosterImageQuality { Missing, Usable, Portrait }

internal interface PosterArtworkAccess {
    suspend fun inspect(image: PosterImage, role: ArtworkRole, wifiOnly: Boolean, allowDownload: Boolean = true): PosterImageQuality
    suspend fun load(
        image: PosterImage, role: ArtworkRole, targetPixels: Int, wifiOnly: Boolean,
        allowDownload: Boolean, waitForAccess: Boolean = false,
    ): Bitmap?
    suspend fun clear()
}

internal interface PosterImageCodec {
    fun bounds(file: File): Pair<Int, Int>?
    fun decode(file: File, targetPixels: Int): Bitmap?
    fun verify(file: File): Boolean = true
}

internal object AndroidPosterImageCodec : PosterImageCodec {
    override fun bounds(file: File): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        return (options.outWidth to options.outHeight).takeIf { (w, h) ->
            w > 0 && h > 0 && w.toLong() * h <= 100_000_000L && maxOf(w, h) <= 20_000
        }
    }

    override fun verify(file: File) = decode(file, 96)?.let {
        it.recycle()
        true
    } ?: false

    override fun decode(file: File, targetPixels: Int): Bitmap? {
        val (width, height) = bounds(file) ?: return null
        val longest = maxOf(width, height)
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inSampleSize = 1
            while (longest / inSampleSize > targetPixels * 3 / 2 ||
                (width.toLong() / inSampleSize) * (height / inSampleSize) > 2_000_000) inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
        val ratio = targetPixels.toFloat() / maxOf(bitmap.width, bitmap.height)
        if (ratio >= 1f) return bitmap
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1), true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }
}

internal class PosterArtworkCache(
    private val directory: File,
    private val http: PosterHttpTransport,
    private val openLocal: (String) -> InputStream?,
    private val codec: PosterImageCodec = AndroidPosterImageCodec,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val byteBudget: Long = 128L * 1024 * 1024,
    private val clock: () -> Long = System::currentTimeMillis,
) : PosterArtworkAccess {
    private val mutex = Mutex()
    private var initialized = false
    private val bitmaps by lazy {
        object : LruCache<Pair<String, Int>, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: Pair<String, Int>, value: Bitmap) = value.allocationByteCount
        }
    }
    private var hasDecoded = false

    override suspend fun inspect(image: PosterImage, role: ArtworkRole, wifiOnly: Boolean, allowDownload: Boolean) =
        withContext(dispatcher) {
            if (allowDownload) mutex.lock() else if (!mutex.tryLock()) return@withContext PosterImageQuality.Missing
            try {
                ensure(image, role, wifiOnly, allowDownload)?.quality ?: PosterImageQuality.Missing
            } finally {
                mutex.unlock()
            }
        }

    override suspend fun load(
        image: PosterImage, role: ArtworkRole, targetPixels: Int, wifiOnly: Boolean,
        allowDownload: Boolean, waitForAccess: Boolean,
    ): Bitmap? = withContext(dispatcher) {
        // Do not make focus-driven loads wait behind an unrelated image download.
        if (waitForAccess) mutex.lock() else if (!mutex.tryLock()) return@withContext null
        try {
            val cached = ensure(image, role, wifiOnly, allowDownload) ?: return@withContext null
            val maxPixels = if (role == ArtworkRole.Backdrop) 1280 else 900
            val size = targetPixels.coerceIn(64, maxPixels)
            val tier = pixelTiers.firstOrNull { it >= size }?.coerceAtMost(maxPixels) ?: maxPixels
            val key = cached.file.name to tier
            hasDecoded = true
            bitmaps.get(key) ?: codec.decode(cached.file, tier)?.also {
                it.prepareToDraw()
                bitmaps.put(key, it)
            } ?: run {
                cached.file.delete()
                null
            }
        } finally {
            mutex.unlock()
        }
    }

    override suspend fun clear() = withContext(dispatcher) {
        mutex.withLock {
            directory.listFiles()?.forEach { if (it.isFile) it.delete() }
            if (hasDecoded) bitmaps.evictAll()
        }
    }

    private data class Cached(val file: File, val quality: PosterImageQuality)

    private suspend fun ensure(image: PosterImage, role: ArtworkRole, wifiOnly: Boolean, allowDownload: Boolean): Cached? {
        if (!directory.isDirectory && !directory.mkdirs()) return null
        if (!initialized) {
            directory.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach(File::delete)
            initialized = true
        }
        val key = posterHash("${role.name}\n${image.location}\n${image.fallbackLocation}\n${image.revision}")
        val main = File(directory, "$key.img")
        val fallback = File(directory, "$key.original")
        val hasUpgrade = image.fallbackLocation != null && image.location != image.fallbackLocation
        fun existing(file: File, original: Boolean): Cached? {
            if (!file.isFile) return null
            val quality = classify(file, role, original, hasUpgrade && !original)
            if (quality == PosterImageQuality.Missing) {
                file.delete()
                return null
            }
            file.setLastModified(clock())
            return Cached(file, quality)
        }
        existing(main, false)?.let { return it }
        if (image.fallbackLocation != null) existing(fallback, true)?.let { return it }
        if (!image.local && !allowDownload) return null
        if (image.fallbackLocation != image.location) {
            fetch(image.location, image.local, main, role, wifiOnly, original = false, upgraded = hasUpgrade)
                ?.let { return it }
        }
        return image.fallbackLocation?.let {
            fetch(it, image.local, fallback, role, wifiOnly, original = true, upgraded = false)
        }
    }

    private suspend fun fetch(
        location: String, local: Boolean, destination: File, role: ArtworkRole, wifiOnly: Boolean,
        original: Boolean, upgraded: Boolean,
    ): Cached? = fileOperation {
        val temporary = File.createTempFile("poster-", ".tmp", directory)
        try {
            val downloaded = if (local) {
                openLocal(location)?.use { input ->
                    temporary.outputStream().use { input.copyPosterBytes(it, maxImageBytes) }
                    true
                } ?: false
            } else download(location, temporary, wifiOnly)
            if (!downloaded) return@fileOperation null
            val quality = classify(temporary, role, original, upgraded)
            if (quality == PosterImageQuality.Missing || !codec.verify(temporary) ||
                !temporary.renameTo(destination)) return@fileOperation null
            destination.setLastModified(clock())
            prune(destination)
            Cached(destination, quality)
        } finally {
            temporary.delete()
        }
    }

    private suspend fun download(location: String, file: File, wifiOnly: Boolean): Boolean {
        var url = posterImageUrl(location) ?: return false
        repeat(4) {
            val response = file.outputStream().use { output ->
                http.get(PosterHttpRequest(url, wifiOnly)) { it.copyPosterBytes(output, maxImageBytes) }
            }
            if (response.code in 200..299) return true
            if (response.code !in listOf(301, 302, 303, 307, 308)) return false
            url = response.location?.let(url::resolve)?.toString()?.let(::posterImageUrl) ?: return false
        }
        return false
    }

    private fun classify(file: File, role: ArtworkRole, original: Boolean, upgraded: Boolean): PosterImageQuality {
        val (width, height) = codec.bounds(file) ?: return PosterImageQuality.Missing
        if (width <= 0 || height <= 0 || file.length() > byteBudget) return PosterImageQuality.Missing
        val ratio = width.toDouble() / height
        if (role == ArtworkRole.Backdrop) {
            return if (width >= 160 && ratio in 1.45..2.15) PosterImageQuality.Usable else PosterImageQuality.Missing
        }
        val portrait = ratio in 0.48..0.84
        if (upgraded && (!portrait || width < 480 || height < 720)) return PosterImageQuality.Missing
        if (portrait && height >= 150 && width >= 96) return PosterImageQuality.Portrait
        // Only the original iTunes image may fall back to square artwork. It is not counted as a portrait.
        return if (original && width >= 90 && height >= 90 && ratio in .8..1.2) PosterImageQuality.Usable
        else PosterImageQuality.Missing
    }

    private fun prune(newest: File) {
        val files = directory.listFiles()?.filter { it.name.endsWith(".img") || it.name.endsWith(".original") }.orEmpty()
        var bytes = files.sumOf(File::length)
        for (file in files.sortedBy(File::lastModified)) {
            if (bytes <= byteBudget) break
            if (file == newest) continue
            val length = file.length()
            if (file.delete()) bytes -= length
        }
    }

    companion object {
        private const val maxImageBytes = 12 * 1024 * 1024
        private val pixelTiers = listOf(96, 192, 320, 480, 640, 900, 1280)
    }
}
