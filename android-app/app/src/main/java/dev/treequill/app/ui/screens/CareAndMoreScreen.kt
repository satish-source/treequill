package dev.treequill.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import dev.treequill.app.core.AppThemeMode
import dev.treequill.app.core.Config
import dev.treequill.app.core.NotificationHelper
import dev.treequill.app.core.PdfAndExportHelper
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.Validation
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.ReminderType
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.work.ReminderNotificationWorker
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun CareAndAnalyticsScreen(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(ReminderType.WATERING) }
    var dueDate by remember { mutableStateOf(LocalDate.now().plusDays(7).toString()) }
    var recurrenceText by remember { mutableStateOf("14") }
    var savingReminder by remember { mutableStateOf(false) }

    var recipientName by remember(state.profile) {
        mutableStateOf(state.profile?.displayName ?: state.profile?.username ?: "")
    }
    var issuingCert by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onFeedback(
            if (granted) "Device reminder notifications enabled!"
            else "Notification permission denied. Reminders still appear in-app."
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Text("Care, Certificates & Analytics", style = MaterialTheme.typography.headlineMedium)
        }

        // Analytics summary card
        item {
            val an = state.analytics
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Top planted species", style = MaterialTheme.typography.titleLarge)
                    if (an == null || an.bySpecies.isEmpty()) {
                        Text(
                            "Upload planting photos to unlock verified species & survival analytics.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val maxTrees = (an.bySpecies.maxOfOrNull { it.trees } ?: 1).coerceAtLeast(1)
                        an.bySpecies.take(6).forEach { sp ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(sp.name, style = MaterialTheme.typography.bodyMedium)
                                    Text("${sp.trees} trees", style = MaterialTheme.typography.labelMedium)
                                }
                                LinearProgressIndicator(
                                    progress = { sp.trees.toFloat() / maxTrees.toFloat() },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        if (an.byProtection.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Protection guard survival", style = MaterialTheme.typography.titleMedium)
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

        // Certificates section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Planting certificates (PDF)", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = if (state.effectivePlan == PlanTier.FREE) {
                            "Certificates require Pro or Team (your account currently shows FREE — run UPGRADE_DATABASE.sql in Supabase for the 1-year free Pro pass)."
                        } else {
                            "Issue verifiable PDF certificates for your photo-verified plantings."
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${cert.code} • ${cert.recipientName}", style = MaterialTheme.typography.labelMedium)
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

        // Reminders section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Care reminders", style = MaterialTheme.typography.titleLarge)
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
                            Text("Add reminder")
                        }
                    }
                }
            }
        }

        items(state.reminders, key = { it.id }) { rem ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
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

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun ProfileAndSettingsScreen(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    themeMode: AppThemeMode,
    onChangeTheme: (AppThemeMode) -> Unit,
    onSignedOut: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prof = state.profile

    var username by remember(prof) { mutableStateOf(prof?.username ?: "") }
    var displayName by remember(prof) { mutableStateOf(prof?.displayName ?: "") }
    var location by remember(prof) { mutableStateOf(prof?.location ?: "") }
    var bio by remember(prof) { mutableStateOf(prof?.bio ?: "") }
    var isPublic by remember(prof) { mutableStateOf(prof?.isProfilePublic ?: false) }
    var saving by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Text("Profile & Settings", style = MaterialTheme.typography.headlineMedium)
        }

        // Theme preference card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onChangeTheme(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }
        }

        // Profile editor card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Public impact profile", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username (/u/<handle>)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("City / Region") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it },
                        label = { Text("Bio") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isPublic, onCheckedChange = { isPublic = it })
                        Text(
                            "Enable public profile & leaderboard entry (coordinates stay hidden)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Button(
                        onClick = {
                            val uid = state.session?.userId ?: return@Button
                            val err = Validation.validateProfileUpdate(username, displayName)
                            if (err != null) {
                                onFeedback(err)
                                return@Button
                            }
                            saving = true
                            scope.launch {
                                try {
                                    repository.api.updateProfile(
                                        userId = uid,
                                        username = username,
                                        displayName = displayName,
                                        bio = bio,
                                        location = location,
                                        isPublic = isPublic
                                    )
                                    repository.refreshFromCloud(syncFirst = false)
                                    onFeedback("Profile saved.")
                                } catch (ex: Throwable) {
                                    onFeedback(SafeErrors.toSafeMessage(ex))
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        enabled = !saving && !state.isOffline,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Save profile")
                        }
                    }
                }
            }
        }

        // Data export & sign out
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Account & Data", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Signed in as ${state.session?.email ?: "—"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            val sess = state.session ?: return@OutlinedButton
                            exporting = true
                            scope.launch {
                                try {
                                    val jsonPayload = repository.api.exportFullUserBundle(sess.userId, sess.email, state.profile)
                                    val fileName = "treequill-export-${LocalDate.now()}.json"
                                    val file = PdfAndExportHelper.createAndShareTextExport(
                                        context,
                                        fileName,
                                        "application/json",
                                        jsonPayload
                                    )
                                    PdfAndExportHelper.shareFile(context, file, "application/json", "Export Treequill Data")
                                    onFeedback("JSON backup saved to Downloads/Treequill.")
                                } catch (ex: Throwable) {
                                    onFeedback(SafeErrors.toSafeMessage(ex))
                                } finally {
                                    exporting = false
                                }
                            }
                        },
                        enabled = !exporting && !state.isOffline,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (exporting) "Exporting..." else "Export all data (JSON)")
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                repository.signOutAndWipeCache()
                                onSignedOut()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign out", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
