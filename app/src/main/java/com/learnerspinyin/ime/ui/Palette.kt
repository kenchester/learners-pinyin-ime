package com.learnerspinyin.ime.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/** Light/dark colours. Follows the system UI mode; tone accents are identical in both. */
class Palette(val night: Boolean) {
    val background = if (night) 0xFF111827.toInt() else 0xFFE5E7EB.toInt()
    val card = if (night) 0xFF1F2937.toInt() else 0xFFF3F4F6.toInt()
    val cardFooter = if (night) 0xFF374151.toInt() else 0xFFE0E3E8.toInt()
    val textPrimary = if (night) 0xFFF9FAFB.toInt() else 0xFF111827.toInt()
    val textSecondary = if (night) 0xFF9CA3AF.toInt() else 0xFF4B5563.toInt()
    val key = if (night) 0xFF374151.toInt() else 0xFFFFFFFF.toInt()
    val keySpecial = if (night) 0xFF1F2937.toInt() else 0xFFC9CED6.toInt()
    val keyPressed = if (night) 0xFF4B5563.toInt() else 0xFFB6BCC7.toInt()
    val keyText = textPrimary
    val warning = if (night) 0xFFFBBF24.toInt() else 0xFFB45309.toInt()

    fun tone(tone: Int): Int = when (tone) {
        1 -> Color.parseColor("#2563EB")
        2 -> Color.parseColor("#16A34A")
        3 -> Color.parseColor("#9333EA")
        4 -> Color.parseColor("#DC2626")
        else -> Color.parseColor("#6B7280")
    }

    companion object {
        fun from(context: Context) = Palette(
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES,
        )
    }
}

internal fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
internal fun Context.dp(v: Int): Int = dp(v.toFloat())
