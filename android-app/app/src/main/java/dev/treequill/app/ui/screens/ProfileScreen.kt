package dev.treequill.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.treequill.app.BuildConfig
import dev.treequill.app.core.AppThemeMode
import dev.treequill.app.core.Config
import dev.treequill.app.core.PdfAndExportHelper
import dev.treequill.app.core.ProToolkitHelpers
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.Validation
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.InitialsAvatar
import dev.treequill.app.ui.components.PlanTierBadge
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.theme.TreequillColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    themeMode: AppThemeMode,
    onChangeTheme: (AppThemeMode) -> Unit,
    onSyncNow: () -> Unit,
    onOpenPlans: () -> Unit,
    onSignedOut: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prof = state.profile
    val an = state.analytics
    val siteUrl = Config.getSupabaseConfig(context).siteUrl.trimEnd('/')

    var showEditDialog by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteConfirmInput by remember { mutableStateOf("") }
    var deletingAccount by remember { mutableStateOf(false) }
    var togglingVisibility by remember { mutableStateOf(false) }
    var exportingKind by remember { mutableStateOf<String?>(null) }

    val displayName = prof?.displayName?.takeIf { it.isNotBlank() }
        ?: prof?.username
        ?: state.session?.email?.substringBefore("@")
        ?: "Treequill Steward"
    val handle = prof?.username?.takeIf { it.isNotBlank() } ?: "planter"
    val publicProfileUrl = "$siteUrl/u/$handle"

    val verifiedTrees = an?.totalTrees ?: state.syncedPlantings.sumOf { it.acceptedTreesCount.toLong() }
    val uniqueSpecies = an?.uniqueSpecies ?: state.syncedPlantings.map { it.displaySpeciesName }.distinct().size
    val survivalLabel = an?.checkedSurvivalRate?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—"
    val milestones = remember(verifiedTrees, uniqueSpecies) {
        ProToolkitHelpers.evaluateMilestones(verifiedTrees, uniqueSpecies)
    }
    val unlockedCount = milestones.count { it.unlocked }
    val pendingQueueCount = state.pendingPlantings.size + state.pendingCheckInsCount
    val isProOrTeam = state.effectivePlan == PlanTier.PRO || state.effectivePlan == PlanTier.TEAM

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Play-Store-style Hero Steward Card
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
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        InitialsAvatar(
                            displayName = displayName,
                            size = 64.dp,
                            isPro = isProOrTeam
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                PlanTierBadge(plan = state.effectivePlan)
                            }
                            Text(
                                text = "@$handle",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TreequillColors.LeafMint
                            )
                            if (!prof?.location.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LocationOn,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.8f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = prof?.location.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White.copy(alpha = 0.88f)
                                    )
                                }
                            }
                        }
                    }

                    if (!prof?.bio.isNullOrBlank()) {
                        Text(
                            text = prof?.bio.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = Color(0xFFFFD166),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${prof?.streakWeeks ?: 0} wk streak",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Surface(
                            onClick = { showEditDialog = true },
                            color = Color.White,
                            contentColor = TreequillColors.ForestDark,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("Edit profile", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // 2. Impact Snapshot Grid (4 compact bento tiles)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileStatPill(label = "Verified Trees", value = verifiedTrees.toString(), modifier = Modifier.weight(1f))
                ProfileStatPill(label = "Species", value = uniqueSpecies.toString(), modifier = Modifier.weight(1f))
                ProfileStatPill(label = "Survival", value = survivalLabel, modifier = Modifier.weight(1f))
                ProfileStatPill(label = "Certs", value = state.certificates.size.toString(), modifier = Modifier.weight(1f))
            }
        }

        // 3. Plan & Pro Pass Card
        item {
            val sub = state.subscription
            val validUntil = sub?.currentPeriodEnd?.take(10)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (isProOrTeam) TreequillColors.ProGold.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
                )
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
                                imageVector = Icons.Outlined.WorkspacePremium,
                                contentDescription = null,
                                tint = if (isProOrTeam) TreequillColors.ProGold else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = when {
                                    state.effectivePlan == PlanTier.PRO && sub?.status == "trialing" -> "1-Year Pro Launch Pass"
                                    state.effectivePlan == PlanTier.PRO -> "Treequill Pro"
                                    state.effectivePlan == PlanTier.TEAM -> "Treequill Team"
                                    else -> "Free Plan ($verifiedTrees / 25 trees)"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        StatusPill(
                            label = if (isProOrTeam) "Active" else "Free tier",
                            containerColor = if (isProOrTeam) TreequillColors.ProGoldContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isProOrTeam) Color(0xFF7B5008) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!validUntil.isNullOrBlank() && isProOrTeam) {
                        Text(
                            text = "Active through $validUntil • No card required",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!isProOrTeam) {
                        Text(
                            text = "Run UPGRADE_DATABASE.sql in Supabase to activate the 1-year free Pro launch pass.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Unlimited trees", "PDF Certificates", "QR Stake Tags", "CSV & GeoJSON", "GPS Field Kit").forEach { perk ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = perk,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenPlans,
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Text("Compare Plans & Subscriptions")
                    }
                }
            }
        }

        // 4. Stewardship Milestones & Badges
        item {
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = TreequillColors.ProGold)
                            Text("Steward Milestones", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "$unlockedCount / ${milestones.size} unlocked",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    milestones.forEach { badge ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (badge.unlocked) Icons.Outlined.Verified else Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = if (badge.unlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(badge.title, style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            badge.description,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = if (badge.unlocked) "Unlocked" else "${badge.currentValue}/${badge.targetValue}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (badge.unlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { badge.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                    }
                }
            }
        }

        // 5. Public Stewardship Passport & Leaderboard Toggle
        item {
            val isPublic = prof?.isProfilePublic ?: false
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Column {
                                Text("Public Steward Profile", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Show profile on web & leaderboard (GPS stays hidden)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isPublic,
                            enabled = !togglingVisibility && !state.isOffline && prof != null,
                            onCheckedChange = { nextPublic ->
                                val uid = state.session?.userId ?: return@Switch
                                togglingVisibility = true
                                scope.launch {
                                    try {
                                        repository.api.updateProfile(
                                            userId = uid,
                                            username = handle,
                                            displayName = displayName,
                                            bio = prof?.bio,
                                            location = prof?.location,
                                            isPublic = nextPublic
                                        )
                                        repository.refreshFromCloud(syncFirst = false)
                                        onFeedback(
                                            if (nextPublic) "Public profile enabled!"
                                            else "Profile set to private."
                                        )
                                    } catch (ex: Throwable) {
                                        onFeedback(SafeErrors.toSafeMessage(ex))
                                    } finally {
                                        togglingVisibility = false
                                    }
                                }
                            }
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = publicProfileUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("Treequill Profile", publicProfileUrl))
                                onFeedback("Profile link copied!")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "$displayName on Treequill")
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Check out my verified tree planting record on Treequill: $publicProfileUrl"
                                    )
                                }
                                context.startActivity(Intent.createChooser(share, "Share Treequill Profile"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share")
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(publicProfileUrl))
                                }.onFailure {
                                    onFeedback("Unable to open browser on this device.")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Open")
                        }
                    }
                }
            }
        }

        // 6. Preferences, Sync, Backups & Account
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Preferences & Data", style = MaterialTheme.typography.titleMedium)

                    Text(
                        "Appearance",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple(AppThemeMode.SYSTEM, "Auto", Icons.Outlined.SettingsBrightness),
                            Triple(AppThemeMode.LIGHT, "Light", Icons.Outlined.LightMode),
                            Triple(AppThemeMode.DARK, "Dark", Icons.Outlined.DarkMode)
                        ).forEach { (mode, label, icon) ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onChangeTheme(mode) },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(label) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (state.isOffline) Icons.Outlined.CloudOff else Icons.Outlined.Sync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text("Offline Sync Queue", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = if (pendingQueueCount == 0) "All plantings & photos synced" else "$pendingQueueCount pending upload(s)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(onClick = onSyncNow, enabled = !state.isSyncing) {
                            Text(if (state.isSyncing) "Syncing..." else "Sync")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    Text(
                        "Export Data & Field Backups",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val sess = state.session ?: return@OutlinedButton
                                exportingKind = "json"
                                scope.launch {
                                    try {
                                        val payload = repository.api.exportFullUserBundle(sess.userId, sess.email, state.profile)
                                        val file = PdfAndExportHelper.createAndShareTextExport(
                                            context,
                                            "treequill-backup-${LocalDate.now()}.json",
                                            "application/json",
                                            payload
                                        )
                                        PdfAndExportHelper.shareFile(context, file, "application/json", "Export Treequill JSON")
                                        onFeedback("JSON backup saved to Downloads/Treequill.")
                                    } catch (ex: Throwable) {
                                        onFeedback(SafeErrors.toSafeMessage(ex))
                                    } finally {
                                        exportingKind = null
                                    }
                                }
                            },
                            enabled = exportingKind == null && !state.isOffline,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (exportingKind == "json") "..." else "JSON")
                        }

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
                                        PdfAndExportHelper.shareFile(context, file, "text/csv", "Export Plantings CSV")
                                        onFeedback("CSV spreadsheet saved to Downloads/Treequill.")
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
                            Text(if (exportingKind == "csv") "..." else "CSV")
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
                                        PdfAndExportHelper.shareFile(context, file, "application/geo+json", "Export GeoJSON Map")
                                        onFeedback("GeoJSON map file saved to Downloads/Treequill.")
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
                            Text("GeoJSON")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Account: ${state.session?.email ?: "—"}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Treequill Android v${BuildConfig.VERSION_NAME} • EXIF GPS stripped from proof photos",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showSignOutConfirm = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Sign out", color = MaterialTheme.colorScheme.error)
                    }

                    TextButton(
                        onClick = {
                            deleteConfirmInput = ""
                            showDeleteConfirm = true
                        },
                        enabled = !state.isOffline,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Outlined.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Delete account permanently", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showEditDialog) {
        EditProfileDialog(
            initialUsername = prof?.username ?: "",
            initialDisplayName = prof?.displayName ?: "",
            initialLocation = prof?.location ?: "",
            initialBio = prof?.bio ?: "",
            isPublic = prof?.isProfilePublic ?: false,
            onDismiss = { showEditDialog = false },
            onSave = { newUsername, newDisplayName, newLocation, newBio ->
                val uid = state.session?.userId ?: return@EditProfileDialog
                try {
                    repository.api.updateProfile(
                        userId = uid,
                        username = newUsername,
                        displayName = newDisplayName,
                        bio = newBio,
                        location = newLocation,
                        isPublic = prof?.isProfilePublic ?: false
                    )
                    repository.refreshFromCloud(syncFirst = false)
                    showEditDialog = false
                    onFeedback("Profile updated!")
                } catch (ex: Throwable) {
                    onFeedback(SafeErrors.toSafeMessage(ex))
                }
            },
            onValidationError = onFeedback
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out of Treequill?") },
            text = {
                Text(
                    if (pendingQueueCount > 0) {
                        "You have $pendingQueueCount unsynced record(s). Sync before signing out or they will be cleared with the local cache."
                    } else {
                        "You can sign back in anytime with Google or email."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        scope.launch {
                            repository.signOutAndWipeCache()
                            onSignedOut()
                        }
                    }
                ) {
                    Text("Sign out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!deletingAccount) showDeleteConfirm = false },
            title = { Text("Delete account permanently?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This permanently deletes your Treequill account, profile, uploaded proof photos, plantings, reminders, and certificates. It cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = deleteConfirmInput,
                        onValueChange = { deleteConfirmInput = it },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !deletingAccount && deleteConfirmInput.trim() == "DELETE",
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        deletingAccount = true
                        scope.launch {
                            try {
                                repository.api.deleteAccount()
                                repository.signOutAndWipeCache()
                                showDeleteConfirm = false
                                onSignedOut()
                            } catch (ex: Throwable) {
                                onFeedback(SafeErrors.toSafeMessage(ex))
                            } finally {
                                deletingAccount = false
                            }
                        }
                    }
                ) {
                    Text(if (deletingAccount) "Deleting..." else "Delete permanently")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }, enabled = !deletingAccount) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ProfileStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditProfileDialog(
    initialUsername: String,
    initialDisplayName: String,
    initialLocation: String,
    initialBio: String,
    isPublic: Boolean,
    onDismiss: () -> Unit,
    onSave: suspend (String, String, String, String) -> Unit,
    onValidationError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf(initialUsername) }
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var location by remember { mutableStateOf(initialLocation) }
    var bio by remember { mutableStateOf(initialBio) }
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit steward profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                Text(
                    text = if (isPublic) "Public profile link is currently visible." else "Public profile is currently private.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !saving,
                onClick = {
                    val err = Validation.validateProfileUpdate(username, displayName)
                    if (err != null) {
                        onValidationError(err)
                        return@Button
                    }
                    saving = true
                    scope.launch {
                        try {
                            onSave(username, displayName, location, bio)
                        } finally {
                            saving = false
                        }
                    }
                }
            ) {
                if (saving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text("Cancel")
            }
        }
    )
}
