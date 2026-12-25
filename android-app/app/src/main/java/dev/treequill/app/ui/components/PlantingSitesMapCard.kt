package dev.treequill.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.ui.theme.TreequillColors
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max

data class MapBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLng: Double,
    val maxLng: Double
)

object MapPinProjector {
    fun computeBounds(records: List<PlantingRecord>): MapBounds {
        if (records.isEmpty()) return MapBounds(12.9, 13.0, 77.5, 77.6)
        val rawMinLat = records.minOf { it.latitude }
        val rawMaxLat = records.maxOf { it.latitude }
        val rawMinLng = records.minOf { it.longitude }
        val rawMaxLng = records.maxOf { it.longitude }

        val latSpan = max(0.008, rawMaxLat - rawMinLat)
        val lngSpan = max(0.008, rawMaxLng - rawMinLng)
        val latCenter = (rawMinLat + rawMaxLat) / 2.0
        val lngCenter = (rawMinLng + rawMaxLng) / 2.0
        return MapBounds(
            minLat = latCenter - latSpan * 0.65,
            maxLat = latCenter + latSpan * 0.65,
            minLng = lngCenter - lngSpan * 0.65,
            maxLng = lngCenter + lngSpan * 0.65
        )
    }

    fun projectNormalized(lat: Double, lng: Double, bounds: MapBounds): Pair<Float, Float> {
        val lngSpan = (bounds.maxLng - bounds.minLng).coerceAtLeast(1e-5)
        val latSpan = (bounds.maxLat - bounds.minLat).coerceAtLeast(1e-5)
        val x = ((lng - bounds.minLng) / lngSpan).toFloat().coerceIn(0.06f, 0.94f)
        // North up (higher lat => smaller y)
        val y = (1.0 - (lat - bounds.minLat) / latSpan).toFloat().coerceIn(0.06f, 0.94f)
        return x to y
    }
}

@Composable
fun PlantingSitesMapCard(
    records: List<PlantingRecord>,
    signedUrls: Map<String, String>,
    onOpenTimeline: (PlantingRecord) -> Unit,
    onOpenInMapsApp: (PlantingRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val bounds = remember(records) { MapPinProjector.computeBounds(records) }
    var selectedId by remember(records) { mutableStateOf(records.firstOrNull()?.id) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val selectedRecord = remember(records, selectedId) {
        records.firstOrNull { it.id == selectedId } ?: records.firstOrNull()
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Planting Sites Map (${records.size})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Pinch/drag to zoom • Tap a pin to inspect",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            zoom = 1f
                            panOffset = Offset.Zero
                        }
                    ) {
                        Icon(Icons.Outlined.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Fit")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF0A2E25), Color(0xFF103F33))
                            )
                        )
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                zoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                                val maxOffsetX = (canvasSize.width * (zoom - 1f)) / 2f + 160f
                                val maxOffsetY = (canvasSize.height * (zoom - 1f)) / 2f + 160f
                                panOffset = Offset(
                                    x = (panOffset.x + pan.x).coerceIn(-maxOffsetX, maxOffsetX),
                                    y = (panOffset.y + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                )
                            }
                        }
                        .pointerInput(records, zoom, panOffset, canvasSize) {
                            detectTapGestures { tap ->
                                val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                                val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                                val cx = w / 2f
                                val cy = h / 2f
                                val nearest = records.minByOrNull { rec ->
                                    val (nx, ny) = MapPinProjector.projectNormalized(rec.latitude, rec.longitude, bounds)
                                    val px = ((nx * w) - cx) * zoom + cx + panOffset.x
                                    val py = ((ny * h) - cy) * zoom + cy + panOffset.y
                                    hypot(tap.x - px, tap.y - py)
                                }
                                if (nearest != null) {
                                    val (nx, ny) = MapPinProjector.projectNormalized(nearest.latitude, nearest.longitude, bounds)
                                    val px = ((nx * w) - cx) * zoom + cx + panOffset.x
                                    val py = ((ny * h) - cy) * zoom + cy + panOffset.y
                                    if (hypot(tap.x - px, tap.y - py) <= 64f) {
                                        selectedId = nearest.id
                                    }
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val cx = w / 2f
                        val cy = h / 2f

                        // Topographic coordinate graticule grid
                        val gridColor = Color.White.copy(alpha = 0.08f)
                        for (i in 1..7) {
                            val gx = w * (i / 8f)
                            drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                            val gy = h * (i / 8f)
                            drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                        }

                        // Draw pins
                        records.forEach { rec ->
                            val (nx, ny) = MapPinProjector.projectNormalized(rec.latitude, rec.longitude, bounds)
                            val px = ((nx * w) - cx) * zoom + cx + panOffset.x
                            val py = ((ny * h) - cy) * zoom + cy + panOffset.y
                            val isSelected = rec.id == selectedRecord?.id

                            val pinColor = when {
                                rec.isPendingSync -> TreequillColors.BarkAmber
                                rec.siteStatus == SiteStatus.LOST_ARCHIVED -> Color(0xFFEF4444)
                                rec.plantingPhotos.isNotEmpty() -> TreequillColors.LeafSoft
                                else -> Color(0xFFF87171)
                            }

                            if (isSelected) {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.28f),
                                    radius = 28f,
                                    center = Offset(px, py)
                                )
                            }
                            drawCircle(
                                color = Color.White,
                                radius = if (isSelected) 16f else 12f,
                                center = Offset(px, py)
                            )
                            drawCircle(
                                color = pinColor,
                                radius = if (isSelected) 12f else 9f,
                                center = Offset(px, py)
                            )
                        }
                    }

                    // Bottom-left coordinate bounds indicator
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        val centerLat = (bounds.minLat + bounds.maxLat) / 2.0
                        val centerLng = (bounds.minLng + bounds.maxLng) / 2.0
                        Text(
                            text = String.format(Locale.US, "Center %.3f, %.3f • %.1fx", centerLat, centerLng, zoom),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Legend row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MapLegendDot(color = TreequillColors.LeafSoft, label = "Verified")
                    MapLegendDot(color = TreequillColors.BarkAmber, label = "Pending")
                    MapLegendDot(color = Color(0xFFF87171), label = "Unverified / Lost")
                }
            }
        }

        selectedRecord?.let { rec ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rec.displaySpeciesName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${rec.treesCount} tree(s) • ${rec.condition.label} • ${rec.plantingDate}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            label = if (rec.plantingPhotos.isNotEmpty() || rec.localPhotoPath != null) "Photo OK" else "Needs photo",
                            containerColor = if (rec.plantingPhotos.isNotEmpty() || rec.localPhotoPath != null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                            },
                            contentColor = if (rec.plantingPhotos.isNotEmpty() || rec.localPhotoPath != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                    Text(
                        text = listOfNotNull(
                            rec.locationName?.takeIf { it.isNotBlank() },
                            String.format(Locale.US, "%.5f, %.5f", rec.latitude, rec.longitude)
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PlantingPhotoThumbnails(
                        photos = rec.plantingPhotos,
                        signedUrls = signedUrls,
                        localPhotoPath = rec.localPhotoPath
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onOpenTimeline(rec) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Timeline")
                        }
                        Button(
                            onClick = { onOpenInMapsApp(rec) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Navigate")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
