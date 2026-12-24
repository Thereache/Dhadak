package com.example.data.gpx

import com.example.data.db.ActivityEntity
import com.example.data.db.TrackPointEntity
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.InputStream
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedGpxTrack(
    val name: String,
    val description: String,
    val sport: SportType,
    val points: List<SimplePoint>
)

object GpxManager {
    const val MAX_GPX_BYTES = 25 * 1024 * 1024 // 25 MB safety cap against OOM

    private val isoPatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss"
    )

    fun parse(input: InputStream): ParsedGpxTrack? {
        val text = BackupManager.readBoundedUtf8(input, MAX_GPX_BYTES) ?: return null
        return parseString(text)
    }

    fun parseString(xml: String): ParsedGpxTrack? {
        if (xml.length > MAX_GPX_BYTES) return null
        return runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xml.trim())))
            val root = doc.documentElement

            // Prefer <trk> or <metadata> direct children so a leading <wpt><name> does not hijack the title.
            val trkEl = firstDirectElement(root, "trk")
            val rteEl = firstDirectElement(root, "rte")
            val metaEl = firstDirectElement(root, "metadata")
            val primaryContainer = trkEl ?: rteEl

            val name = (primaryContainer?.let { firstDirectText(it, "name") }
                ?: metaEl?.let { firstDirectText(it, "name") }
                ?: firstDirectText(root, "name")).orEmpty()
            val description = (primaryContainer?.let { firstDirectText(it, "desc") }
                ?: metaEl?.let { firstDirectText(it, "desc") }
                ?: firstDirectText(root, "desc")).orEmpty()
            val typeTag = (primaryContainer?.let { firstDirectText(it, "type") }
                ?: firstChildText(root, "type")).orEmpty()

            val points = mutableListOf<SimplePoint>()
            val trkNodes = doc.getElementsByTagName("trkpt")
            val pointNodes = if (trkNodes.length > 0) trkNodes else doc.getElementsByTagName("rtept")

            for (i in 0 until pointNodes.length) {
                val el = pointNodes.item(i) as? Element ?: continue
                val lat = el.getAttribute("lat").toDoubleOrNull() ?: continue
                val lon = el.getAttribute("lon").toDoubleOrNull() ?: continue
                if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                    continue
                }
                val rawEle = firstDirectText(el, "ele")?.toDoubleOrNull() ?: 0.0
                val ele = if (rawEle.isFinite()) rawEle else 0.0
                val timeMs = firstDirectText(el, "time")?.let { parseIsoTime(it) } ?: 0L
                points.add(
                    SimplePoint(
                        latitude = lat,
                        longitude = lon,
                        elevation = ele,
                        timestampMs = timeMs
                    )
                )
            }

            if (points.size < 2) return null

            val now = System.currentTimeMillis()
            val hasTimes = points.any { it.timestampMs > 0L }
            val normalizedPoints = if (hasTimes) {
                var lastTs = points.firstOrNull { it.timestampMs > 0L }?.timestampMs ?: now
                points.map { p ->
                    if (p.timestampMs > 0L) {
                        lastTs = p.timestampMs
                        p
                    } else {
                        lastTs += 2000L
                        p.copy(timestampMs = lastTs)
                    }
                }
            } else {
                val baseStart = now - points.size * 3000L
                points.mapIndexed { idx, p -> p.copy(timestampMs = baseStart + idx * 3000L) }
            }

            val detectedSport = when {
                typeTag.contains("cycl", true) || typeTag.contains("bike", true) || typeTag.contains("ride", true) -> SportType.RIDE
                typeTag.contains("hike", true) || typeTag.contains("trail", true) -> SportType.HIKE
                typeTag.contains("walk", true) -> SportType.WALK
                else -> SportType.RUN
            }

            ParsedGpxTrack(
                name = name.ifBlank { "Imported ${detectedSport.label}" },
                description = description,
                sport = detectedSport,
                points = normalizedPoints
            )
        }.getOrNull()
    }

    private fun firstDirectElement(parent: Element, tagName: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName.equals(tagName, ignoreCase = true)) {
                return node
            }
        }
        return null
    }

    private fun firstChildText(root: Element, tagName: String): String? {
        val list = root.getElementsByTagName(tagName)
        if (list.length == 0) return null
        return list.item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun firstDirectText(parent: Element, tagName: String): String? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName.equals(tagName, ignoreCase = true)) {
                return node.textContent?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    fun exportActivity(activity: ActivityEntity, points: List<TrackPointEntity>): String {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<gpx version="1.1" creator="Dhadak Offline Fitness" xmlns="http://www.topografix.com/GPX/1/1">""")
        sb.appendLine("  <metadata>")
        sb.appendLine("    <name>${escapeXml(activity.title)}</name>")
        if (activity.notes.isNotBlank()) {
            sb.appendLine("    <desc>${escapeXml(activity.notes)}</desc>")
        }
        sb.appendLine("    <time>${isoFmt.format(Date(activity.startTimeMs))}</time>")
        sb.appendLine("  </metadata>")
        sb.appendLine("  <trk>")
        sb.appendLine("    <name>${escapeXml(activity.title)}</name>")
        sb.appendLine("    <type>${escapeXml(activity.sportCode)}</type>")
        sb.appendLine("    <trkseg>")
        for (p in points) {
            if (!p.latitude.isFinite() || !p.longitude.isFinite()) continue
            val ele = if (p.elevation.isFinite()) p.elevation else 0.0
            sb.append("""      <trkpt lat="${p.latitude}" lon="${p.longitude}">""")
            sb.append("<ele>${"%.1f".format(Locale.US, ele)}</ele>")
            sb.append("<time>${isoFmt.format(Date(p.timestampMs))}</time>")
            sb.appendLine("</trkpt>")
        }
        sb.appendLine("    </trkseg>")
        sb.appendLine("  </trk>")
        sb.appendLine("</gpx>")
        return sb.toString()
    }

    fun exportRoute(name: String, sportCode: String, points: List<SimplePoint>): String {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<gpx version="1.1" creator="Dhadak Offline Fitness" xmlns="http://www.topografix.com/GPX/1/1">""")
        sb.appendLine("  <trk>")
        sb.appendLine("    <name>${escapeXml(name)}</name>")
        sb.appendLine("    <type>${escapeXml(sportCode)}</type>")
        sb.appendLine("    <trkseg>")
        for (p in points) {
            if (!p.latitude.isFinite() || !p.longitude.isFinite()) continue
            val ele = if (p.elevation.isFinite()) p.elevation else 0.0
            sb.append("""      <trkpt lat="${p.latitude}" lon="${p.longitude}">""")
            sb.append("<ele>${"%.1f".format(Locale.US, ele)}</ele>")
            if (p.timestampMs > 0L) sb.append("<time>${isoFmt.format(Date(p.timestampMs))}</time>")
            sb.appendLine("</trkpt>")
        }
        sb.appendLine("    </trkseg>")
        sb.appendLine("  </trk>")
        sb.appendLine("</gpx>")
        return sb.toString()
    }

    private fun parseIsoTime(value: String): Long {
        val utc = TimeZone.getTimeZone("UTC")
        for (pattern in isoPatterns) {
            val fmt = SimpleDateFormat(pattern, Locale.US).apply { timeZone = utc }
            val parsed = runCatching { fmt.parse(value)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
