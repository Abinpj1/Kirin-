package com.raman.coverflix.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ScaleXSpan
import android.text.style.TypefaceSpan
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.media3.common.text.Cue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the player's subtitles. It replaces Media3's SubtitleView, which can't do what the settings promise:
 * its outline and shadow have one fixed size, it has no letter or line spacing, and ASS/SSA/WebVTT cues carry their
 * own coordinates that override any position the viewer picks.
 *
 * Text cues become one block placed by the viewer's [SubStyle] (or, with [SubStyle.filePos], lines the file positions
 * itself stay where the file wants them). Image cues (PGS, DVB) are drawn as pictures and can be nudged.
 */
class SubtitleOverlayView(context: Context) : View(context) {

    var style: SubStyle = SubStyle()
        set(value) {
            if (field != value) { field = value; dirty = true; invalidate() }
        }

    private var cues: List<Cue> = emptyList()
    private var dirty = true

    /** Subtitles never sit lower than this (fraction of the height): clears the player controls while they are up. */
    private var lift = 0f
    private var liftTarget = 0f
    private var liftAnim: ValueAnimator? = null

    private class Block(
        val fill: StaticLayout,
        val stroke: StaticLayout?,
        val shadow: StaticLayout?,
        /** Leftmost / widest extent of the text inside the layout, so the box can be placed by what is really visible. */
        val textLeft: Float,
        val w: Float,
        val h: Float,
        val shadowBitmap: Bitmap?,
        val shadowPad: Int,
        /** Top-left of the box for a block the file positions itself; NaN for the viewer-positioned one. */
        val fixedX: Float,
        val fixedY: Float
    )

    private var dialogue: Block? = null
    private var placed: List<Block> = emptyList()
    private var pictures: List<Cue> = emptyList()

    // Sizes the current blocks were built with.
    private var sizePx = 0f
    private var edge = 0f
    private var strokePx = 0f
    private var shadowDx = 0f
    private var shadowDy = 0f

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init { setWillNotDraw(false) }

    fun setCues(list: List<Cue>) {
        cues = list
        dirty = true
        invalidate()
    }

