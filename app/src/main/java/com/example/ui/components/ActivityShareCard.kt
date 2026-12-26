package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.example.data.db.ActivityEntity
import com.example.data.db.SplitEntity
import com.example.data.gpx.GpxManager
import com.example.data.prefs.UnitSystem
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos

enum class ShareCardStyle(
    val label: String,
    val isTransparent: Boolean = false
) {
    SPLITS_STICKER("Splits", isTransparent = true),
    STATS_MINIMAL("Minimal", isTransparent = false),
    ROUTE_STICKER("Route", isTransparent = true),
    STATS_STICKER("Stats", isTransparent = true),
    DARK("Dark", isTransparent = false),
    FLAME("Flame", isTransparent = false),
    LIGHT("Light", isTransparent = false)
}

/**
 * Generates high-resolution (1080x1350) activity share cards and transparent PNG stickers,
 * shared via Android FileProvider with zero storage permissions.
 */
object ActivityShareCardGenerator {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    fun renderBitmap(
        activity: ActivityEntity,
        points: List<SimplePoint>,
        unitSystem: UnitSystem,
        style: ShareCardStyle,
        splits: List<SplitEntity> = emptyList(),
        previewScale: Float = 1f
    ): Bitmap {
        val full = when (style) {
            ShareCardStyle.SPLITS_STICKER -> renderSplitsSticker(activity, unitSystem, splits)
            ShareCardStyle.STATS_MINIMAL -> renderMinimalBanner(activity, unitSystem)
            ShareCardStyle.ROUTE_STICKER -> renderRouteSticker(activity, points)
            ShareCardStyle.STATS_STICKER -> renderStatsSticker(activity, unitSystem)
            ShareCardStyle.DARK, ShareCardStyle.FLAME, ShareCardStyle.LIGHT ->
                renderPosterCard(activity, points, unitSystem, style)
        }
        val clamped = previewScale.coerceIn(0.25f, 1f)
        if (clamped >= 0.99f) return full
        val scaledW = (WIDTH * clamped).toInt().coerceAtLeast(1)
        val scaledH = (HEIGHT * clamped).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(full, scaledW, scaledH, true)
        if (scaled !== full) full.recycle()
        return scaled
    }

    private fun renderSplitsSticker(
        activity: ActivityEntity,
        unitSystem: UnitSystem,
        splits: List<SplitEntity>
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val sport = SportType.fromCode(activity.sportCode)
        val accent = AndroidColor.parseColor("#FC4C02")
        val white = AndroidColor.WHITE
        val muted = AndroidColor.argb(215, 255, 255, 255)
        val marginX = 96f

        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(8f, 0f, 3f, AndroidColor.argb(140, 0, 0, 0))
        }
        val unitTitle = if (unitSystem == UnitSystem.METRIC) "KM Splits" else "KM Splits (pace/${unitSystem.distanceUnit})"
        val displaySplits = splits.take(10)
        val rowHeight = 64f
        val listHeight = (displaySplits.size.coerceAtLeast(1)) * rowHeight
        val blockStartY = (HEIGHT - (listHeight + 210f)) / 2f

