package dev.treequill.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.ProfileDto
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.data.UserAnalyticsDto
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.MetricCard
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
    onOpenTab: (String) -> Unit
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile?.displayName ?: profile?.username ?: "Planter",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    val planText = when (state.effectivePlan) {
                        PlanTier.FREE -> "Plan: FREE ($acceptedTrees / 25 trees)"
                        PlanTier.PRO -> "Plan: PRO"
                        PlanTier.TEAM -> "Plan: TEAM"
                    }
                    Text(
                        text = "$planText  •  Streak: ${profile?.streakWeeks ?: 0} week(s)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh workspace")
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

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCard(
                    title = "Planted & Accepted",
                    value = acceptedTrees.toString(),
                    highlightWarning = if (unverifiedTrees > 0) "$unverifiedTrees missing proof photo" else null,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Verified Plantings",
                    value = (analytics?.totalRecords ?: 0).toString(),
                    subtitle = "Survival: $survivalLabel",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCard(
                    title = "Unique Species",
                    value = (analytics?.uniqueSpecies ?: 0).toString(),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Est. Annual CO2",
                    value = co2Label,
                    subtitle = "Rough estimate, not an offset credit",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenRecordPlanting,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Record planting", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { onOpenTab("care") },
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Outlined.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(" Certificates")
                }
            }
        }

        if (!state.bannerMessage.isNullOrBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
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
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f))) {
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
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent plantings", style = MaterialTheme.typography.titleLarge)
                if (state.allPlantings.size > 5) {
                    OutlinedButton(onClick = { onOpenTab("plantings") }) {
                        Text("View all (${state.allPlantings.size})")
                    }
                }
            }
        }

        val recent = state.allPlantings.take(6)
        if (recent.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("No trees logged yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tap Record planting, snap a quick proof photo at the pit, and Treequill tracks every stage.",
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
private fun OverviewPlantingCard(
    record: PlantingRecord,
    signedUrls: Map<String, String>,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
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
            onOpenTab = {}
        )
    }
}
