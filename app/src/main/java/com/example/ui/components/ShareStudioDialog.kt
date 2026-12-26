package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.db.ActivityEntity
import com.example.data.db.SplitEntity
import com.example.data.prefs.UnitSystem
import com.example.domain.model.SimplePoint
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen swipeable Share Studio presenting all poster cards and transparent PNG stickers
 * with live off-main-thread rendering, checkerboard transparency preview, and real FileProvider sharing.
 */
@Composable
fun ShareStudioDialog(
    activity: ActivityEntity,
    points: List<SimplePoint>,
    splits: List<SplitEntity>,
    unitSystem: UnitSystem,
    onDismiss: () -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val styles = ShareCardStyle.entries
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { styles.size })
    val activeStyle = styles[pagerState.currentPage]
    val bitmapCache = remember(activity.id, activity.title, points, splits, unitSystem) {
        mutableStateMapOf<ShareCardStyle, Bitmap>()
    }
    androidx.compose.runtime.DisposableEffect(bitmapCache) {
        onDispose {
            bitmapCache.values.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            bitmapCache.clear()
        }
    }
    var isExporting by remember { mutableStateOf(false) }
    val activeBitmap = bitmapCache[activeStyle]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0B0E))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("share_close_top_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close share studio",
                            tint = Color.White
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF1A1D24),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = activeStyle.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            if (activeStyle.isTransparent) {
                                Text(
                                    text = "PNG Sticker",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // Spacer matching close icon for centered pill
                    Spacer(modifier = Modifier.size(48.dp))
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Swipeable card carousel
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 28.dp),
                    pageSpacing = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("share_card_pager")
                ) { pageIndex ->
                    val style = styles[pageIndex]
                    val pageBitmap = bitmapCache[style]
                    LaunchedEffect(style, bitmapCache) {
                        if (bitmapCache[style] == null) {
                            val rendered = withContext(Dispatchers.Default) {
                                ActivityShareCardGenerator.renderBitmap(
                                    activity = activity,
                                    points = points,
                                    unitSystem = unitSystem,
                                    style = style,
                                    splits = splits,
                                    previewScale = 0.55f
                                )
                            }
                            bitmapCache[style] = rendered
                        }
                    }
                    val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                        .absoluteValue
                        .coerceIn(0f, 1f)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = lerp(0.92f, 1f, 1f - pageOffset)
                                scaleX = scale
                                scaleY = scale
                                alpha = lerp(0.55f, 1f, 1f - pageOffset)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = if (style.isTransparent) Color(0xFF1E2128) else Color(0xFF12141A),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 5f)
                                .testTag("share_style_${style.name.lowercase()}")
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (style.isTransparent) {
                                    TransparencyCheckerboard(modifier = Modifier.fillMaxSize())
                                }
                                if (pageBitmap != null) {
                                    Image(
                                        bitmap = pageBitmap.asImageBitmap(),
                                        contentDescription = "${style.label} share card for ${activity.title}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(24.dp))
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Page indicator dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    styles.indices.forEach { idx ->
                        val isSelected = idx == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (isSelected) 20.dp else 7.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "share_dot_width"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.30f),
                            label = "share_dot_color"
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Bottom circular action row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Top
                ) {
                    ShareStudioActionButton(
                        icon = Icons.Default.Share,
                        label = if (isExporting) "Preparing…" else "Share Card",
                        enabled = activeBitmap != null && !isExporting,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White,
                        testTag = "share_image_button",
                        onClick = {
                            if (isExporting) return@ShareStudioActionButton
                            isExporting = true
                            val exportStyle = activeStyle
                            scope.launch {
                                var fullBitmap: Bitmap? = null
                                val result = try {
                                    fullBitmap = withContext(Dispatchers.Default) {
                                        ActivityShareCardGenerator.renderBitmap(
                                            activity = activity,
                                            points = points,
                                            unitSystem = unitSystem,
                                            style = exportStyle,
                                            splits = splits,
                                            previewScale = 1f
                                        )
                                    }
                                    ActivityShareCardGenerator.shareCardImageAsync(
                                        context = context,
                                        activity = activity,
                                        bitmap = fullBitmap,
                                        unitSystem = unitSystem
                                    )
                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    Result.failure(t)
                                } finally {
                                    fullBitmap?.takeIf { !it.isRecycled }?.recycle()
                                    isExporting = false
                                }
                                result.onSuccess {
                                    onDismiss()
                                }.onFailure { err ->
                                    onError(err.localizedMessage?.takeIf { it.isNotBlank() }?.let { "Could not share card: $it" } ?: "Could not share workout card.")
                                }
                            }
                        }
                    )

                    ShareStudioActionButton(
                        icon = Icons.Default.Route,
                        label = if (isExporting) "Preparing…" else "Share GPX",
                        enabled = points.isNotEmpty() && !isExporting,
                        containerColor = Color(0xFF20242D),
                        contentColor = Color.White,
                        testTag = "share_gpx_button",
                        onClick = {
                            if (isExporting) return@ShareStudioActionButton
                            isExporting = true
                            scope.launch {
                                val result = try {
                                    ActivityShareCardGenerator.shareGpxFileAsync(context, activity, points)
                                } finally {
                                    isExporting = false
                                }
                                result.onSuccess {
                                    onDismiss()
                                }.onFailure { err ->
                                    onError(err.localizedMessage?.takeIf { it.isNotBlank() }?.let { "Could not share GPX: $it" } ?: "Could not share GPX file.")
                                }
                            }
                        }
                    )

                    ShareStudioActionButton(
                        icon = Icons.Default.Close,
                        label = "Close",
                        enabled = true,
                        containerColor = Color(0xFF20242D),
                        contentColor = Color.White.copy(alpha = 0.85f),
                        testTag = "share_close_button",
                        onClick = onDismiss
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ShareStudioActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = if (enabled) 0.14f else 0.05f)),
            modifier = Modifier
                .size(58.dp)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.40f)
        )
    }
}

@Composable
private fun TransparencyCheckerboard(modifier: Modifier = Modifier) {
    val path = remember { androidx.compose.ui.graphics.Path() }
    Canvas(modifier = modifier) {
        drawRect(color = Color(0xFF22262E))
        val tile = 26.dp.toPx()
        val light = Color(0xFF343944)
        path.reset()
        val cols = (size.width / tile).toInt() + 1
        val rows = (size.height / tile).toInt() + 1
        for (r in 0 until rows) {
            val startCol = if (r % 2 == 0) 0 else 1
            var c = startCol
            while (c < cols) {
                val x = c * tile
                val y = r * tile
                path.addRect(androidx.compose.ui.geometry.Rect(x, y, x + tile, y + tile))
                c += 2
            }
        }
        drawPath(path = path, color = light)
    }
}