    /** Raise the subtitles to at least [target] (fraction of the height) – used while the controls are showing. */
    fun setLift(target: Float) {
        if (target == liftTarget) return
        liftTarget = target
        liftAnim?.cancel()
        if (!isAttachedToWindow || width == 0) {
            lift = target; invalidate(); return
        }
        liftAnim = ValueAnimator.ofFloat(lift, target).apply {
            duration = 160
            interpolator = DecelerateInterpolator()
            addUpdateListener { lift = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        dirty = true
    }

    override fun onDetachedFromWindow() {
        liftAnim?.cancel()
        clearBlocks()
        dirty = true
        super.onDetachedFromWindow()
    }

    /**
     * Drops the built blocks. Shadow bitmaps are deliberately not recycled by hand: the render thread may still be
     * drawing the previous frame with them, so they are left to the garbage collector.
     */
    private fun clearBlocks() {
        dialogue = null
        placed = emptyList()
    }

    // ───────────────────────────── building ─────────────────────────────

    private fun rebuild() {
        dirty = false
        clearBlocks()
        pictures = emptyList()
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val s = style

        sizePx = max(8f, s.size * h)
        edge = sizePx * 0.30f
        strokePx = s.outlineWidth * sizePx * 0.25f
        shadowDx = s.shadowX * sizePx * 0.18f
        shadowDy = s.shadowY * sizePx * 0.18f

        pictures = cues.filter { it.bitmap != null }
        val text = cues.filter { it.bitmap == null && !it.text.isNullOrEmpty() }
        if (text.isEmpty()) return

        // Which cues does the viewer position, and which keep the file's placement?
        val mine = if (s.filePos) text.filter { isPlainBottom(it) } else text
        val theirs = if (s.filePos) text.filterNot { isPlainBottom(it) } else emptyList()

        val maxW = (w * s.maxWidth - 2 * edge).roundToInt().coerceAtLeast(40)
        if (mine.isNotEmpty()) {
            val joined = SpannableStringBuilder()
            mine.forEach { c ->
                val t = prepare(c.text ?: return@forEach, s)
                if (t.isEmpty()) return@forEach
                if (joined.isNotEmpty()) joined.append('\n')
                joined.append(t)
            }
            if (joined.isNotEmpty()) dialogue = makeBlock(joined, maxW, s, Float.NaN, Float.NaN)
        }
        placed = theirs.mapNotNull { c ->
            val t = prepare(c.text ?: return@mapNotNull null, s)
            if (t.isEmpty()) return@mapNotNull null
            val limit = if (c.size != Cue.DIMEN_UNSET) (c.size * w).roundToInt().coerceIn(40, w) else maxW
            makeBlock(t, limit, s, 0f, 0f).let { b -> positionFromFile(b, c, w.toFloat(), h.toFloat()) }
        }
    }

    /** A cue the file leaves at the ordinary spot: bottom, centred. Those follow the viewer's position. */
    private fun isPlainBottom(c: Cue): Boolean {
        val noLine = c.line == Cue.DIMEN_UNSET
        val noPos = c.position == Cue.DIMEN_UNSET
        if (noLine && noPos) return true
        val bottomAnchored = noLine || c.lineAnchor == Cue.ANCHOR_TYPE_END
        val centred = (c.positionAnchor == Cue.ANCHOR_TYPE_MIDDLE || c.positionAnchor == Cue.TYPE_UNSET) &&
            (noPos || abs(c.position - 0.5f) < 0.03f)
        val lowHalf = noLine || (c.lineType == Cue.LINE_TYPE_FRACTION && c.line > 0.5f)
        return bottomAnchored && centred && lowHalf
    }

    /** Plain text unless the viewer keeps the file's own styling; then colours and text styles stay, sizes and fonts never do. */
    private fun prepare(text: CharSequence, s: SubStyle): CharSequence {
        val t = text.trim()
        if (!s.fileStyle) return t.toString()
        val sp = SpannableStringBuilder(t)
        for (span in sp.getSpans(0, sp.length, Any::class.java)) {
            if (span is AbsoluteSizeSpan || span is RelativeSizeSpan || span is ScaleXSpan ||
                span is BackgroundColorSpan || span is TypefaceSpan
            ) sp.removeSpan(span)
        }
        return sp
    }

    private fun withoutColours(t: CharSequence): CharSequence {
        if (t !is Spanned) return t
        val sp = SpannableStringBuilder(t)
        for (span in sp.getSpans(0, sp.length, ForegroundColorSpan::class.java)) sp.removeSpan(span)
        return sp
    }

    private fun paint(s: SubStyle): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = SubtitleFonts.typeface(context, s.fontKey, s.weight, s.italic)
        textSize = sizePx
        letterSpacing = s.letterSpacing
    }

    private fun layoutOf(text: CharSequence, p: TextPaint, width: Int, s: SubStyle): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, p, width)
            .setAlignment(
                when (s.align) {
                    0 -> Layout.Alignment.ALIGN_NORMAL
                    2 -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> Layout.Alignment.ALIGN_CENTER
                }
            )
            .setLineSpacing(0f, s.lineSpacing)
            .setIncludePad(false)
            .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()

