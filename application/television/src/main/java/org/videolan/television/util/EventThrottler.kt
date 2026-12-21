/*
 * ************************************************************************
 *  EventThrottler.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.television.util

import android.view.KeyEvent

internal class EventThrottler(private val intervalMs: Long) {
    private var lastKey = KeyEvent.KEYCODE_UNKNOWN
    private var lastEventTime = 0L

    fun throttleRepeat(event: KeyEvent): Boolean {
        if (event.repeatCount > 0 && event.keyCode == lastKey &&
            event.eventTime - lastEventTime in 0L until intervalMs
        ) return true
        lastKey = event.keyCode
        lastEventTime = event.eventTime
        return false
    }
}
