package org.videolan.television.ui.nativeview

import kotlin.math.abs
import kotlin.math.roundToInt

internal const val EQUALIZER_GAIN_LIMIT = 20f

internal data class EqualizerGains(val preamp: Float, val bands: List<Float>) {
    fun change(index: Int, value: Float, snap: Boolean): EqualizerGains {
        val gain = value.coerceIn(-EQUALIZER_GAIN_LIMIT, EQUALIZER_GAIN_LIMIT)
        if (index == -1) return copy(preamp = gain)
        val delta = gain - bands[index]
        return copy(bands = bands.mapIndexed { band, previous ->
            val distance = abs(band - index)
            when {
                distance == 0 -> gain
                snap -> {
                    val adjusted = previous + delta / (distance * distance * distance + 1)
                    (adjusted * 10).roundToInt() / 10f
                }
                else -> previous
            }.coerceIn(-EQUALIZER_GAIN_LIMIT, EQUALIZER_GAIN_LIMIT)
        })
    }
}

internal fun equalizerSuccessor(ids: List<Long>, removed: Long): Long? {
    val index = ids.indexOf(removed)
    if (index < 0) return null
    return ids.getOrNull(index + 1) ?: ids.getOrNull(index - 1)
}
