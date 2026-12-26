package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.map.MapStyle
import com.example.domain.model.SimplePoint

/**
 * Right-side floating circular map control stack (Layers, 3D tilt toggle, Recenter)
 * with tactile ripples, 48.dp touch targets, and smooth active-state color transitions.
 */
@Composable
fun FloatingMapControlStack(
    is3DEnabled: Boolean,
    isFollowingUser: Boolean,
    onOpenLayers: () -> Unit,
    onToggle3D: () -> Unit,
    onRecenter: () -> Unit,
    modifier: Modifier = Modifier,
    cameraMode: MapCameraMode = if (isFollowingUser) MapCameraMode.FOLLOW else MapCameraMode.NONE,
    showRecenter: Boolean = true,
    activeStyleCount: Int = 1
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MapControlCircle(
            onClick = onOpenLayers,
            testTag = "map_layers_button",
            contentDescription = "Map style layers"
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
                if (activeStyleCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(start = 16.dp)
                            .size(16.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = activeStyleCount.toString(),
                                color = MaterialTheme.colorScheme.surface,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        val tiltBg by animateColorAsState(
            targetValue = if (is3DEnabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "tilt_bg"
        )
        val tiltFg by animateColorAsState(
            targetValue = if (is3DEnabled) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "tilt_fg"
        )
        Surface(
            onClick = onToggle3D,
            shape = CircleShape,
            color = tiltBg,
            border = BorderStroke(
                width = 1.dp,
                color = if (is3DEnabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            ),
            shadowElevation = 4.dp,
            modifier = Modifier
                .size(48.dp)
                .testTag("map_3d_toggle_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (is3DEnabled) "2D" else "3D",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = tiltFg
                )
            }
        }

        if (showRecenter) {
            val isCompass = cameraMode == MapCameraMode.COMPASS
            val isFollow = cameraMode == MapCameraMode.FOLLOW
            val locBg by animateColorAsState(
                targetValue = if (isCompass) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "loc_bg"
            )
            val locTint by animateColorAsState(
                targetValue = when (cameraMode) {
                    MapCameraMode.COMPASS -> MaterialTheme.colorScheme.onPrimary
                    MapCameraMode.FOLLOW -> MaterialTheme.colorScheme.primary
                    MapCameraMode.NONE -> MaterialTheme.colorScheme.onSurface
                },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "loc_tint"
            )
            val locBorder = when {
                isCompass -> MaterialTheme.colorScheme.primary
                isFollow -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            }
            val locIcon = when (cameraMode) {
                MapCameraMode.COMPASS -> Icons.Default.Explore
                MapCameraMode.FOLLOW -> Icons.Default.MyLocation
                MapCameraMode.NONE -> Icons.Default.LocationSearching
            }
            val locDescription = when (cameraMode) {
                MapCameraMode.COMPASS -> "Compass heading-up active. Tap to switch to follow north-up"
                MapCameraMode.FOLLOW -> "Following location north-up. Tap to enable compass heading-up"
                MapCameraMode.NONE -> "Center on my location and follow"
            }
            Surface(
                onClick = onRecenter,
                shape = CircleShape,
                color = locBg,
                border = BorderStroke(
                    width = if (isCompass || isFollow) 1.5.dp else 1.dp,
                    color = locBorder
                ),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("map_recenter_button")
                    .semantics { contentDescription = locDescription }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.clip(CircleShape)
                ) {
                    Icon(
                        imageVector = locIcon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = locTint
                    )
                }
            }
        }
    }
}

@Composable
private fun MapControlCircle(
    onClick: () -> Unit,
    testTag: String,
    contentDescription: String,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .size(48.dp)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.clip(CircleShape)
        ) {
            content()
        }
    }
}

/**
 * Subtle bottom-left (i) attribution button opening OpenStreetMap copyright info.
 */
