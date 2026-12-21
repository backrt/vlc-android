package org.videolan.television.metadata

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.toArgb
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import org.videolan.television.ui.compose.theme.CinemaWarmLight
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class ArtworkLighting(val accent: Int, val copper: Int, val warm: Int)

/** Keeps colors, rather than bitmaps, and limits quantization to one worker on TV hardware. */
internal object ArtworkPalette {
    val fallback = CinemaCopperGlow.toArgb()
    val defaultLighting = ArtworkLighting(fallback, fallback, CinemaWarmLight.toArgb())
    private val colors = LruCache<Any, ArtworkLighting>(96)
    private val quantizer = Semaphore(1)

    suspend fun color(key: Any, bitmap: Bitmap): Int = lighting(key, bitmap).accent

    suspend fun lighting(key: Any, bitmap: Bitmap): ArtworkLighting = withContext(Dispatchers.Default) {
        colors.get(key)?.let { return@withContext it }
        quantizer.withPermit {
            val usable = !bitmap.isRecycled &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || bitmap.config != Bitmap.Config.HARDWARE)
            colors.get(key) ?: if (!usable) defaultLighting else {
                val palette = Palette.from(bitmap).resizeBitmapArea(2048).generate()
                val hsv = FloatArray(3)
                fun find(range: ClosedFloatingPointRange<Float>, default: Int): Int =
                    palette.swatches.filter {
                        Color.colorToHSV(it.rgb, hsv)
                        hsv[0] in range && hsv[1] >= .18f && hsv[2] >= .18f
                    }.maxByOrNull(Palette.Swatch::getPopulation)?.rgb ?: default

                val warmSample = find(0f..45f, fallback)
                ArtworkLighting(
                    ColorUtils.blendARGB(fallback, warmSample, .22f),
                    ColorUtils.blendARGB(fallback, warmSample, .28f),
                    ColorUtils.blendARGB(defaultLighting.warm, warmSample, .16f),
                ).also { colors.put(key, it) }
            }
        }
    }
}
