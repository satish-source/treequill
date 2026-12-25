package dev.treequill.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.treequill.app.core.CareCheckInHelper
import dev.treequill.app.core.CareUrgency
import dev.treequill.app.core.WebsiteContentCatalog
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.ProfileDto
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.data.UserAnalyticsDto
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.EmptyStateCard
import dev.treequill.app.ui.components.ErrorRetryCard
import dev.treequill.app.ui.components.LoadingStateCard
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
    val streakWeeks = profile?.streakWeeks ?: 0

    val careTasks = remember(state.allPlantings, state.reminders) {
        CareCheckInHelper.buildTodayCareTasks(state.allPlantings, state.reminders)
    }
    val celebrationText = remember(acceptedTrees, streakWeeks) {
        CareCheckInHelper.milestoneCelebration(acceptedTrees, streakWeeks)
    }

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
                                text = "Photo-verified living trees • Survival $survivalLabel",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f)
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
                                    text = "$streakWeeks wk streak",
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
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Record planting", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            enabled = !state.isLoading,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.height(52.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.isLoading) "..." else "Sync")
                        }
                    }
                }
            }
        }

        if (state.isLoading && state.allPlantings.isEmpty() && state.profile == null) {
            item {
                LoadingStateCard(message = "Loading your trees & care schedule...")
            }
        }

        // Sync & Error status
        item {
            SyncStatusBanner(
                isOffline = state.isOffline,
                isSyncing = state.isSyncing,
                pendingCount = state.pendingPlantings.size + state.pendingCheckInsCount,
                onSyncNow = onSyncNow
            )
        }

        if (!state.errorMessage.isNullOrBlank()) {
            item {
                ErrorRetryCard(
                    message = state.errorMessage,
                    onRetry = onRefresh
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

        // Duolingo-inspired Streak & Milestone Celebration
        if (celebrationText != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TreequillColors.ProGoldContainer,
                    border = BorderStroke(1.dp, TreequillColors.ProGold.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EmojiEvents,
                            contentDescription = null,
                            tint = Color(0xFF7B5008),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = celebrationText,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF6B4204),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Planta-inspired "What needs care today" Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (careTasks.isEmpty()) Icons.Outlined.CheckCircle else Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (careTasks.isEmpty()) "Today's check-ins" else "What needs care today (${careTasks.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        TextButton(
                            onClick = { onOpenProSection(ProToolsSection.CARE) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("All (${state.reminders.size})")
                        }
                    }

                    if (careTasks.isEmpty()) {
                        Text(
                            text = if (state.allPlantings.isEmpty()) {
                                "Record your first planting to get automatic watering & survival check-ins."
                            } else {
                                "All trees are caught up for today! Keep your $streakWeeks-week care streak alive."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        careTasks.forEach { task ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StatusPill(
                                                label = when (task.urgency) {
                                                    CareUrgency.OVERDUE -> "Overdue"
                                                    CareUrgency.DUE_TODAY -> "Due today"
                                                    CareUrgency.SUGGESTED_CHECKIN -> "Check-in"
                                                },
                                                containerColor = when (task.urgency) {
                                                    CareUrgency.OVERDUE -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                                                    CareUrgency.DUE_TODAY -> TreequillColors.BarkAmber.copy(alpha = 0.18f)
                                                    CareUrgency.SUGGESTED_CHECKIN -> MaterialTheme.colorScheme.primaryContainer
                                                },
                                                contentColor = when (task.urgency) {
                                                    CareUrgency.OVERDUE -> MaterialTheme.colorScheme.error
                                                    CareUrgency.DUE_TODAY -> MaterialTheme.colorScheme.tertiary
                                                    CareUrgency.SUGGESTED_CHECKIN -> MaterialTheme.colorScheme.primary
                                                }
                                            )
                                        }
                                        Text(task.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = task.reason,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            val linked = task.plantingRecord
                                            if (linked != null) {
                                                onOpenPlantingDetail(linked)
                                            } else {
                                                onOpenProSection(ProToolsSection.CARE)
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(if (task.plantingRecord != null) "Check in" else "View")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Focused Shortcuts Strip (>= 48dp targets)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    QuickActionPill("Sites Map", Icons.Outlined.Map, onOpenTreesMap)
                }
                item {
                    QuickActionPill("Community", Icons.Outlined.Leaderboard) { onOpenProSection(ProToolsSection.COMMUNITY) }
                }
                item {
                    QuickActionPill("Teams", Icons.Outlined.Groups) { onOpenProSection(ProToolsSection.TEAMS) }
                }
                item {
                    QuickActionPill("Verify QR", Icons.Outlined.QrCodeScanner) { onOpenProSection(ProToolsSection.VERIFY) }
                }
                item {
                    QuickActionPill("Guides", Icons.Outlined.MenuBook) { onOpenProSection(ProToolsSection.GUIDES) }
                }
                item {
                    QuickActionPill("Sponsor", Icons.Outlined.VolunteerActivism) { onOpenProSection(ProToolsSection.SPONSOR) }
                }
                item {
                    QuickActionPill("Field Kit", Icons.Outlined.AutoAwesome) { onOpenProSection(ProToolsSection.TOOLKIT) }
                }
            }
        }

        // Metrics Grid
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
                    Text(text = "“${dailyMoral.quote}”", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = dailyMoral.reflection,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    TextButton(
                        onClick = onOpenTreesTab,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("All (${state.allPlantings.size})")
                    }
                }
            }
        }

        val recent = state.allPlantings.take(6)
        if (recent.isEmpty() && !state.isLoading) {
            item {
                EmptyStateCard(
                    title = "Start your living forest",
                    subtitle = "Tap Record planting, snap a proof photo at the site, and Treequill verifies your trees and tracks growth over time.",
                    icon = Icons.Outlined.Park,
                    actionLabel = "Record first planting",
                    onAction = onOpenRecordPlanting
                )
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
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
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
                        containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.tertiary
                    )
                    record.plantingPhotos.isNotEmpty() -> StatusPill(
                        label = "Photo verified",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary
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
