package org.videolan.television.ui.nativeview

internal data class AudioQueueKey(val media: String, val key: String)

internal data class AudioQueueEdit(val key: String, val from: Int, val to: Int?) {
    fun expectedOrder(before: List<AudioQueueKey>): List<AudioQueueKey> {
        if (before.getOrNull(from)?.key != key) return before
        return before.toMutableList().apply {
            val edited = removeAt(from)
            if (to != null) add(to, edited)
        }
    }

    fun isApplied(keys: List<AudioQueueKey>): Boolean =
        if (to == null) keys.none { it.key == key } else keys.getOrNull(to)?.key == key

    fun target(keys: List<AudioQueueKey>): String? =
        if (to == null) keys.getOrNull(from.coerceAtMost(keys.lastIndex))?.key
        else key.takeIf { keys.any { entry -> entry.key == it } }
}

/** PlaylistModel tags media. Each occurrence also needs an ID when the same object is queued twice. */
internal class AudioQueueKeys {
    private var previous = emptyList<AudioQueueKey>()
    private var nextId = 0L

    fun update(media: List<String>, edit: AudioQueueEdit?): List<AudioQueueKey> {
        val expected = edit?.expectedOrder(previous)
        val ordered = expected?.takeIf { it.map(AudioQueueKey::media) == media }
            ?: if (edit != null && edit.to == null) {
                val removed = previous.getOrNull(edit.from)
                if (removed?.key == edit.key && media.count { it == removed.media } < previous.count { it.media == removed.media })
                    previous.filterNot { it.key == edit.key }
                else previous
            } else previous
        val available = ordered.groupBy(AudioQueueKey::media).mapValues { (_, entries) -> ArrayDeque(entries) }
        return media.map { tag ->
            available[tag]?.removeFirstOrNull() ?: AudioQueueKey(tag, "$tag#${nextId++}")
        }.also { previous = it }
    }
}