        canvas.drawText(unitTitle, marginX, blockStartY, headingPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, AndroidColor.argb(140, 0, 0, 0))
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 36f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, AndroidColor.argb(140, 0, 0, 0))
        }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(55, 255, 255, 255)
        }

        if (displaySplits.isEmpty()) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = muted
                textSize = 38f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                setShadowLayer(6f, 0f, 2f, AndroidColor.argb(140, 0, 0, 0))
            }
            canvas.drawText(
                "${Formatters.formatDistance(activity.distanceMeters, unitSystem)} · ${Formatters.formatPaceOrSpeed(activity.avgSpeedMps, sport, unitSystem)}",
                marginX,
                blockStartY + 86f,
                emptyPaint
            )
        } else {
            val maxSpeed = displaySplits.map { it.avgSpeedMps }.filter { it.isFinite() }.maxOrNull()?.coerceAtLeast(0.5) ?: 1.0
            val barLeft = marginX + 92f
            val barRightLimit = WIDTH - marginX - 188f
            val maxBarWidth = (barRightLimit - barLeft).coerceAtLeast(120f)
            val barHeight = 28f

            displaySplits.forEachIndexed { idx, sp ->
                val centerY = blockStartY + 72f + idx * rowHeight
                val rawRatio = (sp.avgSpeedMps / maxSpeed).toFloat()
                val ratio = if (rawRatio.isFinite()) rawRatio.coerceIn(0.18f, 1f) else 0.18f
                canvas.drawText("${sp.splitNumber}", marginX, centerY + 12f, labelPaint)

                val trackRect = RectF(barLeft, centerY - barHeight / 2f, barRightLimit, centerY + barHeight / 2f)
                canvas.drawRoundRect(trackRect, barHeight / 2f, barHeight / 2f, trackPaint)

                val barRect = RectF(barLeft, centerY - barHeight / 2f, barLeft + maxBarWidth * ratio, centerY + barHeight / 2f)
                canvas.drawRoundRect(barRect, barHeight / 2f, barHeight / 2f, barPaint)

                val valueText = if (sport.usesPace) {
                    Formatters.formatPaceCompact(sp.avgSpeedMps, unitSystem)
                } else {
                    Formatters.formatSpeedCompact(sp.avgSpeedMps, unitSystem)
                }
                canvas.drawText(valueText, WIDTH - marginX, centerY + 12f, valuePaint)
            }
        }

        // Centered DHADAK wordmark
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 42f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.18f
            setShadowLayer(8f, 0f, 3f, AndroidColor.argb(140, 0, 0, 0))
        }
        canvas.drawText("DHADAK", WIDTH / 2f, blockStartY + listHeight + 132f, brandPaint)

        return bitmap
    }

    private fun renderMinimalBanner(
        activity: ActivityEntity,
        unitSystem: UnitSystem
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val sport = SportType.fromCode(activity.sportCode)
        val bgColor = AndroidColor.parseColor("#0D0F14")
        val cardBg = AndroidColor.parseColor("#161922")
        val accent = AndroidColor.parseColor("#FC4C02")
        val white = AndroidColor.WHITE
        val muted = AndroidColor.parseColor("#9DA5B4")

        canvas.drawColor(bgColor)

        val cardRect = RectF(72f, 470f, WIDTH - 72f, 880f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        canvas.drawRoundRect(cardRect, 36f, 36f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = AndroidColor.argb(40, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val title = ellipsizeText(activity.title, titlePaint, 620f)
        canvas.drawText(title, 128f, 576f, titlePaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 36f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText("DHADAK", WIDTH - 128f, 570f, brandPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 26f
            letterSpacing = 0.06f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val innerWidth = WIDTH - 256f
        val colWidth = innerWidth / 3f
        val col1 = 128f
        val col2 = col1 + colWidth
        val col3 = col2 + colWidth
        val maxColTextWidth = colWidth - 18f

        canvas.drawText("DISTANCE", col1, 692f, labelPaint)
        canvas.drawText(
            ellipsizeText(Formatters.formatDistance(activity.distanceMeters, unitSystem), valuePaint, maxColTextWidth),
            col1,
            760f,
            valuePaint
        )

        canvas.drawText(if (sport.usesPace) "AVG PACE" else "AVG SPEED", col2, 692f, labelPaint)
        canvas.drawText(
            ellipsizeText(Formatters.formatPaceOrSpeed(activity.avgSpeedMps, sport, unitSystem), valuePaint, maxColTextWidth),
            col2,
            760f,
            valuePaint
        )

        canvas.drawText("TIME", col3, 692f, labelPaint)
        canvas.drawText(
            ellipsizeText(Formatters.formatDuration(activity.movingMillis), valuePaint, maxColTextWidth),
            col3,
            760f,
            valuePaint
        )

        return bitmap
    }

    private fun renderRouteSticker(
        activity: ActivityEntity,
        points: List<SimplePoint>
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val accent = AndroidColor.parseColor("#FC4C02")
        val glow = AndroidColor.argb(95, 252, 76, 2)
        val routeBounds = RectF(96f, 280f, WIDTH - 96f, 940f)
        val cleanPoints = GeoMath.simplified(points.filter { !it.isPausedSegment }, minMoveMeters = 2.0)

        if (cleanPoints.size >= 2) {
            drawRouteOnCanvas(canvas, routeBounds, cleanPoints, accent, glow, AndroidColor.WHITE)
        } else {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE
                textSize = 42f
                textAlign = Paint.Align.CENTER
                setShadowLayer(8f, 0f, 3f, AndroidColor.argb(140, 0, 0, 0))
            }
            canvas.drawText(activity.title, WIDTH / 2f, 620f, emptyPaint)
        }

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 44f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.18f
            setShadowLayer(8f, 0f, 3f, AndroidColor.argb(140, 0, 0, 0))
        }
        canvas.drawText("DHADAK", WIDTH / 2f, 1020f, brandPaint)

        return bitmap
    }

    private fun renderStatsSticker(
        activity: ActivityEntity,
        unitSystem: UnitSystem
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val sport = SportType.fromCode(activity.sportCode)
        val white = AndroidColor.WHITE
        val muted = AndroidColor.argb(220, 255, 255, 255)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textSize = 30f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.1f
            setShadowLayer(6f, 0f, 2f, AndroidColor.argb(140, 0, 0, 0))
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 86f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(10f, 0f, 4f, AndroidColor.argb(150, 0, 0, 0))
        }

        val cx = WIDTH / 2f
        canvas.drawText("DISTANCE", cx, 360f, labelPaint)
        canvas.drawText(Formatters.formatDistance(activity.distanceMeters, unitSystem), cx, 456f, valuePaint)

        canvas.drawText(if (sport.usesPace) "AVG PACE" else "AVG SPEED", cx, 578f, labelPaint)
        canvas.drawText(
            if (sport.usesPace) Formatters.formatPaceOrSpeed(activity.avgSpeedMps, sport, unitSystem)
            else Formatters.formatSpeed(activity.avgSpeedMps, unitSystem),
            cx,
            674f,
            valuePaint
        )

        canvas.drawText("TIME", cx, 796f, labelPaint)
        canvas.drawText(Formatters.formatDuration(activity.movingMillis), cx, 892f, valuePaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = white
            textSize = 42f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.18f
            setShadowLayer(8f, 0f, 3f, AndroidColor.argb(140, 0, 0, 0))
        }
        canvas.drawText("DHADAK", cx, 1018f, brandPaint)

        return bitmap
    }

    private fun renderPosterCard(
        activity: ActivityEntity,
        points: List<SimplePoint>,
        unitSystem: UnitSystem,
        style: ShareCardStyle
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val sport = SportType.fromCode(activity.sportCode)

        val (bgTop, bgBottom, ink, mutedInk, accent, cardTint, routeGlow) = when (style) {
            ShareCardStyle.FLAME -> Palette(
                bgTop = AndroidColor.parseColor("#FC4C02"),
                bgBottom = AndroidColor.parseColor("#C93400"),
                ink = AndroidColor.WHITE,
                mutedInk = AndroidColor.argb(215, 255, 255, 255),
                accent = AndroidColor.WHITE,
                cardTint = AndroidColor.argb(34, 255, 255, 255),
                routeGlow = AndroidColor.argb(75, 255, 255, 255)
            )
            ShareCardStyle.LIGHT -> Palette(
                bgTop = AndroidColor.parseColor("#FAF9F6"),
                bgBottom = AndroidColor.parseColor("#EDE8DF"),
                ink = AndroidColor.parseColor("#14161B"),
                mutedInk = AndroidColor.parseColor("#636A78"),
                accent = AndroidColor.parseColor("#FC4C02"),
                cardTint = AndroidColor.argb(14, 20, 22, 27),
                routeGlow = AndroidColor.argb(65, 252, 76, 2)
            )
            else -> Palette(
                bgTop = AndroidColor.parseColor("#111318"),
                bgBottom = AndroidColor.parseColor("#1C2029"),
                ink = AndroidColor.WHITE,
                mutedInk = AndroidColor.parseColor("#9DA5B4"),
                accent = AndroidColor.parseColor("#FC4C02"),
                cardTint = AndroidColor.argb(26, 255, 255, 255),
                routeGlow = AndroidColor.argb(80, 252, 76, 2)
            )
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                bgTop, bgBottom, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
            color = AndroidColor.argb(if (style == ShareCardStyle.LIGHT) 22 else 28, AndroidColor.red(ink), AndroidColor.green(ink), AndroidColor.blue(ink))
        }
        canvas.drawCircle(WIDTH - 120f, 120f, 220f, decoPaint)
        canvas.drawCircle(WIDTH - 120f, 120f, 340f, decoPaint)

        val marginX = 76f

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText("DHADAK", marginX, 118f, brandPaint)

        val sportBadgeText = sport.label.uppercase()
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val badgeWidth = badgeTextPaint.measureText(sportBadgeText) + 52f
        val badgeRect = RectF(WIDTH - marginX - badgeWidth, 76f, WIDTH - marginX, 130f)
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardTint }
        canvas.drawRoundRect(badgeRect, 27f, 27f, badgeBgPaint)
        canvas.drawText(
            sportBadgeText,
            badgeRect.centerX() - badgeTextPaint.measureText(sportBadgeText) / 2f,
            badgeRect.centerY() + 9f,
            badgeTextPaint
        )

        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        canvas.drawText(Formatters.formatDateTime(activity.startTimeMs), marginX, 198f, datePaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 58f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val displayTitle = ellipsizeText(activity.title, titlePaint, WIDTH - marginX * 2f)
        canvas.drawText(displayTitle, marginX, 272f, titlePaint)

        val mapRect = RectF(marginX, 326f, WIDTH - marginX, 854f)
        val mapBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardTint }
        canvas.drawRoundRect(mapRect, 40f, 40f, mapBgPaint)

        val cleanPoints = GeoMath.simplified(points.filter { !it.isPausedSegment }, minMoveMeters = 2.0)
        if (cleanPoints.size >= 2) {
            drawRouteOnCanvas(canvas, mapRect, cleanPoints, accent, routeGlow, bgTop)
        } else {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mutedInk
                textSize = 34f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            canvas.drawText("No GPS route recorded", mapRect.centerX(), mapRect.centerY() + 12f, emptyPaint)
        }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            letterSpacing = 0.08f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 72f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val col1X = marginX
        val col2X = WIDTH / 2f + 24f
        val row1LabelY = 950f
        val row1ValY = 1028f
        val row2LabelY = 1118f
        val row2ValY = 1196f

        canvas.drawText("DISTANCE", col1X, row1LabelY, labelPaint)
        canvas.drawText(Formatters.formatDistance(activity.distanceMeters, unitSystem), col1X, row1ValY, valuePaint)

        canvas.drawText(if (sport.usesPace) "AVG PACE" else "AVG SPEED", col2X, row1LabelY, labelPaint)
        canvas.drawText(
            if (sport.usesPace) Formatters.formatPaceCompact(activity.avgSpeedMps, unitSystem)
            else Formatters.formatSpeed(activity.avgSpeedMps, unitSystem),
            col2X,
            row1ValY,
            valuePaint
        )

        canvas.drawText("MOVING TIME", col1X, row2LabelY, labelPaint)
        canvas.drawText(Formatters.formatDuration(activity.movingMillis), col1X, row2ValY, valuePaint)

        canvas.drawText("ELEVATION GAIN", col2X, row2LabelY, labelPaint)
        canvas.drawText(Formatters.formatElevation(activity.elevationGainMeters, unitSystem), col2X, row2ValY, valuePaint)

        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardTint
            strokeWidth = 2.5f
        }
        canvas.drawLine(marginX, 1248f, WIDTH - marginX, 1248f, divPaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedInk
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        canvas.drawText("${activity.calories} kcal · Effort ${activity.effortRating}/10", marginX, 1298f, footerPaint)

        val rightFooter = "Tracked offline with Dhadak"
        canvas.drawText(rightFooter, WIDTH - marginX - footerPaint.measureText(rightFooter), 1298f, footerPaint)

        return bitmap
    }

    private fun drawRouteOnCanvas(
        canvas: Canvas,
        bounds: RectF,
        points: List<SimplePoint>,
        accentColor: Int,
        glowColor: Int,
        dotStrokeColor: Int
    ) {
        val pad = 74f
        val drawLeft = bounds.left + pad
        val drawTop = bounds.top + pad
        val drawWidth = (bounds.width() - pad * 2f).coerceAtLeast(10f)
        val drawHeight = (bounds.height() - pad * 2f).coerceAtLeast(10f)

        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLon = points.minOf { it.longitude }
        val maxLon = points.maxOf { it.longitude }
        val midLatRad = Math.toRadians((minLat + maxLat) / 2.0)
        val lonScale = cos(midLatRad).coerceAtLeast(0.2)

        val spanX = ((maxLon - minLon) * lonScale).coerceAtLeast(0.0001)
        val spanY = (maxLat - minLat).coerceAtLeast(0.0001)
        val scale = minOf(drawWidth / spanX, drawHeight / spanY).toFloat()

        val offsetX = drawLeft + (drawWidth - (spanX * scale).toFloat()) / 2f
        val offsetY = drawTop + (drawHeight - (spanY * scale).toFloat()) / 2f

        fun toX(lon: Double): Float = offsetX + ((lon - minLon) * lonScale * scale).toFloat()
        fun toY(lat: Double): Float = offsetY + ((maxLat - lat) * scale).toFloat()

        val path = Path()
        points.forEachIndexed { idx, pt ->
            val x = toX(pt.longitude)
            val y = toY(pt.latitude)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = glowColor
            strokeWidth = 26f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, glowPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accentColor
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, linePaint)

        val start = points.first()
        val end = points.last()
        val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val dotStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = dotStrokeColor
            strokeWidth = 6f
        }

        dotFill.color = AndroidColor.parseColor("#22C55E")
        canvas.drawCircle(toX(start.longitude), toY(start.latitude), 16f, dotFill)
        canvas.drawCircle(toX(start.longitude), toY(start.latitude), 16f, dotStroke)

        dotFill.color = accentColor
        canvas.drawCircle(toX(end.longitude), toY(end.latitude), 16f, dotFill)
        canvas.drawCircle(toX(end.longitude), toY(end.latitude), 16f, dotStroke)
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
            if (end > 0 && Character.isLowSurrogate(text[end])) {
                end--
            }
        }
        return text.substring(0, end).trimEnd() + "…"
    }

    private const val SHARE_CACHE_DIR = "shares"
    private const val STALE_SHARE_MAX_AGE_MS = 60 * 60 * 1000L // 1 hour

    /** Removes stale PNG/GPX exports from cacheDir/shares/ so route tracks don't linger on disk. */
    fun cleanupShareCache(context: Context, maxAgeMs: Long = STALE_SHARE_MAX_AGE_MS) {
        runCatching {
            val dir = File(context.cacheDir, SHARE_CACHE_DIR)
            if (!dir.exists()) return
            val cutoff = System.currentTimeMillis() - maxAgeMs
            dir.listFiles()?.forEach { file ->
                if (file.isFile && (maxAgeMs <= 0L || file.lastModified() < cutoff)) {
                    file.delete()
                }
            }
        }
    }

    private fun resolveSafeShareFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, SHARE_CACHE_DIR).apply { mkdirs() }
        val outFile = File(dir, fileName)
        val dirCanonical = dir.canonicalPath + File.separator
        require(outFile.canonicalPath.startsWith(dirCanonical)) { "Invalid share file path" }
        return outFile
    }

    suspend fun shareCardImageAsync(
        context: Context,
        activity: ActivityEntity,
        bitmap: Bitmap,
        unitSystem: UnitSystem
    ): Result<Unit> = try {
        val intent = withContext(Dispatchers.IO) {
            cleanupShareCache(context)
            val safeName = activity.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "workout" }
            val outFile = resolveSafeShareFile(context, "dhadak_${safeName}_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)) {
                    "PNG compression failed"
                }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val sport = SportType.fromCode(activity.sportCode)
            val caption = buildString {
                append("${activity.title} (${sport.label})\n")
                append("Distance: ${Formatters.formatDistance(activity.distanceMeters, unitSystem)}")
                append(" · Time: ${Formatters.formatDuration(activity.movingMillis)}")
                append(" · ${if (sport.usesPace) "Pace" else "Speed"}: ${Formatters.formatPaceOrSpeed(activity.avgSpeedMps, sport, unitSystem)}")
                append(" · Elev: ${Formatters.formatElevation(activity.elevationGainMeters, unitSystem)}")
            }
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                clipData = ClipData.newUri(context.contentResolver, activity.title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        withContext(Dispatchers.Main) {
            val chooser = Intent.createChooser(intent, "Share workout").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
        Result.success(Unit)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    suspend fun shareGpxFileAsync(
        context: Context,
        activity: ActivityEntity,
        points: List<SimplePoint>
    ): Result<Unit> = try {
        val intent = withContext(Dispatchers.IO) {
            cleanupShareCache(context)
            val safeName = activity.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "workout" }
            val outFile = resolveSafeShareFile(context, "dhadak_${safeName}_${System.currentTimeMillis()}.gpx")
            val xml = GpxManager.exportRoute(activity.title, activity.sportCode, points)
            outFile.writeText(xml, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            Intent(Intent.ACTION_SEND).apply {
                type = "application/gpx+xml"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${activity.title}.gpx")
                clipData = ClipData.newUri(context.contentResolver, "${activity.title}.gpx", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        withContext(Dispatchers.Main) {
            val chooser = Intent.createChooser(intent, "Share GPX").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
        Result.success(Unit)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private data class Palette(
        val bgTop: Int,
        val bgBottom: Int,
        val ink: Int,
        val mutedInk: Int,
        val accent: Int,
        val cardTint: Int,
        val routeGlow: Int
    )
}
