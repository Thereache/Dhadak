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

    private val isoFormatters = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss"
    ).map { pattern ->
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }

    fun parse(input: InputStream): ParsedGpxTrack? {
        val text = input.bufferedReader().use { it.readText() }
        return parseString(text)
    }

    fun parseString(xml: String): ParsedGpxTrack? {
        return runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xml.trim())))
            doc.documentElement.normalize()

            val name = firstChildText(doc.documentElement, "name").orEmpty()
            val description = firstChildText(doc.documentElement, "desc").orEmpty()
            val typeTag = firstChildText(doc.documentElement, "type").orEmpty()

            val points = mutableListOf<SimplePoint>()
            val trkNodes = doc.getElementsByTagName("trkpt")
            val pointNodes = if (trkNodes.length > 0) trkNodes else doc.getElementsByTagName("rtept")

            for (i in 0 until pointNodes.length) {
                val el = pointNodes.item(i) as? Element ?: continue
                val lat = el.getAttribute("lat").toDoubleOrNull() ?: continue
                val lon = el.getAttribute("lon").toDoubleOrNull() ?: continue
                val ele = firstDirectText(el, "ele")?.toDoubleOrNull() ?: 0.0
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
            sb.append("""      <trkpt lat="${p.latitude}" lon="${p.longitude}">""")
            sb.append("<ele>${"%.1f".format(Locale.US, p.elevation)}</ele>")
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
            sb.append("""      <trkpt lat="${p.latitude}" lon="${p.longitude}">""")
            sb.append("<ele>${"%.1f".format(Locale.US, p.elevation)}</ele>")
            if (p.timestampMs > 0L) sb.append("<time>${isoFmt.format(Date(p.timestampMs))}</time>")
            sb.appendLine("</trkpt>")
        }
        sb.appendLine("    </trkseg>")
        sb.appendLine("  </trk>")
        sb.appendLine("</gpx>")
        return sb.toString()
    }

    private fun parseIsoTime(value: String): Long {
        for (fmt in isoFormatters) {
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
