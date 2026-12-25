package dev.treequill.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import dev.treequill.app.core.ImageSanitizer
import dev.treequill.app.core.LocationHelper
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.SanitizedPhoto
import dev.treequill.app.core.Validation
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.PlantCondition
import dev.treequill.app.data.PlantUse
import dev.treequill.app.data.PlantingDraftPayload
import dev.treequill.app.data.PlantingRecord
import dev.treequill.app.data.ProtectionType
import dev.treequill.app.data.SavePlantingResult
import dev.treequill.app.data.SavedPlantingFormDraft
import dev.treequill.app.data.SpeciesDto
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.ui.components.CameraCaptureDialog
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.theme.TreequillColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordPlantingDialog(
    repository: TreequillRepository,
    plan: PlanTier,
    speciesList: List<SpeciesDto>,
    recentPlantings: List<PlantingRecord> = emptyList(),
    editingRecord: PlantingRecord? = null,
    replantFromRecord: PlantingRecord? = null,
    initialSpeciesId: String? = null,
    initialCoordinate: Pair<Double, Double>? = null,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val source = editingRecord ?: replantFromRecord
    val isReplant = editingRecord == null && replantFromRecord != null
    val isNewDraftEligible = editingRecord == null && replantFromRecord == null && initialSpeciesId == null && initialCoordinate == null

    val restoredDraft = remember {
        if (isNewDraftEligible) repository.loadPlantingFormDraft() else null
    }
    var draftBannerVisible by remember { mutableStateOf(restoredDraft != null) }

    var useCustomSpecies by remember {
        mutableStateOf(
            restoredDraft?.useCustomSpecies
                ?: (speciesList.isEmpty() || (source != null && source.speciesId == null && !source.customSpeciesName.isNullOrBlank()))
        )
    }
    var speciesSearch by remember { mutableStateOf("") }
    var selectedSpeciesId by remember {
        mutableStateOf(restoredDraft?.speciesId ?: source?.speciesId ?: initialSpeciesId ?: "")
    }
    var customSpeciesName by remember {
        mutableStateOf(restoredDraft?.customSpeciesName ?: source?.customSpeciesName ?: "")
    }

    var condition by remember {
        mutableStateOf(restoredDraft?.condition ?: editingRecord?.condition ?: PlantCondition.SAPLING)
    }
    var purpose by remember {
        mutableStateOf(restoredDraft?.purpose ?: source?.purpose ?: PlantUse.SHADE_COOLING)
    }
    var protection by remember {
        mutableStateOf(
            restoredDraft?.protection ?: if (isReplant && (replantFromRecord?.protectionType == null || replantFromRecord.protectionType == ProtectionType.NONE)) {
                ProtectionType.WIRE_CAGE
            } else {
                source?.protectionType ?: ProtectionType.NONE
            }
        )
    }
    var treesCountText by remember {
        mutableStateOf(restoredDraft?.treesCountText ?: (source?.treesCount ?: 1).toString())
    }
    var plantingDate by remember {
        mutableStateOf(
            restoredDraft?.plantingDate?.takeIf { it.isNotBlank() }
                ?: editingRecord?.plantingDate
                ?: LocalDate.now().toString()
        )
    }
    var latitudeText by remember {
        mutableStateOf(
            restoredDraft?.latitudeText?.takeIf { it.isNotBlank() }
                ?: (source?.latitude ?: initialCoordinate?.first)?.toString()
                ?: ""
        )
    }
    var longitudeText by remember {
        mutableStateOf(
            restoredDraft?.longitudeText?.takeIf { it.isNotBlank() }
                ?: (source?.longitude ?: initialCoordinate?.second)?.toString()
                ?: ""
        )
    }
    var locationName by remember {
        mutableStateOf(restoredDraft?.locationName ?: source?.locationName ?: "")
    }
    var notes by remember {
        mutableStateOf(
            restoredDraft?.notes ?: if (isReplant) {
                "Replant at ${replantFromRecord?.locationName ?: "previous spot"}."
            } else {
                editingRecord?.notes ?: ""
            }
        )
    }
    var archivePrevious by remember { mutableStateOf(true) }
    var isPublic by remember { mutableStateOf(restoredDraft?.isPublic ?: source?.isPublic ?: false) }
    var scheduleReminder by remember {
        mutableStateOf(restoredDraft?.scheduleReminder ?: (editingRecord == null))
    }
    var reminderDays by remember { mutableIntStateOf(restoredDraft?.reminderDays ?: 30) }
    var showAdvancedOptions by remember { mutableStateOf(editingRecord != null || isReplant) }
    var showManualCoords by remember {
        mutableStateOf(editingRecord != null || initialCoordinate != null)
    }

    var showInAppCamera by remember { mutableStateOf(false) }
    var selectedSanitizedPhoto by remember {
        val draftPath = restoredDraft?.localPhotoPath
        val existingFile = draftPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        mutableStateOf(
            existingFile?.let { f ->
                SanitizedPhoto(
                    localPath = f.absolutePath,
                    mimeType = "image/jpeg",
                    ext = "jpg",
                    sizeBytes = restoredDraft.localPhotoSizeBytes.takeIf { it > 0 } ?: f.length().toInt()
                )
            }
        )
    }
    // Survives OS process death when switching to external phone Camera App on low-RAM devices
    var tempSystemCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSystemCameraAction by rememberSaveable { mutableStateOf(false) }

    var gpsBusy by remember { mutableStateOf(false) }
    var gpsStatus by remember {
        mutableStateOf(
            when {
                source != null || initialCoordinate != null -> "Loaded existing site coordinates"
                restoredDraft?.latitudeText?.isNotBlank() == true -> "Restored saved coordinates"
                else -> null
            }
        )
    }
    var gpsPermissionDenied by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    suspend fun runAutoLocationFix() {
        gpsBusy = true
        gpsPermissionDenied = false
        errorMsg = null
        val coord = LocationHelper.fetchBestLocation(context)
        gpsBusy = false
        if (coord != null) {
            latitudeText = coord.latitude.toString()
            longitudeText = coord.longitude.toString()
            gpsStatus = if (coord.isCachedEstimate) {
                "Last known GPS (±${coord.accuracyMeters?.toInt() ?: 0}m)"
            } else {
                "GPS locked (±${coord.accuracyMeters?.toInt() ?: 0}m)"
            }
        } else {
            showManualCoords = true
            gpsStatus = "Weak GPS signal — move near open sky or enter manually"
        }
    }

    // Automatically grab GPS when opening a new record if permission is already granted
    LaunchedEffect(Unit) {
        if (source == null && initialCoordinate == null && latitudeText.isBlank()) {
            if (LocationHelper.hasLocationPermission(context)) {
                runAutoLocationFix()
            }
        }
    }

    // Persist draft changes cleanly whenever fields change for new plantings
    LaunchedEffect(
        isNewDraftEligible,
        selectedSpeciesId,
        useCustomSpecies,
        customSpeciesName,
        treesCountText,
        plantingDate,
        latitudeText,
        longitudeText,
        locationName,
        notes,
        condition,
        purpose,
        protection,
        isPublic,
        scheduleReminder,
        reminderDays,
        selectedSanitizedPhoto?.localPath
    ) {
        if (!isNewDraftEligible || saving) return@LaunchedEffect
        val hasMeaningfulData = selectedSanitizedPhoto != null ||
            selectedSpeciesId.isNotBlank() ||
            customSpeciesName.isNotBlank() ||
            locationName.isNotBlank() ||
            notes.isNotBlank()
        if (!hasMeaningfulData) return@LaunchedEffect
        delay(250)
        repository.savePlantingFormDraft(
            SavedPlantingFormDraft(
                speciesId = selectedSpeciesId,
                useCustomSpecies = useCustomSpecies,
                customSpeciesName = customSpeciesName,
                treesCountText = treesCountText,
                plantingDate = plantingDate,
                latitudeText = latitudeText,
                longitudeText = longitudeText,
                locationName = locationName,
                notes = notes,
                condition = condition,
                purpose = purpose,
                protection = protection,
                isPublic = isPublic,
                scheduleReminder = scheduleReminder,
                reminderDays = reminderDays,
                localPhotoPath = selectedSanitizedPhoto?.localPath,
                localPhotoSizeBytes = selectedSanitizedPhoto?.sizeBytes ?: 0
            )
        )
    }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        errorMsg = null
        scope.launch {
            try {
                selectedSanitizedPhoto?.let { File(it.localPath).delete() }
                selectedSanitizedPhoto = ImageSanitizer.sanitizeUri(context, uri)
            } catch (ex: Throwable) {
                errorMsg = SafeErrors.toSafeMessage(ex)
            }
        }
    }

    val systemCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val path = tempSystemCameraFilePath
        tempSystemCameraFilePath = null
        val f = path?.let { File(it) }
        if (!success || f == null) return@rememberLauncherForActivityResult
        errorMsg = null
        scope.launch {
            try {
                selectedSanitizedPhoto?.let { File(it.localPath).delete() }
                selectedSanitizedPhoto = ImageSanitizer.sanitizeFile(context, f)
            } catch (ex: Throwable) {
                errorMsg = SafeErrors.toSafeMessage(ex)
            } finally {
                f.delete()
            }
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingSystemCameraAction) {
            pendingSystemCameraAction = false
            val f = File(context.cacheDir, "phonecam_${System.currentTimeMillis()}.jpg")
            tempSystemCameraFilePath = f.absolutePath
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            systemCameraLauncher.launch(uri)
        } else if (!granted) {
            pendingSystemCameraAction = false
            errorMsg = "Camera permission denied. Allow Camera in settings or pick a gallery photo."
        }
    }

    val gpsPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch { runAutoLocationFix() }
        } else {
            gpsPermissionDenied = true
            showManualCoords = true
            gpsStatus = "Location permission denied — enter coordinates below or allow in Settings"
        }
    }

    val quickSpeciesOptions = remember(recentPlantings, speciesList) {
        val recentPairs = recentPlantings
            .asSequence()
            .filter { it.speciesId != null }
            .mapNotNull { rec ->
                val sid = rec.speciesId ?: return@mapNotNull null
                speciesList.firstOrNull { it.id == sid }
            }
            .distinctBy { it.id }
            .take(4)
            .toList()
        if (recentPairs.isNotEmpty()) recentPairs else speciesList.take(4)
    }

    val filteredSpecies = remember(speciesList, speciesSearch) {
        val q = speciesSearch.trim().lowercase()
        if (q.isEmpty()) speciesList
        else speciesList.filter {
            it.commonName.lowercase().contains(q) ||
                (it.scientificName ?: "").lowercase().contains(q) ||
                it.region.lowercase().contains(q)
        }
    }

    val hasAnyProof = selectedSanitizedPhoto != null || (editingRecord?.plantingPhotos?.isNotEmpty() == true)

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            when {
                                editingRecord != null -> "Edit planting record"
                                isReplant -> "Replant at same spot"
                                else -> "Record a planting"
                            }
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!saving) onDismiss() },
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
                if (draftBannerVisible) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saved draft restored",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    selectedSanitizedPhoto?.let { File(it.localPath).delete() }
                                    selectedSanitizedPhoto = null
                                    repository.clearPlantingFormDraft(deletePhoto = true)
                                    selectedSpeciesId = ""
                                    customSpeciesName = ""
                                    locationName = ""
                                    notes = ""
                                    draftBannerVisible = false
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Discard")
                            }
                        }
                    }
                }

                // 1. Photo Proof FIRST (iNaturalist-style fast field workflow)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "1. Site proof photo",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                label = if (hasAnyProof) "Proof attached" else "No photo = 0 planted",
                                containerColor = if (hasAnyProof) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                                },
                                contentColor = if (hasAnyProof) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                }
                            )
                        }

                        val maxPhotos = when (plan) {
                            PlanTier.TEAM -> 10
                            PlanTier.PRO -> 5
                            PlanTier.FREE -> 1
                        }
                        Text(
                            text = "Snap the newly planted spot. EXIF GPS is stripped automatically (${plan.label}: up to $maxPhotos photo/site).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { showInAppCamera = true },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Take Photo")
                            }
                            OutlinedButton(
                                onClick = {
                                    val hasPerm = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPerm) {
                                        val f = File(context.cacheDir, "phonecam_${System.currentTimeMillis()}.jpg")
                                        tempSystemCameraFilePath = f.absolutePath
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                        systemCameraLauncher.launch(uri)
                                    } else {
                                        pendingSystemCameraAction = true
                                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Camera App")
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Choose from phone gallery")
                        }

                        selectedSanitizedPhoto?.let { photo ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    AsyncImage(
                                        model = File(photo.localPath),
                                        contentDescription = "Proof preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("Ready to upload on save", style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            "${photo.sizeBytes / 1024} KB • EXIF stripped",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        File(photo.localPath).delete()
                                        selectedSanitizedPhoto = null
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Retake")
                                }
                            }
                        }
                    }
                }

                // 2. Auto Location Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("2. Planting location", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        gpsBusy -> "Locking GPS spot..."
                                        gpsStatus != null -> gpsStatus!!
                                        latitudeText.isNotBlank() && longitudeText.isNotBlank() -> "$latitudeText, $longitudeText"
                                        else -> "Tap Use GPS to pin exact tree site"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (LocationHelper.hasLocationPermission(context)) {
                                        scope.launch { runAutoLocationFix() }
                                    } else {
                                        gpsPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                enabled = !gpsBusy,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                if (gpsBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (latitudeText.isBlank()) "Use GPS" else "Refresh")
                                }
                            }
                        }

                        if (gpsPermissionDenied) {
                            TextButton(
                                onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    runCatching { context.startActivity(intent) }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Open Android Location Settings")
                            }
                        }

                        OutlinedTextField(
                            value = locationName,
                            onValueChange = { locationName = it },
                            label = { Text("Site or neighborhood name (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showManualCoords = !showManualCoords }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (latitudeText.isNotBlank() && longitudeText.isNotBlank()) {
                                    "Coordinates: $latitudeText, $longitudeText"
                                } else {
                                    "Enter coordinates manually"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Icon(
                                imageVector = if (showManualCoords) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "Toggle coordinates"
                            )
                        }

                        if (showManualCoords) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = latitudeText,
                                    onValueChange = { latitudeText = it },
                                    label = { Text("Latitude") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = longitudeText,
                                    onValueChange = { longitudeText = it },
                                    label = { Text("Longitude") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 3. Species & Count Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("3. Tree species & count", style = MaterialTheme.typography.titleMedium)
                            if (speciesList.isNotEmpty()) {
                                TextButton(
                                    onClick = { useCustomSpecies = !useCustomSpecies },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (useCustomSpecies) "Pick catalog" else "Custom name")
                                }
                            }
                        }

                        if (!useCustomSpecies && quickSpeciesOptions.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                quickSpeciesOptions.forEach { sp ->
                                    FilterChip(
                                        selected = selectedSpeciesId == sp.id,
                                        onClick = { selectedSpeciesId = sp.id },
                                        label = { Text(sp.commonName) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }

                        if (useCustomSpecies) {
                            OutlinedTextField(
                                value = customSpeciesName,
                                onValueChange = { customSpeciesName = it },
                                label = { Text("Custom species name (e.g. Neem, Banyan)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = speciesSearch,
                                onValueChange = { speciesSearch = it },
                                label = { Text("Search full species catalog...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            EnumDropdownField(
                                label = "Selected species",
                                selectedLabel = speciesList.firstOrNull { it.id == selectedSpeciesId }
                                    ?.let { "${it.commonName} — ${it.region}" } ?: "Choose a species...",
                                options = filteredSpecies.map { it.id to "${it.commonName} (${it.scientificName ?: it.region})" },
                                onSelected = { selectedSpeciesId = it }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = treesCountText,
                                onValueChange = { treesCountText = it },
                                label = { Text("Trees count") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = plantingDate,
                                onValueChange = { plantingDate = it },
                                label = { Text("Date (YYYY-MM-DD)") },
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                    }
                }

                // 4. Collapsible Care, Protection & Reminder Details (keeps standard log <30s)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showAdvancedOptions = !showAdvancedOptions }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Care, guard & reminder options", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${condition.label} • ${protection.label}" +
                                        if (editingRecord == null && scheduleReminder) " • Remind ${reminderDays}d" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (showAdvancedOptions) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = "Toggle care options"
                            )
                        }

                        if (showAdvancedOptions) {
                            EnumDropdownField(
                                label = "Stage / condition",
                                selectedLabel = condition.label,
                                options = PlantCondition.entries.map { it to it.label },
                                onSelected = { condition = it }
                            )

                            EnumDropdownField(
                                label = "Primary purpose",
                                selectedLabel = purpose.label,
                                options = PlantUse.entries.map { it to it.label },
                                onSelected = { purpose = it }
                            )

                            EnumDropdownField(
                                label = "Physical tree guard / protection",
                                selectedLabel = protection.label,
                                options = ProtectionType.entries.map { it to it.label },
                                onSelected = { protection = it }
                            )

                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Field notes (soil prep, mulch, spacing)") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (isReplant) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = archivePrevious, onCheckedChange = { archivePrevious = it })
                                    Text(
                                        "Mark previous lost/damaged record as Replanted",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = isPublic, onCheckedChange = { isPublic = it })
                                Text(
                                    "Share on Community Feed & public profile (coordinates stay hidden)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            if (editingRecord == null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = scheduleReminder, onCheckedChange = { scheduleReminder = it })
                                    Text("Remind me every $reminderDays days", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (scheduleReminder) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(14, 30, 60).forEach { days ->
                                            FilterChip(
                                                selected = reminderDays == days,
                                                onClick = { reminderDays = days },
                                                label = { Text("${days}d") },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                errorMsg?.let { errText ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f))) {
                        Text(
                            text = errText,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        val spId = if (useCustomSpecies) null else selectedSpeciesId.takeIf { it.isNotBlank() }
                        val custName = if (useCustomSpecies) customSpeciesName.trim() else null
                        if (latitudeText.isBlank() || longitudeText.isBlank()) {
                            showManualCoords = true
                            errorMsg = "Tap Use GPS or enter site latitude and longitude before saving."
                            return@Button
                        }
                        val validationErr = Validation.validatePlantingInput(
                            speciesId = spId,
                            customSpeciesName = custName,
                            treesCountText = treesCountText,
                            plantingDate = plantingDate,
                            latitudeText = latitudeText,
                            longitudeText = longitudeText,
                            locationName = locationName,
                            notes = notes
                        )
                        if (validationErr != null) {
                            errorMsg = validationErr
                            return@Button
                        }

                        val spDisplay = if (useCustomSpecies) {
                            custName.orEmpty()
                        } else {
                            speciesList.firstOrNull { it.id == spId }?.commonName ?: "Tree"
                        }

                        val draft = PlantingDraftPayload(
                            speciesId = spId,
                            customSpeciesName = custName,
                            speciesDisplayName = spDisplay,
                            condition = condition,
                            purpose = purpose,
                            protectionType = protection,
                            treesCount = treesCountText.trim().toInt(),
                            plantingDate = plantingDate.trim(),
                            latitude = latitudeText.trim().toDouble(),
                            longitude = longitudeText.trim().toDouble(),
                            locationName = locationName.trim().takeIf { it.isNotEmpty() },
                            notes = notes.trim().takeIf { it.isNotEmpty() },
                            isPublic = isPublic,
                            replantedFromId = if (isReplant) replantFromRecord?.id else null,
                            archivePreviousSpot = archivePrevious,
                            scheduleReminderDays = if (editingRecord == null && scheduleReminder) reminderDays else null
                        )

                        saving = true
                        errorMsg = null
                        scope.launch {
                            try {
                                val res = repository.savePlantingOfflineFirst(
                                    editingPlantingId = editingRecord?.id,
                                    draft = draft,
                                    sanitizedPhoto = selectedSanitizedPhoto
                                )
                                if (isNewDraftEligible) {
                                    repository.clearPlantingFormDraft(deletePhoto = false)
                                }
                                val msg = when (res) {
                                    is SavePlantingResult.SyncedOnline -> res.message
                                    is SavePlantingResult.QueuedOffline -> res.message
                                }
                                onSaved(msg)
                            } catch (ex: Throwable) {
                                errorMsg = SafeErrors.toSafeMessage(ex)
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(if (editingRecord != null) "Save changes" else "Save planting")
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showInAppCamera) {
        CameraCaptureDialog(
            onCaptured = { rawFile ->
                showInAppCamera = false
                scope.launch {
                    try {
                        selectedSanitizedPhoto?.let { File(it.localPath).delete() }
                        selectedSanitizedPhoto = ImageSanitizer.sanitizeFile(context, rawFile)
                    } catch (ex: Throwable) {
                        errorMsg = SafeErrors.toSafeMessage(ex)
                    } finally {
                        rawFile.delete()
                    }
                }
            },
            onDismiss = { showInAppCamera = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> EnumDropdownField(
    label: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (value, display) ->
                DropdownMenuItem(
                    text = { Text(display) },
                    onClick = {
                        onSelected(value)
                        expanded = false
                    }
                )
            }
        }
    }
}
