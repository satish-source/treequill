package dev.treequill.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.treequill.app.BuildConfig
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.ui.theme.TreequillColors
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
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
    isOffline: Boolean = false,
    onOpenTimeline: (PlantingRecord) -> Unit,
    onOpenInMapsApp: (PlantingRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val bounds = remember(records) { MapPinProjector.computeBounds(records) }
    var selectedId by remember(records) { mutableStateOf(records.firstOrNull()?.id) }
    var useGridFallback by remember { mutableStateOf(false) }

    // Offline vector plotter state
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    var osmMapRef by remember { mutableStateOf<MapView?>(null) }

    val selectedRecord = remember(records, selectedId) {
        records.firstOrNull { it.id == selectedId } ?: records.firstOrNull()
    }

    fun fitMapToRecords() {
        val mapView = osmMapRef
        if (mapView != null && !useGridFallback && records.isNotEmpty()) {
            mapView.post {
                if (records.size == 1) {
                    val only = records.first()
                    mapView.controller.setZoom(16.0)
                    mapView.controller.animateTo(GeoPoint(only.latitude, only.longitude))
                } else {
                    val box = BoundingBox(bounds.maxLat, bounds.maxLng, bounds.minLat, bounds.minLng)
                    runCatching { mapView.zoomToBoundingBox(box, true, 72) }
                }
            }
        } else {
            zoom = 1f
            panOffset = Offset.Zero
        }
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Planting Sites Map (${records.size})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (useGridFallback) {
                                "Offline coordinate grid • Pinch/tap any pin"
                            } else {
                                "OpenStreetMap with offline tile cache • Tap a pin"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { fitMapToRecords() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Fit")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useGridFallback,
                        onClick = { useGridFallback = false },
                        label = { Text("Street Map") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = useGridFallback,
                        onClick = { useGridFallback = true },
                        label = { Text("Offline Grid") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                if (!useGridFallback) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        val configuredOnce = remember {
                            configureOsmdroid(context)
                            true
                        }
                        if (configuredOnce) {
                            val mapView = remember {
                                MapView(context).apply {
                                    setTileSource(TileSourceFactory.MAPNIK)
                                    setMultiTouchControls(true)
                                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                                    isTilesScaledToDpi = true
                                    maxZoomLevel = 19.0
                                    minZoomLevel = 3.0
                                }
                            }

                            DisposableEffect(lifecycleOwner, mapView) {
                                osmMapRef = mapView
                                val observer = LifecycleEventObserver { _, event ->
                                    when (event) {
                                        Lifecycle.Event.ON_RESUME -> mapView.onResume()
                                        Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                                        else -> Unit
                                    }
                                }
                                lifecycleOwner.lifecycle.addObserver(observer)
                                onDispose {
                                    lifecycleOwner.lifecycle.removeObserver(observer)
                                    mapView.onDetach()
                                    if (osmMapRef === mapView) osmMapRef = null
                                }
                            }

                            AndroidView(
                                factory = {
                                    if (records.size == 1) {
                                        val first = records.first()
                                        mapView.controller.setZoom(16.0)
                                        mapView.controller.setCenter(GeoPoint(first.latitude, first.longitude))
                                    } else {
                                        mapView.post {
                                            val box = BoundingBox(bounds.maxLat, bounds.maxLng, bounds.minLat, bounds.minLng)
                                            runCatching { mapView.zoomToBoundingBox(box, false, 72) }
                                        }
                                    }
                                    mapView
                                },
                                update = { mv ->
                                    mv.setUseDataConnection(!isOffline)
                                    mv.overlays.clear()
                                    records.forEach { rec ->
                                        val isSelected = rec.id == selectedRecord?.id
                                        val pinColor = pinColorForRecord(rec).toArgb()
                                        val marker = Marker(mv).apply {
                                            position = GeoPoint(rec.latitude, rec.longitude)
                                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                                            title = "${rec.displaySpeciesName} (${rec.treesCount})"
                                            snippet = rec.locationName ?: rec.plantingDate
                                            icon = createPinDrawable(context, pinColor, isSelected)
                                            setOnMarkerClickListener { _, _ ->
                                                selectedId = rec.id
                                                mv.controller.animateTo(GeoPoint(rec.latitude, rec.longitude))
                                                true
                                            }
                                        }
                                        mv.overlays.add(marker)
                                    }
                                    mv.invalidate()
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            // Material 3 48dp zoom buttons
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledIconButton(
                                    onClick = { mapView.controller.zoomIn() },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = "Zoom in")
                                }
                                FilledIconButton(
                                    onClick = { mapView.controller.zoomOut() },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Remove, contentDescription = "Zoom out")
                                }
                            }

                            if (isOffline) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "Offline: showing cached tiles (or switch to Offline Grid)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF163020), Color(0xFF214A31))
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

                            val gridColor = Color.White.copy(alpha = 0.08f)
                            for (i in 1..7) {
                                val gx = w * (i / 8f)
                                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                                val gy = h * (i / 8f)
                                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                            }

                            records.forEach { rec ->
                                val (nx, ny) = MapPinProjector.projectNormalized(rec.latitude, rec.longitude, bounds)
                                val px = ((nx * w) - cx) * zoom + cx + panOffset.x
                                val py = ((ny * h) - cy) * zoom + cy + panOffset.y
                                val isSelected = rec.id == selectedRecord?.id
                                val pinColor = pinColorForRecord(rec)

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

                        Surface(
                            color = Color.Black.copy(alpha = 0.55f),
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
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MapLegendDot(color = TreequillColors.LeafSoft, label = "Verified")
                    MapLegendDot(color = Color(0xFFD97706), label = "Pending")
                    MapLegendDot(color = Color(0xFFDC2626), label = "Unverified / Lost")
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
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tree Detail")
                        }
                        Button(
                            onClick = { onOpenInMapsApp(rec) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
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

private fun pinColorForRecord(rec: PlantingRecord): Color = when {
    rec.isPendingSync -> Color(0xFFD97706)
    rec.siteStatus == SiteStatus.LOST_ARCHIVED -> Color(0xFFDC2626)
    rec.plantingPhotos.isNotEmpty() -> Color(0xFF2E6F40)
    else -> Color(0xFFEF4444)
}

private fun configureOsmdroid(context: Context) {
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = "dev.treequill.app/${BuildConfig.VERSION_NAME}"
    val base = File(context.cacheDir, "osmdroid").apply { mkdirs() }
    val tiles = File(base, "tiles").apply { mkdirs() }
    cfg.osmdroidBasePath = base
    cfg.osmdroidTileCache = tiles
}

private fun createPinDrawable(context: Context, fillColor: Int, selected: Boolean): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = ((if (selected) 36f else 26f) * density).toInt().coerceAtLeast(24)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val radius = (sizePx / 2f) - (2f * density)

    if (selected) {
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x552E6F40
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, sizePx / 2f, haloPaint)
    }

    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, radius, ringPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, radius - (2.5f * density), fillPaint)

    return BitmapDrawable(context.resources, bmp)
}

@Composable
private fun MapLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
