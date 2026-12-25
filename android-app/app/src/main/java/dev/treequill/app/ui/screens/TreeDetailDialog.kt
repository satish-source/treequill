package dev.treequill.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import dev.treequill.app.core.ImageSanitizer
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.SanitizedPhoto
import dev.treequill.app.core.Validation
import dev.treequill.app.data.CheckInDraftPayload
import dev.treequill.app.data.CheckInStatus
import dev.treequill.app.data.GrowthCheckInDto
import dev.treequill.app.data.LossCause
import dev.treequill.app.data.PendingCheckInEntity
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantingPhotoDto
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.SiteStatus
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.ui.components.CameraCaptureDialog
import dev.treequill.app.ui.components.EmptyStateCard
import dev.treequill.app.ui.components.ErrorRetryCard
import dev.treequill.app.ui.components.LoadingStateCard
import dev.treequill.app.ui.components.OfflineNoticeCard
import dev.treequill.app.ui.components.PlantingPhotoThumbnails
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.theme.TreequillColors
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    val state by repository.state.collectAsState()

    var checkIns by remember(record.id) { mutableStateOf(repository.loadCachedCheckIns(record.id)) }
    val pendingCheckIns = remember(record.id, state.pendingCheckInsCount, state.pendingPlantings) {
        repository.listPendingCheckInsForPlanting(record.id)
    }
    var loadingTimeline by remember(record.id) { mutableStateOf(!record.isPendingSync && !state.isOffline) }
    var timelineLoadError by remember(record.id) { mutableStateOf<String?>(null) }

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

    val nextReminder = remember(record.id, state.reminders) {
        state.reminders
            .filter { it.plantingId == record.id && it.status == "pending" }
            .minByOrNull { it.scheduledFor }
    }

    val maxPhotosOnPlan = when (state.effectivePlan) {
        PlanTier.TEAM -> 10
        PlanTier.PRO -> 5
        PlanTier.FREE -> 1
    }
    val canAttachMorePhotos = record.plantingPhotos.size < maxPhotosOnPlan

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

    suspend fun loadCheckIns() {
        timelineLoadError = null
        if (record.isPendingSync) {
            loadingTimeline = false
            return
        }
        loadingTimeline = true
        try {
            checkIns = repository.fetchCheckInsWithCache(record.id)
        } catch (ex: Throwable) {
            if (!SafeErrors.isNetworkError(ex)) {
                timelineLoadError = SafeErrors.toSafeMessage(ex)
            }
        } finally {
            loadingTimeline = false
        }
    }

    LaunchedEffect(record.id) {
        loadCheckIns()
    }

    val showLossCause = status == CheckInStatus.DAMAGED || status == CheckInStatus.DEAD || status == CheckInStatus.STRESSED
    val canArchive = (status == CheckInStatus.DEAD || (status == CheckInStatus.DAMAGED && survivedCountText == "0")) &&
        record.siteStatus == SiteStatus.ACTIVE && !record.isPendingSync

    val latestHealth = checkIns.firstOrNull()?.status
    val photosByCheckInId = remember(record.plantingPhotos) {
        record.plantingPhotos.filter { !it.checkinId.isNullOrBlank() }.groupBy { it.checkinId!! }
    }
    val initialProofPhotos = remember(record.plantingPhotos) {
        record.plantingPhotos.filter { it.checkinId.isNullOrBlank() }
    }

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(record.displaySpeciesName, style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!submitting) onDismiss() },
                            modifier = Modifier.size(48.dp)
                        ) {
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Tree Header + Growth Stage Progress + Next Check-In
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(record.displaySpeciesName, style = MaterialTheme.typography.headlineMedium)
                                record.species?.scientificName?.takeIf { it.isNotBlank() }?.let { sci ->
                                    Text(sci, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = "${record.treesCount} tree(s) • Planted ${record.plantingDate} • ${record.protectionType.label}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = latestHealth?.label ?: record.siteStatus.label,
                                containerColor = when (latestHealth) {
                                    CheckInStatus.THRIVING, CheckInStatus.HEALTHY -> MaterialTheme.colorScheme.primaryContainer
                                    CheckInStatus.STRESSED -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                                    CheckInStatus.DAMAGED, CheckInStatus.DEAD -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                                    null -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = when (latestHealth) {
                                    CheckInStatus.THRIVING, CheckInStatus.HEALTHY -> MaterialTheme.colorScheme.primary
                                    CheckInStatus.STRESSED -> MaterialTheme.colorScheme.tertiary
                                    CheckInStatus.DAMAGED, CheckInStatus.DEAD -> MaterialTheme.colorScheme.error
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        if (record.plantingPhotos.isNotEmpty() || !record.localPhotoPath.isNullOrBlank()) {
                            PlantingPhotoThumbnails(
                                photos = record.plantingPhotos,
                                signedUrls = state.signedPhotoUrls,
                                localPhotoPath = record.localPhotoPath
                            )
                        }

                        // Visual 5-Stage Growth Stepper (Forest-inspired)
                        GrowthStageStepper(currentCondition = record.condition)

                        // Next scheduled care check-in
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = if (nextReminder != null) {
                                            "Next check-in: ${nextReminder.scheduledFor.take(10)}"
                                        } else {
                                            "Next check-in: Flexible"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = nextReminder?.title ?: "Log height & a site photo every 14–30 days to monitor survival.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val uri = Uri.parse("geo:${record.latitude},${record.longitude}?q=${record.latitude},${record.longitude}(${Uri.encode(record.displaySpeciesName)})")
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Navigate")
                            }
                            if (!record.isPendingSync) {
                                OutlinedButton(
                                    onClick = { onReplantRequest(record) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Replant spot")
                                }
                            }
                        }
                    }
                }

                // 2. Chronological Photo Growth Timeline
                Text("Growth & photo timeline", style = MaterialTheme.typography.titleLarge)

                if (state.isOffline && !record.isPendingSync) {
                    OfflineNoticeCard(
                        title = "Viewing cached timeline offline",
                        subtitle = "New check-ins save locally now and sync automatically later."
                    )
                }

                if (loadingTimeline) {
                    LoadingStateCard(message = "Loading growth check-ins...", blockCount = 2)
                } else if (!timelineLoadError.isNullOrBlank()) {
                    ErrorRetryCard(
                        message = timelineLoadError.orEmpty(),
                        onRetry = { scope.launch { loadCheckIns() } }
                    )
                } else {
                    if (pendingCheckIns.isEmpty() && checkIns.isEmpty() && initialProofPhotos.isEmpty() && record.localPhotoPath.isNullOrBlank()) {
                        EmptyStateCard(
                            title = "No growth check-ins yet",
                            subtitle = "Add your first survival check-in below to start this tree's visual growth journal.",
                            icon = Icons.Outlined.Park
                        )
                    } else {
                        pendingCheckIns.forEach { pending ->
                            PendingTimelineMilestoneCard(pending)
                        }

                        checkIns.forEach { ci ->
                            SyncedTimelineMilestoneCard(
                                checkIn = ci,
                                linkedPhotos = photosByCheckInId[ci.id].orEmpty(),
                                signedUrls = state.signedPhotoUrls
                            )
                        }

                        PlantedAnchorMilestoneCard(
                            record = record,
                            initialPhotos = initialProofPhotos,
                            signedUrls = state.signedPhotoUrls
                        )
                    }
                }

                // 3. Log New Growth Check-In Form
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Log new growth check-in", style = MaterialTheme.typography.titleLarge)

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
                                label = { Text("Survived") },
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

                        if (!canAttachMorePhotos) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "${state.effectivePlan.label} plan photo cap reached ($maxPhotosOnPlan/site). Save this health & height check-in without a photo, or upgrade in Plans for multiple growth photos.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { showCamera = true },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Camera proof")
                                }
                                OutlinedButton(
                                    onClick = {
                                        galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gallery")
                                }
                            }
                        }

                        photo?.let { p ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = File(p.localPath),
                                    contentDescription = "Check-in photo preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Text(
                                    "Growth photo ready (${p.sizeBytes / 1024} KB, EXIF stripped)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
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
                                        val msg = repository.saveCheckInOfflineFirst(
                                            record.id,
                                            draft,
                                            if (canAttachMorePhotos) photo else null
                                        )
                                        onUpdated(msg)
                                    } catch (ex: Throwable) {
                                        errorMsg = SafeErrors.toSafeMessage(ex)
                                    } finally {
                                        submitting = false
                                    }
                                }
                            },
                            enabled = !submitting,
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            if (submitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("Save check-in")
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

@Composable
private fun GrowthStageStepper(currentCondition: PlantCondition) {
    val stages = listOf(
        PlantCondition.SEED to "Seed",
        PlantCondition.SEEDLING to "Seedling",
        PlantCondition.SAPLING to "Sapling",
        PlantCondition.YOUNG_TREE to "Young",
        PlantCondition.MATURE_TREE to "Mature"
    )
    val currentIdx = stages.indexOfFirst { it.first == currentCondition }
        .let { if (it == -1 && currentCondition == PlantCondition.OLD_GROWTH) stages.lastIndex else it }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Growth progression", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            stages.forEachIndexed { idx, (_, shortLabel) ->
                val reached = idx <= currentIdx
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (reached) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                            )
                    )
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (idx == currentIdx) FontWeight.Bold else FontWeight.Normal,
                        color = if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingTimelineMilestoneCard(pending: PendingCheckInEntity) {
    TimelineRowContainer(dotColor = TreequillColors.BarkAmber) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${pending.draft.checkedAt} • ${pending.draft.status.label}", style = MaterialTheme.typography.labelMedium)
                StatusPill(
                    label = "Pending sync",
                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                    contentColor = MaterialTheme.colorScheme.tertiary
                )
            }
            Text(
                "Stage: ${pending.draft.growthStage.label} • ${pending.draft.survivedCount} survived",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            pending.draft.heightCm?.let { Text("Height: $it cm", style = MaterialTheme.typography.bodyMedium) }
            pending.draft.notes?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            pending.localPhotoPath?.takeIf { File(it).exists() }?.let { path ->
                AsyncImage(
                    model = File(path),
                    contentDescription = "Pending check-in photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 140.dp, height = 100.dp).clip(RoundedCornerShape(10.dp))
                )
            }
        }
    }
}

