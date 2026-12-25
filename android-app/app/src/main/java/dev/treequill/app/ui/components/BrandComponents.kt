package dev.treequill.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.treequill.app.data.PlanTier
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
fun InitialsAvatar(
    displayName: String,
    size: Dp = 40.dp,
    isPro: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val initials = displayName
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifEmpty { "TQ" }

    val ringColor = if (isPro) TreequillColors.ProGold else TreequillColors.LeafSoft.copy(alpha = 0.7f)
    val baseMod = Modifier
        .size(size)
        .clip(CircleShape)
        .border(width = if (isPro) 2.dp else 1.5.dp, color = ringColor, shape = CircleShape)
        .background(
            Brush.linearGradient(
                colors = listOf(TreequillColors.HeroStart, TreequillColors.HeroEnd)
            )
        )
    val clickableMod = if (onClick != null) baseMod.clickable(onClick = onClick) else baseMod

    Box(modifier = clickableMod, contentAlignment = Alignment.Center) {
        Text(
            text = initials,
            color = Color.White,
            style = if (size >= 56.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun PlanTierBadge(
    plan: PlanTier,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val isProOrTeam = plan == PlanTier.PRO || plan == PlanTier.TEAM
    val bg = if (isProOrTeam) TreequillColors.ProGoldContainer else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (isProOrTeam) Color(0xFF6B4204) else MaterialTheme.colorScheme.onSurfaceVariant
    val clickableModifier = if (onClick != null) {
        modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    } else {
        modifier
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(
            1.dp,
            if (isProOrTeam) TreequillColors.ProGold.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline
        ),
        modifier = clickableModifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isProOrTeam) {
                Icon(
                    imageVector = Icons.Outlined.WorkspacePremium,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = plan.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

data class NavBarItemSpec(
    val id: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

@Composable
fun PlayStoreBottomNavBar(
    leftItems: List<NavBarItemSpec>,
    rightItems: List<NavBarItemSpec>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onCenterPlantClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 10.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leftItems.forEach { item ->
                    NavDockSlot(
                        item = item,
                        selected = item.id == selectedId,
                        onClick = { onSelect(item.id) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Elevated center "+ Plant" action button (Play Store signature center CTA)
                Box(
                    modifier = Modifier.weight(1.1f),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        onClick = onCenterPlantClick,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .height(50.dp)
                            .width(68.dp)
                            .shadow(6.dp, RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Record a planting",
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Plant",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                rightItems.forEach { item ->
                    NavDockSlot(
                        item = item,
                        selected = item.id == selectedId,
                        onClick = { onSelect(item.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun NavDockSlot(
    item: NavBarItemSpec,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                    )
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = item.label,
                    tint = if (selected) activeColor else inactiveColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (item.badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .offset(x = (-6).dp, y = 2.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(TreequillColors.BarkAmber)
                )
            }
        }
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) activeColor else inactiveColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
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
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
        shape = RoundedCornerShape(16.dp),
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
                    colors = ButtonDefaults.outlinedButtonColors(),
                    modifier = Modifier.heightIn(min = 48.dp)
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
