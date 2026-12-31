package org.videolan.vlc.gui.tv.infuse

import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong

/** The artwork edge in the overlay's window coordinates. Track widths never scale with the artwork. */
internal data class TvRingFrame(
    var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f,
    var radius: Float = 0f, var stroke: Float = 0f, var opacity: Float = 1f,
    var gap: Float = 2.5f, var radiusY: Float = radius,
) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) * .5f
    val centerY get() = (top + bottom) * .5f
    val outset get() = gap + stroke * .5f

    fun place(
        l: Float, t: Float, r: Float, b: Float,
        localWidth: Float, localHeight: Float, localRadius: Float, density: Float,
    ) {
        left = l
        top = t
        right = r
        bottom = b
        // Both pivot transforms and every ancestor scale are already in the mapped rect.
        radius = localRadius * (width / localWidth)
        radiusY = localRadius * (height / localHeight)
        val tracks = ringTracks(localWidth, localHeight, localRadius, density)
        stroke = density * tracks.strokeDp
        gap = density * tracks.gapDp
        opacity = 1f
    }

    fun copyFrom(other: TvRingFrame) {
        left = other.left
        top = other.top
        right = other.right
        bottom = other.bottom
        radius = other.radius
        radiusY = other.radiusY
        stroke = other.stroke
        gap = other.gap
        opacity = other.opacity
    }
}

internal enum class TvFocusTravel { NORMAL, TAP, REPEAT }

/** Each actual D-pad down can accelerate at most one focus change in its own window. */
internal class TvDirectionKeys {
    private var direction = 0
    private var repeatCount = 0
    private var eventAt = 0L
    private var held = false
    private var pending = TvFocusTravel.NORMAL

    fun down(code: Int, repeat: Int, time: Long) {
        val same = code == direction && time >= eventAt
        pending = when {
            same && held && repeat > 0 && repeat >= repeatCount &&
                (repeatCount == 0 || time - eventAt <= 300L) -> TvFocusTravel.REPEAT
            same && repeat == 0 && repeatCount == 0 && time - eventAt <= 160L -> TvFocusTravel.TAP
            else -> TvFocusTravel.NORMAL
        }
        direction = code
        repeatCount = repeat
        eventAt = time
        held = true
    }

    fun up(code: Int) {
        if (direction != code) return
        held = false
        if (pending == TvFocusTravel.REPEAT) pending = TvFocusTravel.NORMAL
    }

    fun consume(now: Long, sharedX: Boolean = true, sharedY: Boolean = true): TvFocusTravel {
        val travel = pending
        pending = TvFocusTravel.NORMAL
        val sameList = when (direction) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> sharedY
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> sharedX
            else -> false
        }
        return if (sameList && now - eventAt in 0L..160L) travel else TvFocusTravel.NORMAL
    }

    fun reset() {
        direction = 0
        held = false
        pending = TvFocusTravel.NORMAL
    }
}

/** All timing uses linear clock time. Only travel lags, never the shared scroll offset. */
internal class TvFocusMotion {
    val current = TvRingFrame()
    private val origin = TvRingFrame()
    private var entering = false
    private var dx = 0f
    private var dy = 0f
    private var followX = true
    private var followY = true
    private var trailingDelay = 0f

    fun begin(
        target: TvRingFrame, enter: Boolean, density: Float = 1f,
        travel: TvFocusTravel = TvFocusTravel.NORMAL, durationScale: Float = 1f,
        sharedX: Boolean = true, sharedY: Boolean = true,
    ): Long {
        entering = enter
        if (enter) return (130L * durationScale).toLong()
        // A reversal starts at the last presented four edges, including any elastic stretch.
        origin.copyFrom(current)
        dx = target.centerX - origin.centerX
        dy = target.centerY - origin.centerY
        followX = sharedX
        followY = sharedY
        if (travel == TvFocusTravel.REPEAT) {
            trailingDelay = 0f
            return (88L * durationScale.coerceAtMost(1f)).toLong()
        }
        val distanceDp = hypot(dx, dy) / density
        val duration = if (travel == TvFocusTravel.TAP) 140L
            else 160L + ((distanceDp - 160f).coerceIn(0f, 400f) * .2f).roundToLong()
        trailingDelay = 30f / duration
        return (duration * durationScale).toLong()
    }

