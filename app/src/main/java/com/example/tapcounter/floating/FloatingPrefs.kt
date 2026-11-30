package com.example.tapcounter.floating

import android.content.Context
import android.content.SharedPreferences

/** Settings of the floating counter. Plain SharedPreferences so the screen and the service share them. */
class FloatingPrefs(context: Context) {

    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** [MODE_BUBBLE] = round button, [MODE_STRIP] = tall thin strip on the screen side. */
    var mode: Int
        get() = prefs.getInt(KEY_MODE, MODE_BUBBLE)
        set(value) {
            prefs.edit().putInt(KEY_MODE, value).apply()
        }

    var sizeDp: Int
        get() = prefs.getInt(KEY_SIZE, 80)
        set(value) {
            prefs.edit().putInt(KEY_SIZE, value).apply()
        }

    var opacityPct: Int
        get() = prefs.getInt(KEY_OPACITY, 70)
        set(value) {
            prefs.edit().putInt(KEY_OPACITY, value).apply()
        }

    var showNumber: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NUMBER, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_NUMBER, value).apply()
        }

    /** Position locked: no dragging, and every touch counts the instant the finger lands. */
    var positionLocked: Boolean
        get() = prefs.getBoolean(KEY_LOCKED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LOCKED, value).apply()
        }

    fun x(strip: Boolean): Int = prefs.getInt(if (strip) KEY_STRIP_X else KEY_BUBBLE_X, UNSET)

    fun y(strip: Boolean): Int = prefs.getInt(if (strip) KEY_STRIP_Y else KEY_BUBBLE_Y, UNSET)

    fun savePosition(strip: Boolean, x: Int, y: Int) {
        prefs.edit()
            .putInt(if (strip) KEY_STRIP_X else KEY_BUBBLE_X, x)
            .putInt(if (strip) KEY_STRIP_Y else KEY_BUBBLE_Y, y)
            .apply()
    }

    /** Back to the default place. Writing KEY_RESET makes a running service rebuild the overlay. */
    fun resetPositions() {
        prefs.edit()
            .remove(KEY_BUBBLE_X).remove(KEY_BUBBLE_Y)
            .remove(KEY_STRIP_X).remove(KEY_STRIP_Y)
            .putLong(KEY_RESET, System.currentTimeMillis())
            .apply()
    }

    companion object {
        const val NAME = "floating"
        const val MODE_BUBBLE = 0
        const val MODE_STRIP = 1
        const val UNSET = -1

        const val KEY_MODE = "mode"
        const val KEY_SIZE = "size_dp"
        const val KEY_OPACITY = "opacity_pct"
        const val KEY_SHOW_NUMBER = "show_number"
        const val KEY_LOCKED = "position_locked"
        const val KEY_BUBBLE_X = "bubble_x"
        const val KEY_BUBBLE_Y = "bubble_y"
        const val KEY_STRIP_X = "strip_x"
        const val KEY_STRIP_Y = "strip_y"
        const val KEY_RESET = "reset_nonce"

        /** Saving a dragged position must NOT rebuild the overlay, so the service ignores these keys. */
        val POSITION_KEYS = setOf(KEY_BUBBLE_X, KEY_BUBBLE_Y, KEY_STRIP_X, KEY_STRIP_Y)
    }
}
