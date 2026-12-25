package dev.treequill.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.treequill.app.core.Config
import dev.treequill.app.core.PdfAndExportHelper
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.EmptyStateCard
import dev.treequill.app.ui.components.ErrorRetryCard
import dev.treequill.app.ui.components.LoadingStateCard
import dev.treequill.app.ui.components.PlantingPhotoThumbnails
import dev.treequill.app.ui.components.PlantingSitesMapCard
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.components.SyncStatusBanner
import kotlinx.coroutines.launch
import java.util.Locale

private enum class PlantingFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    VERIFIED("Verified"),
    PENDING("Pending sync"),
    LOST_OR_REPLANTED("Lost / Replanted")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlantingsScreen(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    initialMapMode: Boolean = false,
    onSyncNow: () -> Unit,
    onOpenRecordPlanting: () -> Unit = {},
    onEditPlanting: (PlantingRecord) -> Unit,
    onReplantFrom: (PlantingRecord) -> Unit,
    onOpenCheckIn: (PlantingRecord) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PlantingFilter.ALL) }
    var showMapMode by remember(initialMapMode) { mutableStateOf(initialMapMode) }
    var deleteCandidate by remember { mutableStateOf<PlantingRecord?>(null) }

    val filtered = remember(state.allPlantings, searchQuery, filter) {
        val q = searchQuery.trim().lowercase()
        state.allPlantings.filter { record ->
            val matchesFilter = when (filter) {
                PlantingFilter.ALL -> true
                PlantingFilter.ACTIVE -> !record.isPendingSync && record.siteStatus == SiteStatus.ACTIVE
                PlantingFilter.VERIFIED -> !record.isPendingSync && record.plantingPhotos.isNotEmpty()
                PlantingFilter.PENDING -> record.isPendingSync
                PlantingFilter.LOST_OR_REPLANTED -> record.siteStatus != SiteStatus.ACTIVE
            }
            val matchesQuery = q.isEmpty() ||
                record.displaySpeciesName.lowercase().contains(q) ||
                (record.locationName ?: "").lowercase().contains(q) ||
                (record.notes ?: "").lowercase().contains(q)
            matchesFilter && matchesQuery
        }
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
                Text(
                    "My Forest (${state.allPlantings.size})",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !showMapMode,
                        onClick = { showMapMode = false },
                        label = { Text("List") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = showMapMode,
                        onClick = { showMapMode = true },
                        label = { Text("Map") },
                        modifier = Modifier.heightIn(min = 48.dp)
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

        if (!state.errorMessage.isNullOrBlank()) {
            item {
                ErrorRetryCard(
                    message = state.errorMessage,
                    onRetry = { scope.launch { repository.refreshFromCloud(syncFirst = true) } }
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search species, site, or notes...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PlantingFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        if (state.isLoading && state.allPlantings.isEmpty()) {
            item {
                LoadingStateCard(message = "Loading your planted trees...")
            }
        } else if (state.allPlantings.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No planted trees recorded yet",
                    subtitle = "Tap Record tree below, capture a proof photo at the site, and watch your grove grow.",
                    icon = Icons.Outlined.Park,
                    actionLabel = "Record first tree",
                    onAction = onOpenRecordPlanting
                )
            }
        } else if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No matching plantings",
                    subtitle = "Try clearing your search or switching the status filter.",
                    icon = Icons.Outlined.Search,
                    actionLabel = "Clear filters",
                    onAction = {
                        searchQuery = ""
                        filter = PlantingFilter.ALL
                    }
                )
            }
        } else if (showMapMode) {
            item {
                PlantingSitesMapCard(
                    records = filtered,
                    signedUrls = state.signedPhotoUrls,
                    isOffline = state.isOffline,
                    onOpenTimeline = { rec -> onOpenCheckIn(rec) },
                    onOpenInMapsApp = { rec ->
                        val uri = Uri.parse("geo:${rec.latitude},${rec.longitude}?q=${recordLabelUri(rec)}")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            .onFailure { onFeedback("No map app installed.") }
                    }
                )
            }
        } else {
            items(filtered, key = { it.id }) { record ->
                Card(
                    onClick = { onOpenCheckIn(record) },
                    shape = RoundedCornerShape(18.dp),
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
                                record.siteStatus == SiteStatus.LOST_ARCHIVED -> StatusPill(
                                    label = "Archived loss",
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                                record.siteStatus == SiteStatus.REPLANTED -> StatusPill(
                                    label = "Replanted",
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                record.plantingPhotos.isNotEmpty() -> StatusPill(
                                    label = "Verified",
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

                        val coordsText = String.format(Locale.US, "%.4f, %.4f", record.latitude, record.longitude)
                        Text(
                            text = listOfNotNull(
                                record.locationName?.takeIf { it.isNotBlank() },
                                record.protectionType.label,
                                coordsText
                            ).joinToString("  •  "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!record.notes.isNullOrBlank()) {
                            Text(record.notes, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (!record.syncError.isNullOrBlank()) {
                            Text(
                                text = "Sync error: ${record.syncError}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        PlantingPhotoThumbnails(
                            photos = record.plantingPhotos,
                            signedUrls = state.signedPhotoUrls,
                            localPhotoPath = record.localPhotoPath
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenCheckIn(record) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Timeline")
                            }
                            if (!record.isPendingSync) {
                                OutlinedButton(
                                    onClick = { onEditPlanting(record) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit / Photo")
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            try {
                                                val siteUrl = Config.getSupabaseConfig(context).siteUrl
                                                val file = PdfAndExportHelper.createAndShareTreeTagPdf(context, record, siteUrl)
                                                PdfAndExportHelper.shareFile(
                                                    context,
                                                    file,
                                                    "application/pdf",
                                                    "Treequill QR Stake Tag"
                                                )
                                                onFeedback("QR tree tag saved to Downloads/Treequill.")
                                            } catch (ex: Throwable) {
                                                onFeedback(SafeErrors.toSafeMessage(ex))
                                            }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("QR Tag")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val uri = Uri.parse("geo:${record.latitude},${record.longitude}?q=${recordLabelUri(record)}")
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                        .onFailure { onFeedback("No map app installed.") }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Map")
                            }
                            IconButton(
                                onClick = { deleteCandidate = record },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "Delete planting",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Remove planting record?") },
            text = {
                Text(
                    if (target.isPendingSync) {
                        "Delete this unsynced offline planting and its locally saved photo?"
                    } else {
                        "Remove ${target.displaySpeciesName} (${target.treesCount} tree(s)) from your active list?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        if (target.isPendingSync && !target.clientMutationId.isNullOrBlank()) {
                            repository.removePendingPlanting(target.clientMutationId)
                            onFeedback("Unsynced planting removed.")
                        } else {
                            scope.launch {
                                try {
                                    repository.api.softDeletePlanting(target.id)
                                    repository.refreshFromCloud(syncFirst = false)
                                    onFeedback("Planting record removed.")
                                } catch (ex: Throwable) {
                                    onFeedback(SafeErrors.toSafeMessage(ex))
                                }
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteCandidate = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun recordLabelUri(record: PlantingRecord): String =
    "${record.latitude},${record.longitude}(${Uri.encode(record.displaySpeciesName)})"