@Composable
private fun SyncedTimelineMilestoneCard(
    checkIn: GrowthCheckInDto,
    linkedPhotos: List<PlantingPhotoDto>,
    signedUrls: Map<String, String>
) {
    val dotColor = when (checkIn.status) {
        CheckInStatus.THRIVING, CheckInStatus.HEALTHY -> MaterialTheme.colorScheme.secondary
        CheckInStatus.STRESSED -> MaterialTheme.colorScheme.tertiary
        CheckInStatus.DAMAGED, CheckInStatus.DEAD -> MaterialTheme.colorScheme.error
    }
    TimelineRowContainer(dotColor = dotColor) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(checkIn.checkedAt, style = MaterialTheme.typography.labelMedium)
                StatusPill(
                    label = checkIn.status.label,
                    containerColor = dotColor.copy(alpha = 0.14f),
                    contentColor = dotColor
                )
            }
            val meta = buildList {
                checkIn.growthStage?.let { add("Stage: ${it.label}") }
                add("${checkIn.survivedCount} survived")
                checkIn.heightCm?.let { add("${it} cm") }
            }.joinToString(" • ")
            Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            checkIn.lossCause?.let {
                Text("Cause: ${it.label}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            checkIn.notes?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            val urls = linkedPhotos.mapNotNull { signedUrls[it.storagePath] }
            if (urls.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(urls) { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = "Growth milestone photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 140.dp, height = 100.dp).clip(RoundedCornerShape(10.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlantedAnchorMilestoneCard(
    record: PlantingRecord,
    initialPhotos: List<PlantingPhotoDto>,
    signedUrls: Map<String, String>
) {
    TimelineRowContainer(dotColor = MaterialTheme.colorScheme.primary) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${record.plantingDate} • Planted", style = MaterialTheme.typography.labelMedium)
                StatusPill(
                    label = "${record.treesCount} planted",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                "Initial stage: ${record.condition.label} • ${record.purpose.label}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (initialPhotos.isNotEmpty() || !record.localPhotoPath.isNullOrBlank()) {
                PlantingPhotoThumbnails(
                    photos = initialPhotos,
                    signedUrls = signedUrls,
                    localPhotoPath = record.localPhotoPath
                )
            }
        }
    }
}

@Composable
private fun TimelineRowContainer(
    dotColor: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(72.dp)
                    .background(MaterialTheme.colorScheme.outline)
            )
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(modifier = Modifier.padding(14.dp)) {
                content()
            }
        }
    }
}
