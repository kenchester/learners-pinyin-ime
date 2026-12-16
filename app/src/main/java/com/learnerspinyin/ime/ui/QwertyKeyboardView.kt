package com.learnerspinyin.ime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.PopupWindow
import android.widget.TextView

/** Custom-drawn 4-row QWERTY keyboard with a symbol layer, key previews and haptics. */
@SuppressLint("ViewConstructor")
class QwertyKeyboardView(
    context: Context,
    private val palette: Palette,
    private val listener: Listener,
) : View(context) {

    interface Listener {
        fun onLetter(ch: Char, shifted: Boolean)
        fun onSymbol(s: String)
        fun onBackspace()
        fun onSpace()
        fun onEnter()
        fun onGlobe()
        /** Space held down: the host shows its quick menu (the space key then does not type). */
        fun onSpaceLongPress(anchor: View)
    }

    private enum class Kind { LETTER, SYMBOL, SHIFT, BACKSPACE, LAYER, GLOBE, SPACE, ENTER, SPACER }
    private enum class Layer { LETTERS, SYMBOLS }
    private enum class Shift { OFF, ONCE, LOCK }

    private class Key(val label: String, val kind: Kind, val weight: Float = 1f) {
        val rect = RectF()
    }

    private var layer = Layer.LETTERS
    private var shift = Shift.OFF
    private var lastShiftTap = 0L
    private var enterLabel = "⏎"
    private var rows: List<List<Key>> = buildRows()

    private var pressed: Key? = null
    private val handler = Handler(Looper.getMainLooper())
    private var preview: PopupWindow? = null
    private var previewText: TextView? = null

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.keyText
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val rowHeight = context.dp(48)
    private val gap = context.dp(3)

    init {
        isHapticFeedbackEnabled = true
    }

    // ---- public state -------------------------------------------------------------------

    fun showSymbols(symbols: Boolean) {
        layer = if (symbols) Layer.SYMBOLS else Layer.LETTERS
        rows = buildRows()
        requestLayoutKeys()
    }

    fun setEnterLabel(label: String) {
        enterLabel = label
        invalidate()
    }

    fun resetShift() {
        shift = Shift.OFF
        invalidate()
    }

    // ---- layout -------------------------------------------------------------------------

    private fun buildRows(): List<List<Key>> {
        fun letters(s: String) = s.map { Key(it.toString(), Kind.LETTER) }
        fun symbols(s: String) = s.map { Key(it.toString(), Kind.SYMBOL) }
        val bottom = listOf(
            Key(if (layer == Layer.LETTERS) "123" else "ABC", Kind.LAYER, 1.4f),
            Key("🌐", Kind.GLOBE, 1.1f),
            Key(if (layer == Layer.LETTERS) "，" else ",", Kind.SYMBOL, 1f),
            Key("space", Kind.SPACE, 4f),
            Key(if (layer == Layer.LETTERS) "。" else ".", Kind.SYMBOL, 1f),
            Key(enterLabel, Kind.ENTER, 1.5f),
        )
        return if (layer == Layer.LETTERS) listOf(
            letters("qwertyuiop"),
            listOf(Key("", Kind.SPACER, 0.5f)) + letters("asdfghjkl") + Key("", Kind.SPACER, 0.5f),
            listOf(Key("⇧", Kind.SHIFT, 1.5f)) + letters("zxcvbnm") + Key("⌫", Kind.BACKSPACE, 1.5f),
            bottom,
        ) else listOf(
            symbols("1234567890"),
            symbols("，。？！、：；“”'"),
            symbols("（）《》…—@").let { it + Key("⌫", Kind.BACKSPACE, 1.5f) }.let {
                listOf(Key("", Kind.SPACER, 0.5f)) + it
            },
            bottom,
        )
    }

    private fun requestLayoutKeys() {
        layoutKeys(width)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), rowHeight * 4 + gap)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = layoutKeys(w)

    private fun layoutKeys(w: Int) {
        if (w <= 0) return
        rows.forEachIndexed { r, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            val unit = w / total
            var x = 0f
            val top = r * rowHeight + gap / 2f
            for (k in row) {
                k.rect.set(x + gap / 2f, top + gap / 2f, x + k.weight * unit - gap / 2f, top + rowHeight - gap / 2f)
                x += k.weight * unit
            }
        }
    }

    // ---- drawing ------------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val radius = context.dp(6).toFloat()
        for (row in rows) for (k in row) {
            if (k.kind == Kind.SPACER) continue
            val special = k.kind != Kind.LETTER && k.kind != Kind.SYMBOL && k.kind != Kind.SPACE
            keyPaint.color = when {
                k === pressed -> palette.keyPressed
                k.kind == Kind.SHIFT && shift != Shift.OFF -> palette.tone(1)
                special -> palette.keySpecial
                else -> palette.key
            }
            canvas.drawRoundRect(k.rect, radius, radius, keyPaint)

            textPaint.color = if (k.kind == Kind.SHIFT && shift != Shift.OFF) 0xFFFFFFFF.toInt() else palette.keyText
            textPaint.textSize = when (k.kind) {
                Kind.LETTER -> context.dp(20).toFloat()
                Kind.SPACE, Kind.LAYER -> context.dp(14).toFloat()
                Kind.ENTER -> context.dp(if (enterLabel.length > 1) 14 else 20).toFloat()
                else -> context.dp(18).toFloat()
            }
            val label = when {
                k.kind == Kind.LETTER && shift != Shift.OFF -> k.label.uppercase()
                k.kind == Kind.SHIFT && shift == Shift.LOCK -> "⇪"
                k.kind == Kind.ENTER -> enterLabel
                else -> k.label
            }
            val y = k.rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText(label, k.rect.centerX(), y, textPaint)
        }
    }

    // ---- touch --------------------------------------------------------------------------

    private fun keyAt(x: Float, y: Float): Key? {
        val r = (y / rowHeight).toInt().coerceIn(0, rows.size - 1)
        val row = rows[r]
        // Nearest key by x within the row, so the gaps between keys never swallow a tap.
        return row.filter { it.kind != Kind.SPACER }.minByOrNull {
            when {
                x < it.rect.left -> it.rect.left - x
                x > it.rect.right -> x - it.rect.right
                else -> 0f
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val k = keyAt(e.x, e.y)
                if (k !== pressed) {
                    stopRepeat()
                    pressed = k
                    if (k != null) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        showPreview(k)
                        if (k.kind == Kind.BACKSPACE) startRepeat()
                        if (k.kind == Kind.SPACE) startSpaceHold()
                    } else hidePreview()
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val k = pressed
                val repeated = repeating
                val held = spaceHeld
                stopRepeat()
                pressed = null
                hidePreview()
                invalidate()
                if (k != null && !(k.kind == Kind.BACKSPACE && repeated) && !(k.kind == Kind.SPACE && held)) fire(k)
                else if (k != null) Unit
            }
            MotionEvent.ACTION_CANCEL -> {
                stopRepeat(); pressed = null; hidePreview(); invalidate()
            }
        }
        return true
    }

    private fun fire(k: Key) {
        when (k.kind) {
            Kind.LETTER -> {
                val shifted = shift != Shift.OFF
                listener.onLetter(k.label[0], shifted)
                if (shift == Shift.ONCE) { shift = Shift.OFF; invalidate() }
            }
            Kind.SYMBOL -> listener.onSymbol(k.label)
            Kind.SHIFT -> {
                val now = System.currentTimeMillis()
                shift = when {
                    shift == Shift.LOCK -> Shift.OFF
                    now - lastShiftTap < 350 -> Shift.LOCK
                    shift == Shift.OFF -> Shift.ONCE
                    else -> Shift.OFF
                }
                lastShiftTap = now
                invalidate()
            }
            Kind.BACKSPACE -> listener.onBackspace()
            Kind.LAYER -> showSymbols(layer == Layer.LETTERS)
            Kind.GLOBE -> listener.onGlobe()
            Kind.SPACE -> listener.onSpace()
            Kind.ENTER -> listener.onEnter()
            Kind.SPACER -> Unit
        }
    }

    // ---- backspace auto-repeat -----------------------------------------------------------

    private var repeating = false
    private val repeatTask = object : Runnable {
        override fun run() {
            repeating = true
            listener.onBackspace()
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            handler.postDelayed(this, 55)
        }
    }

    private fun startRepeat() {
        repeating = false
        handler.postDelayed(repeatTask, 400)
    }

    private var spaceHeld = false
    private val spaceHoldTask = Runnable {
        spaceHeld = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        hidePreview()
        listener.onSpaceLongPress(this)
    }

    private fun startSpaceHold() {
        spaceHeld = false
        handler.postDelayed(spaceHoldTask, 450)
    }

    private fun stopRepeat() {
        handler.removeCallbacks(spaceHoldTask)
        handler.post { spaceHeld = false } // ACTION_UP reads it first
        handler.removeCallbacks(repeatTask)
        // `repeating` is read by ACTION_UP right after this call, so reset it lazily.
        handler.post { repeating = false }
    }

    // ---- key preview popup -----------------------------------------------------------------

    private fun showPreview(k: Key) {
        if (k.kind != Kind.LETTER && k.kind != Kind.SYMBOL) { hidePreview(); return }
        try {
            val label = if (k.kind == Kind.LETTER && shift != Shift.OFF) k.label.uppercase() else k.label
            val w = context.dp(52)
            val h = context.dp(60)
            if (preview == null) {
                val tv = TextView(context).apply {
                    gravity = Gravity.CENTER
                    textSize = 26f
                    setTextColor(palette.keyText)
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(palette.key)
                        cornerRadius = context.dp(10).toFloat()
                        setStroke(context.dp(1), palette.keySpecial)
                    }
                    elevation = context.dp(6).toFloat()
                }
                previewText = tv
                preview = PopupWindow(tv, w, h).apply {
                    isTouchable = false
                    isClippingEnabled = false
                }
            }
            previewText?.text = label
            val loc = IntArray(2)
            getLocationInWindow(loc)
            val x = loc[0] + (k.rect.centerX() - w / 2f).toInt()
            val y = loc[1] + (k.rect.top - h - context.dp(4)).toInt()
            val p = preview!!
            if (p.isShowing) p.update(x, y, w, h) else p.showAtLocation(this, Gravity.NO_GRAVITY, x, y)
        } catch (_: Exception) {
            // Previews are cosmetic; never let a window-token hiccup break typing.
        }
    }

    private fun hidePreview() {
        preview?.dismiss()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
        hidePreview()
        preview = null
    }
}
