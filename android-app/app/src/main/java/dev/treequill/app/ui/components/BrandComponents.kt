package dev.treequill.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.treequill.app.data.PlantingPhotoDto
import dev.treequill.app.ui.theme.TreequillColors
import dev.treequill.app.ui.theme.TreequillTheme
import java.io.File

@Composable
fun TreequillLogoMark(size: Dp = 36.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = TreequillColors.ForestDark,
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f)
        )
        val leafPath = Path().apply {
            moveTo(w * 0.76f, h * 0.22f)
            cubicTo(w * 0.45f, h * 0.22f, w * 0.24f, h * 0.43f, w * 0.26f, h * 0.74f)
            cubicTo(w * 0.57f, h * 0.76f, w * 0.78f, h * 0.55f, w * 0.76f, h * 0.22f)
            close()
        }
        drawPath(leafPath, color = TreequillColors.LeafSoft)
        drawLine(
            color = TreequillColors.ForestDark,
            start = Offset(w * 0.28f, h * 0.76f),
            end = Offset(w * 0.70f, h * 0.28f),
            strokeWidth = w * 0.06f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = TreequillColors.LeafMint,
            radius = w * 0.07f,
            center = Offset(w * 0.25f, h * 0.77f),
            style = Stroke(width = w * 0.03f)
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun MetricCard(
    title: String,
    value: String,
    subtitle: String? = null,
    highlightWarning: String? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!highlightWarning.isNullOrBlank()) {
                Text(
                    text = highlightWarning,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }
    }
}

@Composable
fun SyncStatusBanner(
    isOffline: Boolean,
    isSyncing: Boolean,
    pendingCount: Int,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isOffline && pendingCount == 0 && !isSyncing) return

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isOffline) Icons.Outlined.CloudOff else Icons.Outlined.CloudSync,
                    contentDescription = null,
                    tint = if (isOffline) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = when {
                            isOffline -> "Offline field mode"
                            isSyncing -> "Syncing queued trees & photos..."
                            else -> "$pendingCount pending record(s) ready to sync"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = if (isOffline) {
                            "New trees & photos save locally on this phone and auto-upload once online."
                        } else {
                            "Photos compressed & stored safely until verified on server."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!isOffline && pendingCount > 0) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.outlinedButtonColors()
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Sync now")
                    }
                }
            }
        }
    }
}

@Composable
fun PlantingPhotoThumbnails(
    photos: List<PlantingPhotoDto>,
    signedUrls: Map<String, String>,
    localPhotoPath: String?,
    modifier: Modifier = Modifier
) {
    val models = buildList<Any> {
        if (!localPhotoPath.isNullOrBlank()) {
            val file = File(localPhotoPath)
            if (file.exists()) add(file)
        }
        photos.forEach { photo ->
            signedUrls[photo.storagePath]?.let { add(it) }
        }
    }

    if (models.isEmpty()) return

    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(models) { model ->
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 72.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = model,
                    contentDescription = "Planting proof photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewComponents() {
    TreequillTheme {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TreequillLogoMark()
                Text("Treequill", style = MaterialTheme.typography.titleLarge)
            }
            MetricCard(
                title = "Planted & Accepted Trees",
                value = "42",
                subtitle = "Verified with site proof photos"
            )
            SyncStatusBanner(isOffline = true, isSyncing = false, pendingCount = 2, onSyncNow = {})
        }
    }
}
