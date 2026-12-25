package dev.treequill.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.treequill.app.core.Config
import dev.treequill.app.core.ImageSanitizer
import dev.treequill.app.core.PdfAndExportHelper
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.SanitizedPhoto
import dev.treequill.app.core.Validation
import dev.treequill.app.data.CheckInDraftPayload
import dev.treequill.app.data.CheckInStatus
import dev.treequill.app.data.GrowthCheckInDto
import dev.treequill.app.data.LossCause
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.CameraCaptureDialog
import dev.treequill.app.ui.components.PlantingPhotoThumbnails
import dev.treequill.app.ui.components.PlantingSitesMapCard
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.components.SyncStatusBanner
import dev.treequill.app.ui.theme.TreequillColors
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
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
                Text("My Forest Log (${state.allPlantings.size})", style = MaterialTheme.typography.headlineMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !showMapMode,
                        onClick = { showMapMode = false },
                        label = { Text("List") }
                    )
                    FilterChip(
                        selected = showMapMode,
                        onClick = { showMapMode = true },
                        label = { Text("Sites Map") }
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

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search species, site, or notes...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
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
                        label = { Text(item.label) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = "No plantings match this filter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else if (showMapMode) {
            item {
                PlantingSitesMapCard(
                    records = filtered,
                    signedUrls = state.signedPhotoUrls,
                    onOpenTimeline = { rec -> onOpenCheckIn(rec) },
                    onOpenInMapsApp = { rec ->
                        val uri = Uri.parse("geo:${rec.latitude},${rec.longitude}?q=${rec.latitude},${rec.longitude}(${Uri.encode(rec.displaySpeciesName)})")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            .onFailure { onFeedback("No map app installed.") }
                    }
                )
            }
        } else {
            items(filtered, key = { it.id }) { record ->
                Card(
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
                                    containerColor = TreequillColors.BarkAmber.copy(alpha = 0.16f),
                                    contentColor = TreequillColors.BarkAmber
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
                                    containerColor = TreequillColors.ForestAccent.copy(alpha = 0.16f),
                                    contentColor = MaterialTheme.colorScheme.secondary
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
                            OutlinedButton(onClick = { onOpenCheckIn(record) }) {
                                Icon(Icons.Outlined.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Growth timeline")
                            }
                            if (!record.isPendingSync) {
                                OutlinedButton(onClick = { onEditPlanting(record) }) {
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
                                    }
                                ) {
                                    Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("QR Tag")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val uri = Uri.parse("geo:${record.latitude},${record.longitude}?q=${record.latitude},${record.longitude}(${Uri.encode(record.displaySpeciesName)})")
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                        .onFailure { onFeedback("No map app installed.") }
                                }
                            ) {
                                Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Map")
                            }
                            IconButton(onClick = { deleteCandidate = record }) {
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
                    }
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrowthTimelineDialog(
    record: PlantingRecord,
    repository: TreequillRepository,
    onDismiss: () -> Unit,
    onReplantRequest: (PlantingRecord) -> Unit,
    onUpdated: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var checkIns by remember { mutableStateOf<List<GrowthCheckInDto>>(emptyList()) }
    var loadingTimeline by remember { mutableStateOf(!record.isPendingSync) }
    var checkedAt by remember { mutableStateOf(LocalDate.now().toString()) }
    var status by remember { mutableStateOf(CheckInStatus.HEALTHY) }
    var growthStage by remember { mutableStateOf(record.condition) }
    var survivedCountText by remember { mutableStateOf(record.treesCount.toString()) }
    var heightCmText by remember { mutableStateOf("") }
    var lossCause by remember { mutableStateOf<LossCause?>(null) }
    var archiveLost by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<SanitizedPhoto?>(null) }
    var showCamera by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                photo?.let { File(it.localPath).delete() }
                photo = ImageSanitizer.sanitizeUri(context, uri)
            } catch (ex: Throwable) {
                errorMsg = SafeErrors.toSafeMessage(ex)
            }
        }
    }

    LaunchedEffect(record.id) {
        if (!record.isPendingSync && repository.isNetworkConnected()) {
            try {
                checkIns = repository.api.fetchCheckIns(record.id)
            } catch (ex: Throwable) {
                errorMsg = SafeErrors.toSafeMessage(ex)
            }
        }
        loadingTimeline = false
    }

    val showLossCause = status == CheckInStatus.DAMAGED || status == CheckInStatus.DEAD || status == CheckInStatus.STRESSED
    val canArchive = (status == CheckInStatus.DEAD || (status == CheckInStatus.DAMAGED && survivedCountText == "0")) &&
        record.siteStatus == SiteStatus.ACTIVE && !record.isPendingSync

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Growth timeline: ${record.displaySpeciesName}") },
                    navigationIcon = {
                        IconButton(onClick = { if (!submitting) onDismiss() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!record.isPendingSync) {
                    OutlinedButton(
                        onClick = { onReplantRequest(record) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Replant new sapling at this exact spot")
                    }
                }

                Text("Add growth & survival check-in", style = MaterialTheme.typography.titleLarge)

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = checkedAt,
                        onValueChange = { checkedAt = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = survivedCountText,
                        onValueChange = { survivedCountText = it },
                        label = { Text("Survived count") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                EnumDropdownField(
                    label = "Tree health status",
                    selectedLabel = status.label,
                    options = CheckInStatus.entries.map { it to it.label },
                    onSelected = { next ->
                        status = next
                        if (next == CheckInStatus.DEAD) {
                            survivedCountText = "0"
                            if (record.siteStatus == SiteStatus.ACTIVE) archiveLost = true
                        } else if (next == CheckInStatus.THRIVING || next == CheckInStatus.HEALTHY) {
                            lossCause = null
                            archiveLost = false
                        }
                    }
                )

                EnumDropdownField(
                    label = "Current growth stage",
                    selectedLabel = growthStage.label,
                    options = PlantCondition.entries.map { it to it.label },
                    onSelected = { growthStage = it }
                )

                if (showLossCause) {
                    EnumDropdownField(
                        label = "Loss / stress cause",
                        selectedLabel = lossCause?.label ?: "Select cause (optional)",
                        options = LossCause.entries.map { it to it.label },
                        onSelected = { lossCause = it }
                    )
                }

                OutlinedTextField(
                    value = heightCmText,
                    onValueChange = { heightCmText = it },
                    label = { Text("Height in cm (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Field notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                if (canArchive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = archiveLost, onCheckedChange = { archiveLost = it })
                        Text("Archive spot as lost (frees active Free-plan slots)")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { showCamera = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera proof")
                    }
                    OutlinedButton(
                        onClick = {
                            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery")
                    }
                }

                photo?.let { p ->
                    Text(
                        "Photo ready (${p.sizeBytes / 1024} KB, EXIF stripped)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                errorMsg?.let { errText ->
                    Text(
                        text = errText,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Button(
                    onClick = {
                        val err = Validation.validateCheckInInput(checkedAt, survivedCountText, heightCmText)
                        if (err != null) {
                            errorMsg = err
                            return@Button
                        }
                        val draft = CheckInDraftPayload(
                            checkedAt = checkedAt.trim(),
                            status = status,
                            growthStage = growthStage,
                            survivedCount = survivedCountText.trim().toInt(),
                            heightCm = heightCmText.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
                            lossCause = if (showLossCause) lossCause else null,
                            notes = notes.trim().takeIf { it.isNotEmpty() },
                            archiveLostSpot = canArchive && archiveLost
                        )
                        submitting = true
                        errorMsg = null
                        scope.launch {
                            try {
                                val msg = repository.saveCheckInOfflineFirst(record.id, draft, photo)
                                onUpdated(msg)
                            } catch (ex: Throwable) {
                                errorMsg = SafeErrors.toSafeMessage(ex)
                            } finally {
                                submitting = false
                            }
                        }
                    },
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (submitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Save check-in")
                    }
                }

                Text("History", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
                if (loadingTimeline) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                } else if (checkIns.isEmpty()) {
                    Text(
                        "No growth check-ins recorded for this planting yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    checkIns.forEach { ci ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${ci.checkedAt}  •  ${ci.status.label}  •  ${ci.survivedCount} survived",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                ci.growthStage?.let { st ->
                                    Text("Stage: ${st.label}", style = MaterialTheme.typography.bodyMedium)
                                }
                                ci.heightCm?.let { h ->
                                    Text("Height: $h cm", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (!ci.notes.isNullOrBlank()) {
                                    Text(ci.notes, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showCamera) {
        CameraCaptureDialog(
            onCaptured = { rawFile ->
                showCamera = false
                scope.launch {
                    try {
                        photo?.let { File(it.localPath).delete() }
                        photo = ImageSanitizer.sanitizeFile(context, rawFile)
                    } catch (ex: Throwable) {
                        errorMsg = SafeErrors.toSafeMessage(ex)
                    } finally {
                        rawFile.delete()
                    }
                }
            },
            onDismiss = { showCamera = false }
        )
    }
}
