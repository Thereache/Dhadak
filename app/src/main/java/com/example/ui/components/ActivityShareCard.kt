package com.example.ui.components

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
import com.example.data.gpx.GpxManager
import com.example.data.prefs.UnitSystem
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos

enum class ShareCardStyle(val label: String) {
    DARK("Dark"),
    FLAME("Flame"),
    LIGHT("Light")
}

/**
 * Generates high-resolution (1080x1350) Strava-style activity share cards
 * and shares them via Android FileProvider with zero storage permissions.
 */
object ActivityShareCardGenerator {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    fun renderBitmap(
        activity: ActivityEntity,
        points: List<SimplePoint>,
        unitSystem: UnitSystem,
        style: ShareCardStyle
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val sport = SportType.fromCode(activity.sportCode)

        val (bgTop, bgBottom, ink, mutedInk, accent, cardTint, routeGlow) = when (style) {
            ShareCardStyle.DARK -> Palette(
                bgTop = AndroidColor.parseColor("#111318"),
                bgBottom = AndroidColor.parseColor("#1C2029"),
                ink = AndroidColor.WHITE,
                mutedInk = AndroidColor.parseColor("#9DA5B4"),
                accent = AndroidColor.parseColor("#FC4C02"),
                cardTint = AndroidColor.argb(26, 255, 255, 255),
                routeGlow = AndroidColor.argb(80, 252, 76, 2)
            )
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
        }

        // Background gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                bgTop, bgBottom, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        // Subtle decorative top-right radial ring
        val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
            color = AndroidColor.argb(if (style == ShareCardStyle.LIGHT) 22 else 28, AndroidColor.red(ink), AndroidColor.green(ink), AndroidColor.blue(ink))
        }
        canvas.drawCircle(WIDTH - 120f, 120f, 220f, decoPaint)
        canvas.drawCircle(WIDTH - 120f, 120f, 340f, decoPaint)

        val marginX = 76f

        // Header: Brand wordmark + Sport badge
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

        // Title & date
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

        // Route panel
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

        // Primary 2x2 stats grid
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

        // Divider + footer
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

        // Glow stroke
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = glowColor
            strokeWidth = 26f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, glowPaint)

        // Core route stroke
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = accentColor
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, linePaint)

        // Start & finish markers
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
        }
        return text.substring(0, end).trimEnd() + "…"
    }

    fun shareCardImage(
        context: Context,
        activity: ActivityEntity,
        bitmap: Bitmap,
        unitSystem: UnitSystem
    ): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, "shares").apply { mkdirs() }
        val safeName = activity.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "workout" }
        val outFile = File(dir, "dhadak_${safeName}.png")
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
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
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share workout"))
    }

    fun shareGpxFile(
        context: Context,
        activity: ActivityEntity,
        points: List<SimplePoint>
    ): Result<Unit> = runCatching {
        val dir = File(context.cacheDir, "shares").apply { mkdirs() }
        val safeName = activity.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "workout" }
        val outFile = File(dir, "${safeName}.gpx")
        val xml = GpxManager.exportRoute(activity.title, activity.sportCode, points)
        outFile.writeText(xml, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${activity.title}.gpx")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share GPX"))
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
