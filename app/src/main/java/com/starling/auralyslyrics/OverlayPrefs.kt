package com.starling.auralyslyrics

import android.content.Context
import android.graphics.Color

object OverlayPrefs {
    private const val PREF_NAME = "auralys_lyrics_prefs"
    private const val KEY_POS_Y = "pos_y_percent"
    private const val KEY_FONT_SIZE = "font_size_sp"
    private const val KEY_COLOR = "text_color"
    private const val KEY_SHOW_NEXT = "show_next_line"
    private const val KEY_SHOW_BG = "show_bg_pill"
    private const val KEY_OFFSET_MS = "offset_ms"
    private const val KEY_SHOW_FLOATING_OVERLAY = "show_floating_overlay"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getPosYPercent(context: Context): Int = prefs(context).getInt(KEY_POS_Y, 80)
    fun setPosYPercent(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_POS_Y, value.coerceIn(4, 92)).apply()
    }

    fun getFontSizeSp(context: Context): Float = prefs(context).getFloat(KEY_FONT_SIZE, 15f)
    fun setFontSizeSp(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_FONT_SIZE, value.coerceIn(11f, 24f)).apply()
    }

    fun getTextColor(context: Context): Int = prefs(context).getInt(KEY_COLOR, Color.WHITE)
    fun setTextColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_COLOR, color).apply()
    }

    fun getShowNextLine(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_NEXT, true)
    fun setShowNextLine(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_NEXT, value).apply()
    }

    fun getShowBgPill(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_BG, false)
    fun setShowBgPill(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_BG, value).apply()
    }

    fun getOffsetMs(context: Context): Int = prefs(context).getInt(KEY_OFFSET_MS, 0)
    fun setOffsetMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_OFFSET_MS, value.coerceIn(-5000, 5000)).apply()
    }

    /** Default OFF so lyrics never double when using LyricsFlow inside Starling Minecraft! */
    fun getShowFloatingOverlay(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_FLOATING_OVERLAY, false)

    fun setShowFloatingOverlay(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_FLOATING_OVERLAY, value).apply()
    }
}
