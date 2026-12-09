package com.fossdown.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.DisplayMetrics
import com.fossdown.data.ProgressEvent
import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.domain.DotGrid
import com.fossdown.domain.DotGridSpec
import com.fossdown.domain.ProgressSnapshot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object WidgetProgressRenderer {
    private const val SEGMENT_COUNT = 8
    private const val MAX_BG_PIXELS = 160_000f
    private const val MAX_VISUAL_PIXELS = 220_000f

    fun renderCardBackground(
        context: Context,
        theme: ThemeStyle,
        backgroundColor: Int,
        accentColor: Int,
        textColor: Int = Color.WHITE,
        widthDp: Float,
        heightDp: Float,
        padHDp: Float,
        padVDp: Float
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val safeW = widthDp.coerceAtLeast(40f)
        val safeH = heightDp.coerceAtLeast(40f)
        val scale = cappedScale(safeW, safeH, density, MAX_BG_PIXELS)
        val widthPx = (safeW * scale).roundToInt().coerceAtLeast(1)
        val heightPx = (safeH * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cornerDp = when (theme) {
            ThemeStyle.RETRO -> 4f
            ThemeStyle.SWISS -> 0f
            else -> 22f
        }
        val cornerPx = cornerDp * scale
        val rect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        val clipPath = Path().apply {
            addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (theme == ThemeStyle.AQUA) {
            bgPaint.shader = LinearGradient(
                0f,
                0f,
                widthPx.toFloat(),
                heightPx.toFloat(),
                intArrayOf(backgroundColor, withAlpha(accentColor, 0.35f), backgroundColor),
                null,
                Shader.TileMode.CLAMP
            )
        } else {
            bgPaint.color = backgroundColor
        }
        canvas.drawRect(rect, bgPaint)

        when (theme) {
            ThemeStyle.GRID -> drawGridBackdrop(canvas, widthPx, heightPx, scale, withAlpha(accentColor, 0.18f))
            ThemeStyle.RETRO -> drawRetroChrome(canvas, widthPx, heightPx, scale, padHDp, padVDp, textColor)
            else -> Unit
        }
        canvas.restore()
        return bitmap
    }

    fun render(
        context: Context,
        style: ProgressStyle,
        fraction: Float,
        accentColor: Int,
        theme: ThemeStyle = ThemeStyle.MINIMAL,
        rounded: Boolean,
        widthDp: Float,
        heightDp: Float,
        event: ProgressEvent? = null,
        snapshot: ProgressSnapshot? = null
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val progress = fraction.coerceIn(0f, 1f)
        val safeW = widthDp.coerceAtLeast(1f)
        val safeH = heightDp.coerceAtLeast(1f)
        val scale = cappedScale(safeW, safeH, density, MAX_VISUAL_PIXELS)
        val widthPx = (safeW * scale).roundToInt().coerceAtLeast(1)
        val heightPx = (safeH * scale).roundToInt().coerceAtLeast(1)
        return when (style) {
            ProgressStyle.CIRCLE -> drawCircle(
                widthPx, heightPx, scale, progress, accentColor, withAlpha(accentColor, 0.2f), rounded
            )
            ProgressStyle.DOTS -> {
                val trackColor = withAlpha(accentColor, 0.28f)
                val spec = if (event != null && snapshot != null) {
                    DotGrid.buildSpec(event, snapshot, widthPx.toFloat(), heightPx.toFloat(), scale)
                } else {
                    DotGridSpec(
                        columns = 1,
                        rows = 1,
                        cells = emptyList(),
                        cellWidthPx = widthPx.toFloat(),
                        cellHeightPx = heightPx.toFloat(),
                        dotPx = 0f
                    )
                }
                drawDotGrid(widthPx, heightPx, spec, accentColor, trackColor)
            }
            ProgressStyle.SEGMENTS -> drawSegments(
                widthPx, heightPx, scale, progress, accentColor, withAlpha(accentColor, 0.2f), rounded
            )
            ProgressStyle.BAR -> drawBar(
                widthPx, heightPx, scale, progress, accentColor, withAlpha(accentColor, 0.2f), theme, rounded
            )
        }
    }

    private fun drawBar(
        width: Int,
        height: Int,
        scale: Float,
        progress: Float,
        accent: Int,
        track: Int,
        theme: ThemeStyle,
        rounded: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val targetBarHeight = (if (theme == ThemeStyle.MINIMAL) 10f else 12f) * scale
        val barHeight = min(height.toFloat(), targetBarHeight).coerceAtLeast(1f)
        val top = (height - barHeight) / 2f
        val radius = if (rounded && theme != ThemeStyle.SWISS) barHeight / 2f else 0f

        val bounds = RectF(0f, top, width.toFloat(), top + barHeight)
        paint.color = track
        canvas.drawRoundRect(bounds, radius, radius, paint)

        val filled = width * progress
        if (filled > 0f) {
            val clipPath = Path().apply { addRoundRect(bounds, radius, radius, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clipPath)
            when (theme) {
                ThemeStyle.AQUA -> {
                    paint.shader = LinearGradient(
                        0f,
                        0f,
                        filled,
                        0f,
                        withAlpha(accent, 0.5f),
                        accent,
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRoundRect(RectF(0f, top, filled, top + barHeight), radius, radius, paint)
                }
                ThemeStyle.GRID -> {
                    paint.color = accent
                    val step = 10f * scale
                    val block = 6f * scale
                    var x = 0f
                    while (x < filled) {
                        val right = min(x + block, filled)
                        canvas.drawRect(x, top, right, top + barHeight, paint)
                        x += step
                    }
                }
                else -> {
                    paint.color = accent
                    canvas.drawRoundRect(RectF(0f, top, filled, top + barHeight), radius, radius, paint)
                }
            }
            canvas.restore()
        }
        return bitmap
    }

    fun drawDotGrid(
        canvasWidth: Int,
        canvasHeight: Int,
        spec: DotGridSpec,
        accent: Int,
        track: Int
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = spec.dotPx / 2f
        for (cell in spec.cells) {
            val cx = cell.col * spec.cellWidthPx + spec.cellWidthPx / 2f
            val cy = cell.row * spec.cellHeightPx + spec.cellHeightPx / 2f
            paint.color = track
            canvas.drawCircle(cx, cy, radius, paint)
            val amount = cell.fill.coerceIn(0f, 1f)
            if (amount >= 0.999f) {
                paint.color = accent
                canvas.drawCircle(cx, cy, radius, paint)
            } else if (amount > 0.001f) {
                canvas.save()
                canvas.clipRect(
                    cx - radius,
                    cy - radius,
                    cx - radius + radius * 2f * amount,
                    cy + radius
                )
                paint.color = accent
                canvas.drawCircle(cx, cy, radius, paint)
                canvas.restore()
            }
        }
        return bitmap
    }

    private fun drawCircle(
        width: Int,
        height: Int,
        scale: Float,
        progress: Float,
        accent: Int,
        track: Int,
        rounded: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.density = (scale * DisplayMetrics.DENSITY_DEFAULT).roundToInt().coerceAtLeast(1)
        val canvas = Canvas(bitmap)
        val size = min(width, height).toFloat()
        val stroke = (size * (6f / 56f)).coerceAtLeast(2f * scale)
        val inset = stroke / 2f
        val oval = RectF(inset, inset, size - inset, size - inset)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = if (rounded) Paint.Cap.ROUND else Paint.Cap.BUTT
        }
        paint.color = track
        canvas.drawArc(oval, -90f, 360f, false, paint)
        if (progress > 0f) {
            paint.color = accent
            canvas.drawArc(oval, -90f, 360f * progress, false, paint)
        }
        return bitmap
    }

    private fun drawSegments(
        width: Int,
        height: Int,
        scale: Float,
        progress: Float,
        accent: Int,
        track: Int,
        rounded: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val barHeight = min(height.toFloat(), 12f * scale).coerceAtLeast(1f)
        val top = (height - barHeight) / 2f
        val gap = 4f * scale
        val segmentWidth = ((width - gap * (SEGMENT_COUNT - 1)) / SEGMENT_COUNT).coerceAtLeast(1f)
        val radius = if (rounded) barHeight / 2f else 0f
        val filled = progress * SEGMENT_COUNT
        for (i in 0 until SEGMENT_COUNT) {
            val left = i * (segmentWidth + gap)
            val fill = (filled - i).coerceIn(0f, 1f)
            val segRect = RectF(left, top, left + segmentWidth, top + barHeight)
            paint.color = track
            canvas.drawRoundRect(segRect, radius, radius, paint)
            if (fill > 0f) {
                val clipPath = Path().apply { addRoundRect(segRect, radius, radius, Path.Direction.CW) }
                canvas.save()
                canvas.clipPath(clipPath)
                paint.color = accent
                canvas.drawRect(left, top, left + segmentWidth * fill, top + barHeight, paint)
                canvas.restore()
            }
        }
        return bitmap
    }

    private fun drawGridBackdrop(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        scale: Float,
        color: Int
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 1f
        }
        val step = 18f * scale
        var x = 0f
        while (x < widthPx) {
            canvas.drawLine(x, 0f, x, heightPx.toFloat(), paint)
            x += step
        }
        var y = 0f
        while (y < heightPx) {
            canvas.drawLine(0f, y, widthPx.toFloat(), y, paint)
            y += step
        }
    }

    private fun drawRetroChrome(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        scale: Float,
        padHDp: Float,
        padVDp: Float,
        textColor: Int
    ) {
        val dotSize = 8f * scale
        val dotRadius = dotSize / 2f
        val dotGap = 5f * scale
        val rightEdge = widthPx - padHDp * scale
        val cy = (padVDp * 0.55f).coerceAtLeast(8f) * scale + dotRadius
        val colors = intArrayOf(0xFF27C93F.toInt(), 0xFFFFBD2E.toInt(), 0xFFFF5F56.toInt())
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        colors.forEachIndexed { index, color ->
            dotPaint.color = color
            val cx = rightEdge - dotRadius - index * (dotSize + dotGap)
            canvas.drawCircle(cx, cy, dotRadius, dotPaint)
        }

        val strokeWidth = 2f * scale
        val inset = strokeWidth / 2f
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(textColor, 0.18f)
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            pathEffect = DashPathEffect(floatArrayOf(8f * scale, 6f * scale), 0f)
        }
        val corner = 4f * scale
        canvas.drawRoundRect(
            RectF(inset, inset, widthPx - inset, heightPx - inset),
            corner,
            corner,
            borderPaint
        )
    }

    private fun cappedScale(widthDp: Float, heightDp: Float, density: Float, maxPixels: Float): Float {
        val desiredPixels = widthDp * heightDp * density * density
        if (desiredPixels <= maxPixels) return density
        return density * sqrt(maxPixels / desiredPixels)
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }
}