@Composable
fun MapAttributionIconButton(
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable {
                runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "OpenStreetMap attribution",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Smooth ModalBottomSheet for switching OpenFreeMap / bundled dark vector styles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapLayersBottomSheet(
    selectedStyle: MapStyle,
    onSelectStyle: (MapStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Map Style",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "OpenFreeMap vector tiles · © OpenStreetMap",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            MapStyle.entries.forEach { style ->
                val isSelected = style == selectedStyle
                val previewTint = when (style) {
                    MapStyle.AUTO -> Color(0xFFDCE3EA)
                    MapStyle.LIBERTY -> Color(0xFFD6E6CE)
                    MapStyle.BRIGHT -> Color(0xFFF0EFEA)
                    MapStyle.DARK -> Color(0xFF1A2027)
                }
                val accentLine = when (style) {
                    MapStyle.AUTO -> Color(0xFFFC4C02)
                    MapStyle.LIBERTY -> Color(0xFF2B6CB0)
                    MapStyle.BRIGHT -> Color(0xFFEA580C)
                    MapStyle.DARK -> Color(0xFFFF6A2B)
                }
                Surface(
                    onClick = {
                        onSelectStyle(style)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("map_style_${style.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(previewTint)
                        ) {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val p = Path().apply {
                                    moveTo(size.width * 0.15f, size.height * 0.78f)
                                    cubicTo(
                                        size.width * 0.4f, size.height * 0.2f,
                                        size.width * 0.6f, size.height * 0.85f,
                                        size.width * 0.85f, size.height * 0.22f
                                    )
                                }
                                drawPath(
                                    path = p,
                                    color = accentLine,
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = style.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when (style) {
                                    MapStyle.AUTO -> "Clean light vector map (auto-dark at night)"
                                    MapStyle.LIBERTY -> "Detailed streets, parks, and landmarks"
                                    MapStyle.BRIGHT -> "High-contrast daytime navigation"
                                    MapStyle.DARK -> "Battery-friendly dark charcoal map"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lightweight vector thumbnail preview of a saved route polyline for compact route cards.
 */
@Composable
fun RouteThumbnail(
    points: List<SimplePoint>,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    val path = androidx.compose.runtime.remember { Path() }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
    ) {
        Canvas(modifier = Modifier.padding(10.dp)) {
            if (points.size < 2) {
                drawLine(
                    color = strokeColor.copy(alpha = 0.45f),
                    start = Offset(0f, size.height * 0.7f),
                    end = Offset(size.width, size.height * 0.3f),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )
                return@Canvas
            }
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (pt in points) {
                if (pt.latitude < minLat) minLat = pt.latitude
                if (pt.latitude > maxLat) maxLat = pt.latitude
                if (pt.longitude < minLon) minLon = pt.longitude
                if (pt.longitude > maxLon) maxLon = pt.longitude
            }
            val latSpan = (maxLat - minLat).coerceAtLeast(1e-5)
            val midLatRad = Math.toRadians((minLat + maxLat) / 2.0)
            val cosLat = kotlin.math.cos(midLatRad).coerceAtLeast(0.1)
            val lonSpan = ((maxLon - minLon) * cosLat).coerceAtLeast(1e-5)
            val scale = minOf(size.width / lonSpan.toFloat(), size.height / latSpan.toFloat())
            val offsetX = (size.width - lonSpan.toFloat() * scale) / 2f
            val offsetY = (size.height - latSpan.toFloat() * scale) / 2f

            path.reset()
            val step = (points.size / 64).coerceAtLeast(1)
            var moved = false
            for (i in points.indices step step) {
                val pt = points[i]
                val x = offsetX + ((pt.longitude - minLon) * cosLat).toFloat() * scale
                val y = offsetY + (maxLat - pt.latitude).toFloat() * scale
                if (!moved) {
                    path.moveTo(x, y)
                    moved = true
                } else {
                    path.lineTo(x, y)
                }
            }
            val last = points.last()
            path.lineTo(
                offsetX + ((last.longitude - minLon) * cosLat).toFloat() * scale,
                offsetY + (maxLat - last.latitude).toFloat() * scale
            )
            drawPath(
                path = path,
                color = strokeColor,
                style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            val first = points.first()
            drawCircle(
                color = strokeColor,
                radius = 6f,
                center = Offset(
                    offsetX + ((first.longitude - minLon) * cosLat).toFloat() * scale,
                    offsetY + (maxLat - first.latitude).toFloat() * scale
                )
            )
        }
    }
}