    fun sample(target: TvRingFrame, fraction: Float) {
        if (fraction >= 1f) {
            current.copyFrom(target)
            return
        }
        val front = easeOut(fraction)
        if (entering) {
            current.copyFrom(target)
            current.opacity = front
            // Fade in from just outside the artwork, so the first frame cannot cut a corner.
            expand(.018f * (1f - front))
            return
        }
        // On an axis shared by both cards the entire flight follows the live scroll delta.
        // A separate shelf may scroll under a fixed toolbar. Move only that endpoint.
        val travelX = if (followX) dx else target.centerX - origin.centerX
        val travelY = if (followY) dy else target.centerY - origin.centerY
        if (fraction == 0f && target.centerX - origin.centerX == travelX && target.centerY - origin.centerY == travelY) {
            current.copyFrom(origin)
            return
        }
        val rear = easeOut(((fraction - trailingDelay) / (1f - trailingDelay)).coerceAtLeast(0f))
        val shape = (front + rear) * .5f
        fun mix(a: Float, b: Float) = a + (b - a) * shape

        val spring = if (trailingDelay > 0f && fraction > .6f) {
            val t = (fraction - .6f) / .4f
            val bump = 4f * t * (1f - t)
            1f + .018f * bump * bump
        } else 1f
        val x = target.centerX - travelX * (1f - shape)
        val y = target.centerY - travelY * (1f - shape)
        // The presented origin may already include a previous flight's stretch. Never
        // compound it on retarget. Only the measured destination gets a 6% allowance.
        fun halfSize(from: Float, to: Float, distance: Float): Float =
            minOf((mix(from, to) + abs(distance) * (front - rear)) * spring, maxOf(from, to * 1.06f)) * .5f
        val halfWidth = halfSize(origin.width, target.width, travelX)
        val halfHeight = halfSize(origin.height, target.height, travelY)
        current.left = x - halfWidth
        current.right = x + halfWidth
        current.top = y - halfHeight
        current.bottom = y + halfHeight
        current.radius = mix(origin.radius, target.radius) * spring
        current.radiusY = mix(origin.radiusY, target.radiusY) * spring
        current.stroke = mix(origin.stroke, target.stroke)
        current.gap = mix(origin.gap, target.gap)
        current.opacity = mix(origin.opacity, 1f)
    }

    private fun easeOut(t: Float): Float {
        val remaining = 1f - t
        return 1f - remaining * remaining * remaining
    }

    private fun expand(amount: Float) {
        val x = current.width * .5f * amount
        val y = current.height * .5f * amount
        current.left -= x
        current.right += x
        current.top -= y
        current.bottom += y
        current.radius *= 1f + amount
        current.radiusY *= 1f + amount
    }
}

internal fun tvRingRadius(width: Float, height: Float, radius: Float?, pill: Boolean, density: Float): Float {
    val limit = minOf(width, height) * .5f
    val inferred = if (pill || (width == height && height <= 64f * density)) limit else 14f * density
    return (radius ?: inferred).coerceIn(0f, limit)
}

private enum class RingTracks(val strokeDp: Float, val gapDp: Float) {
    REGULAR(4f, 2.5f), SMALL_CIRCLE(3.25f, 2f)
}

private fun ringTracks(width: Float, height: Float, radius: Float, density: Float) =
    if (width == height && height > 0f && height <= 48f * density && radius >= height * .5f) RingTracks.SMALL_CIRCLE
    else RingTracks.REGULAR

internal fun tvRingStroke(width: Float, height: Float, radius: Float, density: Float): Float =
    density * ringTracks(width, height, radius, density).strokeDp