    private fun makeBlock(text: CharSequence, width: Int, s: SubStyle, fx: Float, fy: Float): Block {
        val fillPaint = paint(s).apply {
            color = withAlpha(s.color, s.textAlpha)
            style = Paint.Style.FILL
        }
        val fill = layoutOf(text, fillPaint, width, s)

        val stroke = if (strokePx > 0.4f && s.outlineAlpha > 0.01f) {
            val p = paint(s).apply {
                color = s.outlineColor or (0xFF shl 24)
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = strokePx
                strokeJoin = Paint.Join.ROUND
            }
            layoutOf(withoutColours(text), p, width, s)
        } else null

        val blur = s.shadowBlur * sizePx * 0.15f
        val shadow = if (s.shadowAlpha > 0.01f) {
            val p = paint(s).apply {
                color = s.shadowColor or (0xFF shl 24)
                style = if (strokePx > 0.4f) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
                strokeWidth = strokePx
                strokeJoin = Paint.Join.ROUND
                if (blur > 0.5f) maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            }
            layoutOf(withoutColours(text), p, width, s)
        } else null

        var left = Float.MAX_VALUE
        var right = 0f
        for (i in 0 until fill.lineCount) {
            left = min(left, fill.getLineLeft(i))
            right = max(right, fill.getLineRight(i))
        }
        if (left == Float.MAX_VALUE) left = 0f
        val bw = max(1f, right - left)
        val bh = fill.height.toFloat()

        // A soft shadow is blurred into a small bitmap once per cue. A hard one is just drawn offset, which stays razor sharp when zoomed.
        var bitmap: Bitmap? = null
        var pad = 0
        if (shadow != null && blur > 0.5f) {
            pad = ceil(blur * 2f + strokePx / 2f + 2f).toInt()
            val bmpW = ceil(bw).toInt() + 2 * pad
            val bmpH = ceil(bh).toInt() + 2 * pad
            if (bmpW > 0 && bmpH > 0 && bmpW.toLong() * bmpH <= 16_000_000L) {
                bitmap = runCatching {
                    Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888).also { b ->
                        val c = Canvas(b)
                        c.translate(pad - left, pad.toFloat())
                        shadow.draw(c)
                    }
                }.getOrNull()
            }
        }
        return Block(fill, stroke, shadow, left, bw, bh, bitmap, pad, fx, fy)
    }

    /** Where a subtitle file asked for a line to go (Media3 hands that over as fractions of the picture). */
    private fun positionFromFile(b: Block, c: Cue, w: Float, h: Float): Block {
        val ax = if (c.position != Cue.DIMEN_UNSET) c.position * w else w / 2f
        var x = when (c.positionAnchor) {
            Cue.ANCHOR_TYPE_START -> ax
            Cue.ANCHOR_TYPE_END -> ax - b.w
            else -> ax - b.w / 2f
        }
        val rows = max(1, b.fill.lineCount)
        val rowH = b.h / rows
        val ay = when {
            c.line == Cue.DIMEN_UNSET -> h * (1f - style.bottom) - b.h
            c.lineType == Cue.LINE_TYPE_FRACTION -> c.line * h
            c.line >= 0f -> c.line * rowH
            else -> h + c.line * rowH
        }
        var y = when (c.lineAnchor) {
            Cue.ANCHOR_TYPE_END -> ay - b.h
            Cue.ANCHOR_TYPE_MIDDLE -> ay - b.h / 2f
            else -> ay
        }
        x = x.coerceIn(edge, max(edge, w - edge - b.w))
        y = y.coerceIn(0f, max(0f, h - b.h))
        return Block(b.fill, b.stroke, b.shadow, b.textLeft, b.w, b.h, b.shadowBitmap, b.shadowPad, x, y)
    }

    // ───────────────────────────── drawing ─────────────────────────────

    override fun onDraw(canvas: Canvas) {
        if (dirty) rebuild()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val s = style

        dialogue?.let { b ->
            val pad = sizePx * 0.08f
            var left = w / 2f + s.hPos * w - b.w / 2f
            left = left.coerceIn(edge, max(edge, w - edge - b.w))
            val bottom = max(s.bottom, lift)
            var top = h * (1f - bottom) - b.h
            top = top.coerceIn(pad, max(pad, h - pad - b.h))
            drawBlock(canvas, b, left, top, s)
        }
        placed.forEach { drawBlock(canvas, it, it.fixedX, it.fixedY, s) }
        pictures.forEach { drawPicture(canvas, it, w, h, s) }
    }

    private fun drawBlock(c: Canvas, b: Block, left: Float, top: Float, s: SubStyle) {
        c.save()
        c.translate(left, top)

        if (s.bgAlpha > 0.01f) drawBox(c, b, s)

        val m = strokePx + max(abs(shadowDx), abs(shadowDy)) + sizePx * 0.15f
        val layer = RectF(-m, -m, b.w + m, b.h + m)

        if (b.shadow != null) {
            val a = (s.shadowAlpha * 255f).roundToInt().coerceIn(0, 255)
            val bmp = b.shadowBitmap
            if (bmp != null && !bmp.isRecycled) {
                bitmapPaint.alpha = a
                c.drawBitmap(bmp, shadowDx - b.shadowPad, shadowDy - b.shadowPad, bitmapPaint)
                bitmapPaint.alpha = 255
            } else {
                val saved = c.saveLayerAlpha(layer, a)
                c.translate(shadowDx - b.textLeft, shadowDy)
                b.shadow.draw(c)
                c.restoreToCount(saved)
            }
        }

        if (b.stroke != null) {
            val a = (s.outlineAlpha * 255f).roundToInt().coerceIn(0, 255)
            val saved = if (a < 255) c.saveLayerAlpha(layer, a) else c.save()
            c.translate(-b.textLeft, 0f)
            b.stroke.draw(c)
            c.restoreToCount(saved)
        }

        c.save()
        c.translate(-b.textLeft, 0f)
        b.fill.draw(c)
        c.restore()

        c.restore()
    }

    /** The background: a box per line (tight to each line) or one box behind everything, with rounded corners. */
    private fun drawBox(c: Canvas, b: Block, s: SubStyle) {
        boxPaint.color = withAlpha(s.bgColor, s.bgAlpha)
        val padX = sizePx * 0.30f
        val padY = sizePx * 0.08f
        val radius = s.bgRadius * sizePx * 0.6f
        if (s.bgMode == 1) {
            rect.set(-padX, -padY, b.w + padX, b.h + padY)
            c.drawRoundRect(rect, radius, radius, boxPaint)
            return
        }
        val last = b.fill.lineCount - 1
        for (i in 0..last) {
            val l = b.fill.getLineLeft(i) - b.textLeft
            val r = b.fill.getLineRight(i) - b.textLeft
            if (r - l < 1f) continue
            // Only the outer edges get vertical padding, so neighbouring boxes meet without a see-through seam or a darker overlap.
            val t = b.fill.getLineTop(i) - if (i == 0) padY else 0f
            val bt = b.fill.getLineBottom(i) + if (i == last) padY else 0f
            rect.set(l - padX, t, r + padX, bt)
            c.drawRoundRect(rect, radius, radius, boxPaint)
        }
    }

    /** Picture subtitles (PGS, DVB, VobSub): placed as the file says, then moved by the viewer's position. */
    private fun drawPicture(c: Canvas, cue: Cue, w: Float, h: Float, s: SubStyle) {
        val bmp = cue.bitmap ?: return
        if (bmp.isRecycled || bmp.width == 0 || bmp.height == 0) return
        val bw: Float
        val bh: Float
        if (cue.size != Cue.DIMEN_UNSET) {
            bw = cue.size * w
            bh = if (cue.bitmapHeight != Cue.DIMEN_UNSET) cue.bitmapHeight * h else bw * bmp.height / bmp.width
        } else {
            bw = bmp.width.toFloat(); bh = bmp.height.toFloat()
        }
        val ax = if (cue.position != Cue.DIMEN_UNSET) cue.position * w else w / 2f
        val ay = if (cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION) cue.line * h else h * 0.95f
        var x = when (cue.positionAnchor) {
            Cue.ANCHOR_TYPE_START -> ax
            Cue.ANCHOR_TYPE_END -> ax - bw
            else -> ax - bw / 2f
        }
        var y = when (cue.lineAnchor) {
            Cue.ANCHOR_TYPE_END -> ay - bh
            Cue.ANCHOR_TYPE_MIDDLE -> ay - bh / 2f
            else -> ay
        }
        if (!s.filePos) {
            x += s.hPos * w
            y -= (max(s.bottom, lift) - SubStyle.DEFAULT_BOTTOM) * h
        }
        x = x.coerceIn(0f, max(0f, w - bw))
        y = y.coerceIn(0f, max(0f, h - bh))
        rect.set(x, y, x + bw, y + bh)
        bitmapPaint.alpha = (s.textAlpha * 255f).roundToInt().coerceIn(0, 255)
        c.drawBitmap(bmp, null, rect, bitmapPaint)
        bitmapPaint.alpha = 255
    }
}
