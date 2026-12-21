package org.videolan.television.showcase

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkPalette

internal class DebugShowcaseArtwork(res: Resources) {
    private companion object {
        const val CARD_WIDTH = 480
        const val CACHE_BYTES = 32 * 1024 * 1024
    }

    private val resources = mapOf(
        "dune" to R.drawable.showcase_dune_citadel,
        "cyberpunk" to R.drawable.showcase_cyberpunk_rain,
        "orbit" to R.drawable.showcase_black_hole,
        "amber" to R.drawable.showcase_amber_horizon,
        "bridge" to R.drawable.showcase_twilight_bridge,
        "jazz" to R.drawable.showcase_jazz_album,
    )
    private data class Key(val id: String, val hero: Boolean)

    private val cache = object : LruCache<Key, ShowcaseArtwork>(CACHE_BYTES) {
        override fun sizeOf(key: Key, value: ShowcaseArtwork) = value.image.width * value.image.height * 4
    }

    // A canceled screen subscription leaves the fixed-size preload running for the next subscriber.
    private val preload = CoroutineScope(Dispatchers.IO).async(start = CoroutineStart.LAZY) {
        for ((id, resource) in resources) {
            val hero = BitmapFactory.decodeResource(res, resource) ?: continue
            val ratio = CARD_WIDTH.toFloat() / hero.width
            val card = Bitmap.createScaledBitmap(hero, CARD_WIDTH, (hero.height * ratio).toInt(), true)
            val lighting = ArtworkPalette.lighting("tv-showcase:$id", card)
            card.prepareToDraw()
            hero.prepareToDraw()
            cache.put(Key(id, false), ShowcaseArtwork(card.asImageBitmap(), lighting.accent, lighting))
            cache.put(Key(id, true), ShowcaseArtwork(hero.asImageBitmap(), lighting.accent, lighting))
        }
    }

    suspend fun awaitPreload() = preload.await()

    fun get(id: String, hero: Boolean): ShowcaseArtwork? = cache.get(Key(id, hero))
}
