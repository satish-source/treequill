package dev.treequill.app.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.treequill.app.core.Config
import dev.treequill.app.core.GpsCoordinate
import dev.treequill.app.core.LocationHelper
import dev.treequill.app.core.NotificationHelper
import dev.treequill.app.core.PdfAndExportHelper
import dev.treequill.app.core.ProToolkitHelpers
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.Validation
import dev.treequill.app.data.LeaderboardEntryDto
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.ReminderType
import dev.treequill.app.data.SpeciesDto
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.PlanTierBadge
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.theme.TreequillColors
import dev.treequill.app.work.ReminderNotificationWorker
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class ProToolsSection(val label: String) {
    TOOLKIT("Pro Kit"),
    ANALYTICS("Analytics"),
    CERTIFICATES("Certificates"),
    CARE("Reminders"),
    COMMUNITY("Leaderboard")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProToolsScreen(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    initialSection: ProToolsSection = ProToolsSection.TOOLKIT,
    onPlantWithSpecies: (SpeciesDto) -> Unit,
    onPlantAtCoordinate: (Double, Double) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var section by remember(initialSection) { mutableStateOf(initialSection) }

    // Pro Toolkit: Spacing Planner state
    var plotLengthText by remember { mutableStateOf("40") }
    var plotWidthText by remember { mutableStateOf("25") }
    var spacingMetersText by remember { mutableStateOf("3.0") }

    // Pro Toolkit: GPS Site Finder state
    var gpsCoord by remember { mutableStateOf<GpsCoordinate?>(null) }
    var gpsLoading by remember { mutableStateOf(false) }

    // Pro Toolkit: Report / Exports state
    var buildingImpactPdf by remember { mutableStateOf(false) }
    var exportingKind by remember { mutableStateOf<String?>(null) }
    var speciesFilter by remember { mutableStateOf("") }

    // Certificates state
    var recipientName by remember(state.profile) {
        mutableStateOf(state.profile?.displayName ?: state.profile?.username ?: "")
    }
    var issuingCert by remember { mutableStateOf(false) }

    // Reminders state
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(ReminderType.WATERING) }
    var dueDate by remember { mutableStateOf(LocalDate.now().plusDays(7).toString()) }
    var recurrenceText by remember { mutableStateOf("14") }
    var savingReminder by remember { mutableStateOf(false) }

    // Community Leaderboard state
    var leaderboard by remember { mutableStateOf<List<LeaderboardEntryDto>>(emptyList()) }
    var loadingLeaderboard by remember { mutableStateOf(false) }
    var leaderboardLoadedOnce by remember { mutableStateOf(false) }

    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            gpsLoading = true
            scope.launch {
                gpsCoord = LocationHelper.fetchBestLocation(context)
                gpsLoading = false
                if (gpsCoord == null) onFeedback("GPS fix unavailable indoors. Move outdoors briefly.")
            }
        } else {
            onFeedback("Location permission needed to capture site coordinates.")
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onFeedback(
            if (granted) "Device reminder notifications enabled!"
            else "Notification permission denied. Reminders still appear in-app."
        )
    }

    LaunchedEffect(section) {
        if (section == ProToolsSection.COMMUNITY && !leaderboardLoadedOnce && !state.isOffline) {
            loadingLeaderboard = true
            leaderboard = runCatching { repository.api.fetchPublicLeaderboard(25, 0) }.getOrDefault(emptyList())
            leaderboardLoadedOnce = true
            loadingLeaderboard = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pro Field Toolkit", style = MaterialTheme.typography.headlineMedium)
                        PlanTierBadge(plan = state.effectivePlan)
                    }
                    Text(
                        "Field planning, GIS exports, analytics, certificates & community",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Segmented pill strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ProToolsSection.entries) { item ->
                    FilterChip(
                        selected = section == item,
                        onClick = { section = item },
                        label = { Text(item.label) }
                    )
                }
            }
        }

        when (section) {
            ProToolsSection.TOOLKIT -> {
                // 1. A4 Pro Impact Report & GIS/Spreadsheet Exports
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = TreequillColors.ProGold)
                                Text("Pro Reports & GIS Exports", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "Generate a branded A4 PDF Impact Report with QR code, or export Excel CSV & GeoJSON maps.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    buildingImpactPdf = true
                                    scope.launch {
                                        try {
                                            val siteUrl = Config.getSupabaseConfig(context).siteUrl
                                            val pdf = PdfAndExportHelper.createAndShareImpactReportPdf(
                                                context = context,
                                                profile = state.profile,
                                                analytics = state.analytics,
                                                plantings = state.allPlantings,
                                                siteUrl = siteUrl
                                            )
                                            PdfAndExportHelper.shareFile(
                                                context,
                                                pdf,
                                                "application/pdf",
                                                "Share Treequill Pro Impact Report"
                                            )
                                            onFeedback("Pro Impact Report saved to Downloads/Treequill.")
                                        } catch (ex: Throwable) {
                                            onFeedback(SafeErrors.toSafeMessage(ex))
                                        } finally {
                                            buildingImpactPdf = false
                                        }
                                    }
                                },
                                enabled = !buildingImpactPdf,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                if (buildingImpactPdf) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Generate A4 Pro Impact Report PDF")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        exportingKind = "csv"
                                        scope.launch {
                                            try {
                                                val csv = ProToolkitHelpers.buildPlantingsCsv(state.allPlantings)
                                                val file = PdfAndExportHelper.createAndShareTextExport(
                                                    context,
                                                    "treequill-plantings-${LocalDate.now()}.csv",
                                                    "text/csv",
                                                    csv
                                                )
                                                PdfAndExportHelper.shareFile(context, file, "text/csv", "Export CSV")
                                                onFeedback("CSV exported to Downloads/Treequill.")
                                            } catch (ex: Throwable) {
                                                onFeedback(SafeErrors.toSafeMessage(ex))
                                            } finally {
                                                exportingKind = null
                                            }
                                        }
                                    },
                                    enabled = exportingKind == null && state.allPlantings.isNotEmpty(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (exportingKind == "csv") "Saving..." else "Export CSV")
                                }
                                OutlinedButton(
                                    onClick = {
                                        exportingKind = "geojson"
                                        scope.launch {
                                            try {
                                                val geo = ProToolkitHelpers.buildPlantingsGeoJson(state.allPlantings)
                                                val file = PdfAndExportHelper.createAndShareTextExport(
                                                    context,
                                                    "treequill-sites-${LocalDate.now()}.geojson",
                                                    "application/geo+json",
                                                    geo
                                                )
                                                PdfAndExportHelper.shareFile(context, file, "application/geo+json", "Export GeoJSON")
                                                onFeedback("GeoJSON exported to Downloads/Treequill.")
                                            } catch (ex: Throwable) {
                                                onFeedback(SafeErrors.toSafeMessage(ex))
                                            } finally {
                                                exportingKind = null
                                            }
                                        }
                                    },
                                    enabled = exportingKind == null && state.allPlantings.isNotEmpty(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (exportingKind == "geojson") "Saving..." else "Export GeoJSON")
                                }
                            }
                        }
                    }
                }

                // 2. Live GPS Site Finder & Map Launcher
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text("Live GPS Site Finder", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "Lock high-accuracy field coordinates offline or outdoors before digging pits.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    if (!LocationHelper.hasLocationPermission(context)) {
                                        locPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    } else {
                                        gpsLoading = true
                                        scope.launch {
                                            gpsCoord = LocationHelper.fetchBestLocation(context)
                                            gpsLoading = false
                                            if (gpsCoord == null) onFeedback("Could not read GPS fix. Try outdoors.")
                                        }
                                    }
                                },
                                enabled = !gpsLoading,
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                if (gpsLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Reading GPS satellites...")
                                } else {
                                    Text(if (gpsCoord == null) "Lock current GPS spot" else "Refresh GPS fix")
                                }
                            }

                            gpsCoord?.let { fix ->
                                val coordStr = String.format(Locale.US, "%.5f, %.5f", fix.latitude, fix.longitude)
                                val accLabel = fix.accuracyMeters?.let { "±${it.toInt()} m accuracy" } ?: "GPS lock"
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(coordStr, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = if (fix.isCachedEstimate) "$accLabel • Cached last fix" else "$accLabel • Live fix",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                            cm?.setPrimaryClip(ClipData.newPlainText("GPS Coordinates", coordStr))
                                            onFeedback("Coordinates copied: $coordStr")
                                        }
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val uri = Uri.parse("geo:${fix.latitude},${fix.longitude}?q=${fix.latitude},${fix.longitude}(Planting+Site)")
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                                .onFailure { onFeedback("No map app installed.") }
                                        }
                                    ) {
                                        Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Open Map")
                                    }
                                    Button(onClick = { onPlantAtCoordinate(fix.latitude, fix.longitude) }) {
                                        Text("Plant Here")
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Plot Spacing & Canopy Calculator
                item {
                    val lenVal = plotLengthText.toDoubleOrNull() ?: 40.0
                    val widVal = plotWidthText.toDoubleOrNull() ?: 25.0
                    val spacingVal = spacingMetersText.toDoubleOrNull() ?: 3.0
                    val planResult = remember(lenVal, widVal, spacingVal) {
                        ProToolkitHelpers.calculateSpacingPlan(lenVal, widVal, spacingVal)
                    }

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text("Plot Spacing & Sapling Planner", style = MaterialTheme.typography.titleMedium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = plotLengthText,
                                    onValueChange = { plotLengthText = it },
                                    label = { Text("Length (m)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = plotWidthText,
                                    onValueChange = { plotWidthText = it },
                                    label = { Text("Width (m)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = spacingMetersText,
                                    onValueChange = { spacingMetersText = it },
                                    label = { Text("Gap (m)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("2m Dense" to "2.0", "3m Standard" to "3.0", "5m Shade" to "5.0").forEach { (lbl, valStr) ->
                                    FilterChip(
                                        selected = spacingMetersText == valStr,
                                        onClick = { spacingMetersText = valStr },
                                        label = { Text(lbl) }
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${planResult.totalSaplings} saplings recommended (${planResult.rows} × ${planResult.columns} grid)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Area: ${planResult.areaSqMeters.toInt()} m²  •  Est. annual CO₂: ${planResult.estCo2LowKgPerYr.toInt()}–${planResult.estCo2HighKgPerYr.toInt()} kg/yr",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Native Species & CO2 Catalog Explorer
                item {
                    val filteredSpecies = remember(state.species, speciesFilter) {
                        val q = speciesFilter.trim().lowercase()
                        state.species.filter {
                            q.isEmpty() ||
                                it.commonName.lowercase().contains(q) ||
                                (it.scientificName ?: "").lowercase().contains(q) ||
                                it.region.lowercase().contains(q)
                        }.take(12)
                    }

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Park, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text("Species & CO₂ Catalog (${state.species.size})", style = MaterialTheme.typography.titleMedium)
                            }
                            OutlinedTextField(
                                value = speciesFilter,
                                onValueChange = { speciesFilter = it },
                                label = { Text("Search species, scientific name, or region...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (filteredSpecies.isEmpty()) {
                                Text(
                                    "Connect once online to load the 30+ species catalog.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                filteredSpecies.forEach { sp ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sp.commonName, style = MaterialTheme.typography.labelMedium)
                                            Text(
                                                text = listOfNotNull(
                                                    sp.scientificName?.takeIf { it.isNotBlank() },
                                                    sp.region.takeIf { it.isNotBlank() },
                                                    "${sp.avgCo2KgLow.toInt()}-${sp.avgCo2KgHigh.toInt()} kg CO₂/yr"
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedButton(onClick = { onPlantWithSpecies(sp) }) {
                                            Text("Plant")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ProToolsSection.ANALYTICS -> {
                item {
                    val an = state.analytics
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Verified Species Breakdown", style = MaterialTheme.typography.titleLarge)
                            if (an == null || an.bySpecies.isEmpty()) {
                                Text(
                                    "Upload planting photos to unlock verified species & survival analytics.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val maxTrees = (an.bySpecies.maxOfOrNull { it.trees } ?: 1).coerceAtLeast(1)
                                an.bySpecies.take(8).forEach { sp ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(sp.name, style = MaterialTheme.typography.bodyMedium)
                                            Text("${sp.trees} trees", style = MaterialTheme.typography.labelMedium)
                                        }
                                        LinearProgressIndicator(
                                            progress = { sp.trees.toFloat() / maxTrees.toFloat() },
                                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp))
                                        )
                                    }
                                }

                                if (an.monthlyTimeline.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("Monthly Planting Activity", style = MaterialTheme.typography.titleMedium)
                                    val maxM = (an.monthlyTimeline.maxOfOrNull { it.trees } ?: 1).coerceAtLeast(1)
                                    an.monthlyTimeline.takeLast(6).forEach { m ->
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(m.month, style = MaterialTheme.typography.bodyMedium)
                                                Text("${m.trees} trees", style = MaterialTheme.typography.labelSmall)
                                            }
                                            LinearProgressIndicator(
                                                progress = { m.trees.toFloat() / maxM.toFloat() },
                                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp))
                                            )
                                        }
                                    }
                                }

                                if (an.byProtection.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("Protection Guard Survival", style = MaterialTheme.typography.titleMedium)
                                    an.byProtection.forEach { prot ->
                                        val rate = prot.survivalRate?.let { "$it% survival" } ?: "not checked yet"
                                        Text(
                                            text = "${prot.protection.replace('_', ' ')}: ${prot.trees} trees ($rate)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ProToolsSection.CERTIFICATES -> {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Verifiable Planting Certificates (A4 PDF)", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = if (state.effectivePlan == PlanTier.FREE) {
                                    "Certificates require Pro or Team (run UPGRADE_DATABASE.sql for the 1-year free Pro pass)."
                                } else {
                                    "Issue signed A4 certificates with scannable QR verification codes."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = recipientName,
                                onValueChange = { recipientName = it },
                                label = { Text("Recipient / Organization name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    val clean = recipientName.trim()
                                    if (clean.length < 2) {
                                        onFeedback("Enter a recipient name (at least 2 characters).")
                                        return@Button
                                    }
                                    issuingCert = true
                                    scope.launch {
                                        try {
                                            val cert = repository.api.issueCertificate(clean)
                                            val siteUrl = Config.getSupabaseConfig(context).siteUrl
                                            val pdfFile = PdfAndExportHelper.createAndShareCertificatePdf(context, cert, siteUrl)
                                            repository.refreshFromCloud(syncFirst = false)
                                            PdfAndExportHelper.shareFile(
                                                context,
                                                pdfFile,
                                                "application/pdf",
                                                "Share Treequill Certificate"
                                            )
                                            onFeedback("Certificate ${cert.code} issued & saved to Downloads/Treequill.")
                                        } catch (ex: Throwable) {
                                            onFeedback(SafeErrors.toSafeMessage(ex))
                                        } finally {
                                            issuingCert = false
                                        }
                                    }
                                },
                                enabled = !issuingCert && !state.isOffline,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                if (issuingCert) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Issue & Share Certificate PDF")
                                }
                            }

                            state.certificates.forEach { cert ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(Icons.Outlined.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(15.dp))
                                                Text("${cert.code} • ${cert.recipientName}", style = MaterialTheme.typography.labelMedium)
                                            }
                                            Text(
                                                "${cert.treeCountSnapshot} verified trees • ${cert.issuedAt.take(10)}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    try {
                                                        val siteUrl = Config.getSupabaseConfig(context).siteUrl
                                                        val file = PdfAndExportHelper.createAndShareCertificatePdf(context, cert, siteUrl)
                                                        PdfAndExportHelper.shareFile(context, file, "application/pdf", "Share Certificate")
                                                    } catch (ex: Throwable) {
                                                        onFeedback(SafeErrors.toSafeMessage(ex))
                                                    }
                                                }
                                            }
                                        ) {
                                            Text("Share PDF")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ProToolsSection.CARE -> {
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
                                Text("Care Reminders", style = MaterialTheme.typography.titleLarge)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
                                    OutlinedButton(
                                        onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                    ) {
                                        Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Enable Alerts")
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text("Reminder title (e.g. Water Neem saplings)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            EnumDropdownField(
                                label = "Type",
                                selectedLabel = type.label,
                                options = ReminderType.entries.map { it to it.label },
                                onSelected = { type = it }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = dueDate,
                                    onValueChange = { dueDate = it },
                                    label = { Text("Date (YYYY-MM-DD)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.3f)
                                )
                                OutlinedTextField(
                                    value = recurrenceText,
                                    onValueChange = { recurrenceText = it },
                                    label = { Text("Repeat days") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Button(
                                onClick = {
                                    val err = Validation.validateReminderInput(title, dueDate, recurrenceText)
                                    if (err != null) {
                                        onFeedback(err)
                                        return@Button
                                    }
                                    savingReminder = true
                                    val cleanTitle = title.trim()
                                    val dateObj = LocalDate.parse(dueDate.trim())
                                    val delayDays = ChronoUnit.DAYS.between(LocalDate.now(), dateObj).coerceAtLeast(1L)
                                    val dueIso = "${dateObj}T09:00:00Z"
                                    val rec = recurrenceText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

                                    scope.launch {
                                        try {
                                            repository.api.insertReminder(
                                                plantingId = null,
                                                type = type,
                                                title = cleanTitle,
                                                scheduledForIso = dueIso,
                                                recurrenceDays = rec,
                                                notes = null
                                            )
                                            ReminderNotificationWorker.schedule(
                                                context = context,
                                                uniqueId = "custom_${cleanTitle.hashCode()}",
                                                delayDays = delayDays,
                                                title = "Treequill: $cleanTitle",
                                                body = "Scheduled ${type.label.lowercase()} reminder due today."
                                            )
                                            title = ""
                                            repository.refreshFromCloud(syncFirst = false)
                                            onFeedback("Reminder saved & local phone alert scheduled.")
                                        } catch (ex: Throwable) {
                                            onFeedback(SafeErrors.toSafeMessage(ex))
                                        } finally {
                                            savingReminder = false
                                        }
                                    }
                                },
                                enabled = !savingReminder && !state.isOffline,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                if (savingReminder) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Schedule Reminder")
                                }
                            }
                        }
                    }
                }

                items(state.reminders, key = { it.id }) { rem ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rem.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${rem.type.label} • Due ${rem.scheduledFor.take(10)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        try {
                                            repository.api.deleteReminder(rem.id)
                                            repository.refreshFromCloud(syncFirst = false)
                                            onFeedback("Reminder deleted.")
                                        } catch (ex: Throwable) {
                                            onFeedback(SafeErrors.toSafeMessage(ex))
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete reminder", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            ProToolsSection.COMMUNITY -> {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Leaderboard, contentDescription = null, tint = TreequillColors.ProGold)
                                Column {
                                    Text("Global Stewards Leaderboard", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Ranked by photo-verified living trees",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (!state.isOffline) {
                                        loadingLeaderboard = true
                                        scope.launch {
                                            leaderboard = runCatching { repository.api.fetchPublicLeaderboard(25, 0) }
                                                .getOrDefault(emptyList())
                                            loadingLeaderboard = false
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh leaderboard")
                            }
                        }
                    }
                }

                if (loadingLeaderboard) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (leaderboard.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = if (state.isOffline) {
                                    "Connect online to view public planters leaderboard."
                                } else {
                                    "No public steward profiles ranked yet. Enable Public Steward Profile in Profile to lead the board!"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    itemsIndexed(leaderboard) { index, entry ->
                        val rankColor = when (index) {
                            0 -> Color(0xFFD99B26)
                            1 -> Color(0xFF7B8794)
                            2 -> Color(0xFFB86B35)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(rankColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (index == 0) {
                                        Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    } else {
                                        Text(
                                            text = "#${index + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (index < 3) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.displayName?.takeIf { it.isNotBlank() } ?: "@${entry.username}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            "@${entry.username}",
                                            entry.location?.takeIf { it.isNotBlank() },
                                            "${entry.uniqueSpecies} sp."
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill(
                                    label = "${entry.totalTrees} trees",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
