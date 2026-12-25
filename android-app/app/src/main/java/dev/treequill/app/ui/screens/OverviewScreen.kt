package dev.treequill.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.treequill.app.core.WebsiteContentCatalog
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.ProfileDto
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.data.UserAnalyticsDto
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.MetricCard
import dev.treequill.app.ui.components.PlanTierBadge
import dev.treequill.app.ui.components.PlantingPhotoThumbnails
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.components.SyncStatusBanner
import dev.treequill.app.ui.theme.TreequillColors
import dev.treequill.app.ui.theme.TreequillTheme
import java.util.Locale

@Composable
fun OverviewScreen(
    state: WorkspaceUiState,
    onRefresh: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenRecordPlanting: () -> Unit,
    onOpenPlantingDetail: (PlantingRecord) -> Unit,
    onOpenProSection: (ProToolsSection) -> Unit,
    onOpenTreesMap: () -> Unit,
    onOpenTreesTab: () -> Unit
) {
    val profile = state.profile
    val analytics = state.analytics
    val acceptedTrees = analytics?.totalTrees ?: state.syncedPlantings.sumOf { it.acceptedTreesCount.toLong() }
    val unverifiedTrees = analytics?.unverifiedTrees ?: state.syncedPlantings.filter {
        it.siteStatus == SiteStatus.ACTIVE && it.plantingPhotos.isEmpty()
    }.sumOf { it.treesCount.toLong() }

    val survivalLabel = analytics?.checkedSurvivalRate?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—"
    val co2Label = if (analytics != null && acceptedTrees > 0) {
        "${analytics.estimatedAnnualCo2KgLow.toInt()}–${analytics.estimatedAnnualCo2KgHigh.toInt()} kg/yr"
    } else {
        "0 kg/yr"
    }
    val displayName = profile?.displayName?.takeIf { it.isNotBlank() }
        ?: profile?.username
        ?: state.session?.email?.substringBefore("@")
        ?: "Planter"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Impact Card
        item {
            Spacer(Modifier.height(4.dp))
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(TreequillColors.HeroStart, TreequillColors.HeroEnd)
                            )
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Welcome back, $displayName",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = when (state.effectivePlan) {
                                    PlanTier.FREE -> "Free Tier • $acceptedTrees / 25 trees"
                                    PlanTier.PRO -> "Pro Forest Toolkit Active"
                                    PlanTier.TEAM -> "Team Stewardship Active"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TreequillColors.LeafMint
                            )
                        }
                        PlanTierBadge(plan = state.effectivePlan)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = acceptedTrees.toString(),
                                style = MaterialTheme.typography.headlineLarge,
                                color = Color.White
                            )
                            Text(
                                text = "Photo-verified living trees",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }

                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = Color(0xFFFFD166),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${profile?.streakWeeks ?: 0} wk streak",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onOpenRecordPlanting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = TreequillColors.ForestDark
                            ),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Record tree", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            enabled = !state.isLoading,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.isLoading) "..." else "Sync")
                        }
                    }
                }
            }
        }

        // Quick Explore & Website Parity Shortcut Strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    QuickActionPill(
                        label = "Sites Map",
                        icon = Icons.Outlined.Map,
                        onClick = onOpenTreesMap
                    )
                }
                item {
                    QuickActionPill(
                        label = "Community",
                        icon = Icons.Outlined.Leaderboard,
                        onClick = { onOpenProSection(ProToolsSection.COMMUNITY) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Teams",
                        icon = Icons.Outlined.Groups,
                        onClick = { onOpenProSection(ProToolsSection.TEAMS) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Verify QR",
                        icon = Icons.Outlined.QrCodeScanner,
                        onClick = { onOpenProSection(ProToolsSection.VERIFY) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Guides & 5-Yr",
                        icon = Icons.Outlined.MenuBook,
                        onClick = { onOpenProSection(ProToolsSection.GUIDES) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Sponsor",
                        icon = Icons.Outlined.VolunteerActivism,
                        onClick = { onOpenProSection(ProToolsSection.SPONSOR) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Pro Kit",
                        icon = Icons.Outlined.AutoAwesome,
                        onClick = { onOpenProSection(ProToolsSection.TOOLKIT) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Certificates",
                        icon = Icons.Outlined.PictureAsPdf,
                        onClick = { onOpenProSection(ProToolsSection.CERTIFICATES) }
                    )
                }
                item {
                    QuickActionPill(
                        label = "Reminders (${state.reminders.size})",
                        icon = Icons.Outlined.NotificationsActive,
                        onClick = { onOpenProSection(ProToolsSection.CARE) }
                    )
                }
            }
        }

        // Daily Nature Stewardship Reflection
        item {
            val morals = WebsiteContentCatalog.natureMoralThoughts
            val dayIdx = (java.time.LocalDate.now().dayOfYear) % morals.size
            val dailyMoral = morals[dayIdx]
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "NATURE THOUGHT • ${dailyMoral.theme.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "“${dailyMoral.quote}”",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = dailyMoral.reflection,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            SyncStatusBanner(
                isOffline = state.isOffline,
                isSyncing = state.isSyncing,
                pendingCount = state.pendingPlantings.size + state.pendingCheckInsCount,
                onSyncNow = onSyncNow
            )
        }

        // Crisp 2x2 Metrics Grid
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCard(
                    title = "Verified Sites",
                    value = (analytics?.totalRecords ?: 0).toString(),
                    subtitle = "Survival: $survivalLabel",
                    highlightWarning = if (unverifiedTrees > 0) "$unverifiedTrees unverified" else null,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Est. Annual CO₂",
                    value = co2Label,
                    subtitle = "${analytics?.uniqueSpecies ?: 0} unique species",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (!state.bannerMessage.isNullOrBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(
                        text = state.bannerMessage,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (!state.errorMessage.isNullOrBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                ) {
                    Text(
                        text = state.errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent plantings", style = MaterialTheme.typography.titleLarge)
                if (state.allPlantings.isNotEmpty()) {
                    TextButton(onClick = onOpenTreesTab) {
                        Text("All (${state.allPlantings.size})")
                    }
                }
            }
        }

        val recent = state.allPlantings.take(6)
        if (recent.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text("Start your living forest", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tap Plant below, snap a proof photo at the site, and Treequill verifies your trees and tracks growth over time.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(recent, key = { it.id }) { item ->
                OverviewPlantingCard(
                    record = item,
                    signedUrls = state.signedPhotoUrls,
                    onClick = { onOpenPlantingDetail(item) }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun OverviewPlantingCard(
    record: PlantingRecord,
    signedUrls: Map<String, String>,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(record.displaySpeciesName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${record.treesCount} tree(s) • ${record.condition.label} • ${record.plantingDate}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                when {
                    record.isPendingSync -> StatusPill(
                        label = "Pending sync",
                        containerColor = TreequillColors.BarkAmber.copy(alpha = 0.16f),
                        contentColor = TreequillColors.BarkAmber
                    )
                    record.plantingPhotos.isNotEmpty() -> StatusPill(
                        label = "Photo verified",
                        containerColor = TreequillColors.ForestAccent.copy(alpha = 0.15f),
                        contentColor = MaterialTheme.colorScheme.secondary
                    )
                    else -> StatusPill(
                        label = "No photo • 0 planted",
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        contentColor = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (!record.syncError.isNullOrBlank()) {
                Text(
                    text = "Sync paused: ${record.syncError}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            PlantingPhotoThumbnails(
                photos = record.plantingPhotos,
                signedUrls = signedUrls,
                localPhotoPath = record.localPhotoPath
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewOverviewScreen() {
    TreequillTheme {
        OverviewScreen(
            state = WorkspaceUiState(
                profile = ProfileDto(id = "u1", username = "kavachavyuha", displayName = "KavachaVyuha", streakWeeks = 2),
                analytics = UserAnalyticsDto(totalTrees = 12, totalRecords = 4, uniqueSpecies = 3, checkedSurvivalRate = 95.0),
                syncedPlantings = listOf(
                    PlantingRecord(
                        id = "p1",
                        customSpeciesName = "Neem",
                        condition = PlantCondition.SAPLING,
                        treesCount = 3,
                        plantingDate = "2026-12-10"
                    )
                )
            ),
            onRefresh = {},
            onSyncNow = {},
            onOpenRecordPlanting = {},
            onOpenPlantingDetail = {},
            onOpenProSection = {},
            onOpenTreesMap = {},
            onOpenTreesTab = {}
        )
    }
}
