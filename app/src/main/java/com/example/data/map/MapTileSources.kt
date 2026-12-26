package com.example.data.map

/**
 * OpenFreeMap vector tile styles used by MapLibre.
 * Positron matches light mode; bundled map_style_dark.json matches dark mode.
 */
enum class MapStyle(
    val label: String,
    val styleUri: String,
    val attribution: String
) {
    AUTO("Positron", "https://tiles.openfreemap.org/styles/positron", "© OpenStreetMap"),
    LIBERTY("Liberty", "https://tiles.openfreemap.org/styles/liberty", "© OpenStreetMap"),
    BRIGHT("Bright", "https://tiles.openfreemap.org/styles/bright", "© OpenStreetMap"),
    DARK("Dark", "asset://map_style_dark.json", "© OpenStreetMap");

    fun resolveStyleUri(isDark: Boolean): String = when (this) {
        AUTO -> if (isDark) "asset://map_style_dark.json" else "https://tiles.openfreemap.org/styles/positron"
        else -> styleUri
    }

    /**
     * MapLibre's native OfflineTilePyramidRegionDefinition expects an https:// style URI;
     * passing asset:// can crash or fail silently. Positron shares the same OpenFreeMap
     * vector tiles, sprites, and fonts as the bundled dark style.
     */
    fun resolveOfflineStyleUri(isDark: Boolean): String {
        val resolved = resolveStyleUri(isDark)
        return if (resolved.startsWith("https://")) resolved else AUTO.styleUri
    }

    companion object {
        fun fromName(name: String?): MapStyle =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

data class MapBoundingBox(
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
)
