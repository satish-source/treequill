package dev.treequill.app.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.VolunteerActivism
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.WebsiteContentCatalog
import dev.treequill.app.data.AdminOverviewDto
import dev.treequill.app.data.CommunityFeedEventDto
import dev.treequill.app.data.ContentReportDto
import dev.treequill.app.data.LeaderboardEntryDto
import dev.treequill.app.data.OrgAnalyticsDto
import dev.treequill.app.data.OrgChallengeDto
import dev.treequill.app.data.OrgMemberDto
import dev.treequill.app.data.OrganizationSummaryDto
import dev.treequill.app.data.PartnerOrgDto
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.SponsorProjectDto
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.VerifiedCertificateDto
import dev.treequill.app.data.VerifiedTreeDto
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.theme.TreequillColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

fun LazyListScope.communityFeedAndLeaderboardItems(
    isOffline: Boolean,
    loading: Boolean,
    feed: List<CommunityFeedEventDto>,
    leaderboard: List<LeaderboardEntryDto>,
    feedMode: String,
    feedFilter: String,
    onChangeMode: (String) -> Unit,
    onChangeFilter: (String) -> Unit,
    onRefresh: () -> Unit,
    onInspectPlanting: (String) -> Unit
) {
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Leaderboard, contentDescription = null, tint = TreequillColors.ProGold)
                        Column {
                            Text("Community Journal & Leaderboard", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Opted-in public growth updates & top planters",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !loading && !isOffline) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh community")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = feedMode == "feed", onClick = { onChangeMode("feed") }, label = { Text("Growth Feed (${feed.size})") })
                    FilterChip(selected = feedMode == "board", onClick = { onChangeMode("board") }, label = { Text("Leaderboard (${leaderboard.size})") })
                }
                if (feedMode == "feed") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("all" to "All", "stage_update" to "Stages", "planted" to "Planted").forEach { (id, lbl) ->
                            FilterChip(selected = feedFilter == id, onClick = { onChangeFilter(id) }, label = { Text(lbl) })
                        }
                    }
                }
            }
        }
    }

    if (loading) {
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    } else if (feedMode == "feed") {
        val visibleFeed = if (feedFilter == "all") feed else feed.filter { it.eventType == feedFilter }
        if (visibleFeed.isEmpty()) {
            item {
                EmptyParityCard(
                    if (isOffline) "Connect online to view public community growth updates."
                    else "No public growth updates match this filter yet."
                )
            }
        } else {
            items(visibleFeed, key = { "${it.eventType}-${it.eventId}" }) { ev ->
                val verified = ev.hasPhotoProof != false
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${ev.displayName} (@${ev.username})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                            Text(ev.eventDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${ev.speciesName} (${if (verified) ev.treesCount else 0} accepted)",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                label = if (verified) "Verified" else "No photo",
                                containerColor = if (verified) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                                contentColor = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            text = buildList {
                                add(if (ev.eventType == "planted") "Planted: ${ev.stageAtEvent}" else "Stage: ${ev.stageAtEvent}")
                                ev.status?.let { add(it.replace('_', ' ')) }
                                add("Survived ${ev.survivedCount}/${ev.treesCount}")
                                ev.heightCm?.let { add("${it.toInt()} cm") }
                                ev.locationName?.takeIf { it.isNotBlank() }?.let { add(it) }
                            }.joinToString(" • "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!ev.notes.isNullOrBlank()) {
                            Text(ev.notes, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(onClick = { onInspectPlanting(ev.plantingId) }) {
                            Text("Inspect full growth timeline →")
                        }
                    }
                }
            }
        }
    } else {
        if (leaderboard.isEmpty()) {
            item {
                EmptyParityCard(
                    if (isOffline) "Connect online to view the leaderboard."
                    else "No public steward profiles ranked yet."
                )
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
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(rankColor),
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

@Composable
fun TeamsAndOrgsPanel(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    orgs: List<OrganizationSummaryDto>,
    selectedOrgId: String?,
    members: List<OrgMemberDto>,
    challenges: List<OrgChallengeDto>,
    analytics: OrgAnalyticsDto?,
    loading: Boolean,
    onSelectOrg: (String) -> Unit,
    onRefreshOrgs: () -> Unit,
    onReloadDetails: (String) -> Unit,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScopeWrapper()
    var inviteTokenInput by remember { mutableStateOf("") }
    var acceptingInvite by remember { mutableStateOf(false) }

    var inviteEmail by remember { mutableStateOf("") }
    var inviteRole by remember { mutableStateOf("member") }
    var sendingInvite by remember { mutableStateOf(false) }

    var challengeTitle by remember { mutableStateOf("") }
    var challengeTarget by remember { mutableStateOf("250") }
    var challengeEndDate by remember { mutableStateOf(java.time.LocalDate.now().plusDays(60).toString()) }
    var creatingChallenge by remember { mutableStateOf(false) }

    var orgName by remember { mutableStateOf("") }
    var orgSlug by remember { mutableStateOf("") }
    var creatingOrg by remember { mutableStateOf(false) }

    val activeOrg = orgs.firstOrNull { it.id == selectedOrgId }
    val isOrgAdmin = activeOrg?.myRole == "owner" || activeOrg?.myRole == "admin"

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text("Organizations & Team Drives", style = MaterialTheme.typography.titleMedium)
                            Text("Schools, NGOs & CSR teams", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onRefreshOrgs, enabled = !loading && !state.isOffline) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh organizations")
                    }
                }

                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else if (orgs.isEmpty()) {
                    Text(
                        text = if (state.effectivePlan == PlanTier.TEAM) {
                            "No teams yet. Create an organization below or accept an invite token."
                        } else {
                            "Create an organization on the Team plan, or paste an invitation token from a Team admin."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        orgs.forEach { org ->
                            FilterChip(
                                selected = org.id == selectedOrgId,
                                onClick = { onSelectOrg(org.id) },
                                label = { Text("${org.name} (${org.myRole})") }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = inviteTokenInput,
                        onValueChange = { inviteTokenInput = it },
                        label = { Text("Accept invite token (if invited)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = !acceptingInvite && !state.isOffline && inviteTokenInput.isNotBlank(),
                        onClick = {
                            acceptingInvite = true
                            scope.launch {
                                try {
                                    repository.api.acceptOrgInvite(inviteTokenInput)
                                    inviteTokenInput = ""
                                    onFeedback("Team invitation accepted!")
                                    onRefreshOrgs()
                                } catch (ex: Throwable) {
                                    onFeedback(SafeErrors.toSafeMessage(ex))
                                } finally {
                                    acceptingInvite = false
                                }
                            }
                        }
                    ) {
                        Text(if (acceptingInvite) "..." else "Join")
                    }
                }
            }
        }

        if (activeOrg != null && analytics != null) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${activeOrg.name} Impact", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrgStatTile("Verified Trees", analytics.totalTrees.toString(), Modifier.weight(1f))
                        OrgStatTile("Species", analytics.uniqueSpecies.toString(), Modifier.weight(1f))
                        OrgStatTile("Members", "${members.size}/${activeOrg.seatLimit}", Modifier.weight(1f))
                    }
                    Text(
                        text = "Est. CO₂: ${analytics.estimatedAnnualCo2KgLow.toInt()}-${analytics.estimatedAnnualCo2KgHigh.toInt()} kg/yr",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Members (${members.size})", style = MaterialTheme.typography.labelMedium)
                    members.take(12).forEach { m ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                m.profiles?.displayName?.takeIf { it.isNotBlank() } ?: m.profiles?.username ?: m.userId.take(8),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(m.role.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }

                    if (isOrgAdmin) {
                        OutlinedTextField(
                            value = inviteEmail,
                            onValueChange = { inviteEmail = it },
                            label = { Text("Invite member email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(selected = inviteRole == "member", onClick = { inviteRole = "member" }, label = { Text("Member") })
                            FilterChip(selected = inviteRole == "admin", onClick = { inviteRole = "admin" }, label = { Text("Admin") })
                            Spacer(Modifier.weight(1f))
                            Button(
                                enabled = !sendingInvite && !state.isOffline && inviteEmail.contains("@"),
                                onClick = {
                                    sendingInvite = true
                                    scope.launch {
                                        try {
                                            repository.api.inviteOrgMember(activeOrg.id, inviteEmail, inviteRole)
                                            inviteEmail = ""
                                            onFeedback("Invite email sent!")
                                        } catch (ex: Throwable) {
                                            onFeedback(SafeErrors.toSafeMessage(ex))
                                        } finally {
                                            sendingInvite = false
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (sendingInvite) "..." else "Invite")
                            }
                        }
                    }

                    Text("Team Challenges (${challenges.size})", style = MaterialTheme.typography.labelMedium)
                    challenges.forEach { ch ->
                        val frac = (analytics.totalTrees.toFloat() / ch.targetTrees.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(ch.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("${(frac * 100).toInt()}% of ${ch.targetTrees}", style = MaterialTheme.typography.labelSmall)
                            }
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)))
                        }
                    }

                    if (isOrgAdmin) {
                        OutlinedTextField(
                            value = challengeTitle,
                            onValueChange = { challengeTitle = it },
                            label = { Text("New challenge title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = challengeTarget,
                                onValueChange = { challengeTarget = it },
                                label = { Text("Target trees") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = challengeEndDate,
                                onValueChange = { challengeEndDate = it },
                                label = { Text("End YYYY-MM-DD") },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        OutlinedButton(
                            enabled = !creatingChallenge && !state.isOffline && challengeTitle.isNotBlank(),
                            onClick = {
                                val tgt = challengeTarget.trim().toIntOrNull() ?: 100
                                creatingChallenge = true
                                scope.launch {
                                    try {
                                        repository.api.createOrgChallenge(activeOrg.id, challengeTitle, tgt, "${challengeEndDate.trim()}T23:59:59Z")
                                        challengeTitle = ""
                                        onReloadDetails(activeOrg.id)
                                        onFeedback("Team challenge created!")
                                    } catch (ex: Throwable) {
                                        onFeedback(SafeErrors.toSafeMessage(ex))
                                    } finally {
                                        creatingChallenge = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (creatingChallenge) "Creating..." else "Add Team Challenge")
                        }
                    }
                }
            }
        }

        if (state.effectivePlan == PlanTier.TEAM) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Create New Organization", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = orgName,
                        onValueChange = {
                            orgName = it
                            if (orgSlug.isBlank()) orgSlug = it.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                        },
                        label = { Text("Organization name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = orgSlug,
                        onValueChange = { orgSlug = it },
                        label = { Text("URL slug") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = !creatingOrg && !state.isOffline && orgName.trim().length >= 3,
                        onClick = {
                            creatingOrg = true
                            scope.launch {
                                try {
                                    val id = repository.api.createOrganization(orgName, orgSlug, "#0B4D3E")
                                    orgName = ""
                                    orgSlug = ""
                                    onRefreshOrgs()
                                    onSelectOrg(id)
                                    onFeedback("Organization created!")
                                } catch (ex: Throwable) {
                                    onFeedback(SafeErrors.toSafeMessage(ex))
                                } finally {
                                    creatingOrg = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (creatingOrg) "Creating..." else "Create Organization")
                    }
                }
            }
        }
    }
}

@Composable
fun VerifyCertificateOrTreePanel(
    repository: TreequillRepository,
    isOffline: Boolean,
    initialLookupInput: String,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScopeWrapper()
    var queryInput by remember(initialLookupInput) { mutableStateOf(initialLookupInput) }
    var searching by remember { mutableStateOf(false) }
    var certResult by remember { mutableStateOf<VerifiedCertificateDto?>(null) }
    var treeResult by remember { mutableStateOf<VerifiedTreeDto?>(null) }
    var searchedOnce by remember { mutableStateOf(false) }

    val uuidRegex = remember { Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE) }

    fun runLookup() {
        val clean = queryInput.trim()
        if (clean.isEmpty()) {
            onFeedback("Enter a certificate code (e.g. TQ-...) or Tree UUID.")
            return
        }
        searching = true
        certResult = null
        treeResult = null
        scope.launch {
            try {
                if (uuidRegex.matches(clean)) {
                    treeResult = repository.api.fetchPublicPlanting(clean)
                } else {
                    certResult = repository.api.verifyCertificateCode(clean)
                }
                searchedOnce = true
            } catch (ex: Throwable) {
                onFeedback(SafeErrors.toSafeMessage(ex))
            } finally {
                searching = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Column {
                        Text("Verify Certificate or Tree Record", style = MaterialTheme.typography.titleMedium)
                        Text("Look up public certificates or tree growth timelines", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(
                    value = queryInput,
                    onValueChange = { queryInput = it },
                    label = { Text("Certificate code or Tree UUID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { runLookup() },
                    enabled = !searching && !isOffline,
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(if (searching) "Checking..." else "Verify Now")
                }
            }
        }

        certResult?.let { cert ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Valid Certificate • ${cert.code}", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Recipient: ${cert.recipientName}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text("${cert.treeCount} Verified Trees • ${cert.speciesCount} Species • Issued ${cert.issuedAt.take(10)}", style = MaterialTheme.typography.bodyMedium)
                    cert.organizationName?.takeIf { it.isNotBlank() }?.let {
                        Text("Organization: $it", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        treeResult?.let { tree ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tree.speciesName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${tree.acceptedTrees ?: (if (tree.hasPhotoProof == true) tree.treesCount else 0)} accepted trees • Stage: ${tree.condition} • Planted ${tree.plantingDate}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    tree.planterName?.let { Text("Planter: $it (@${tree.planterHandle.orEmpty()})", style = MaterialTheme.typography.labelMedium) }
                    if (tree.timeline.isNotEmpty()) {
                        Text("Verified Check-in Timeline", style = MaterialTheme.typography.titleMedium)
                        tree.timeline.forEach { entry ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text("${entry.checkedAt} • ${entry.status.uppercase()} (${entry.survivedCount} survived)", style = MaterialTheme.typography.labelMedium)
                                    entry.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (searchedOnce && certResult == null && treeResult == null && !searching) {
            EmptyParityCard("No public certificate or public planting record matched that ID.")
        }
    }
}

@Composable
fun SponsorMarketplacePanel(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    projects: List<SponsorProjectDto>,
    loading: Boolean,
    onRefresh: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScopeWrapper()
    val siteUrl = Config.getSupabaseConfig(context).siteUrl.trimEnd('/')

    var showPartnerForm by remember { mutableStateOf(false) }
    var partnerName by remember { mutableStateOf("") }
    var partnerCountry by remember { mutableStateOf("") }
    var partnerSite by remember { mutableStateOf("") }
    var partnerDesc by remember { mutableStateOf("") }
    var submittingPartner by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.VolunteerActivism, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text("Sponsor Partner Projects", style = MaterialTheme.typography.titleMedium)
                            Text("Support vetted local planting organizations", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !loading && !state.isOffline) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh projects")
                    }
                }
                OutlinedButton(onClick = { showPartnerForm = !showPartnerForm }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showPartnerForm) "Hide Partner Application" else "Apply as a Planting Partner")
                }
            }
        }

        if (showPartnerForm) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Partner Organization Application", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = partnerName, onValueChange = { partnerName = it }, label = { Text("Organization name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = partnerCountry, onValueChange = { partnerCountry = it }, label = { Text("Country") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = partnerSite, onValueChange = { partnerSite = it }, label = { Text("Website (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = partnerDesc, onValueChange = { partnerDesc = it }, label = { Text("Planting work summary") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Button(
                        enabled = !submittingPartner && !state.isOffline && partnerName.trim().length >= 2 && partnerCountry.isNotBlank() && partnerDesc.trim().length >= 5,
                        onClick = {
                            val uid = state.session?.userId ?: return@Button
                            submittingPartner = true
                            scope.launch {
                                try {
                                    repository.api.applyAsPartner(uid, partnerName, partnerCountry, partnerDesc, partnerSite)
                                    partnerName = ""
                                    partnerCountry = ""
                                    partnerSite = ""
                                    partnerDesc = ""
                                    showPartnerForm = false
                                    onFeedback("Partner application submitted for admin review!")
                                } catch (ex: Throwable) {
                                    onFeedback(SafeErrors.toSafeMessage(ex))
                                } finally {
                                    submittingPartner = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (submittingPartner) "Submitting..." else "Submit Application")
                    }
                }
            }
        }

        if (loading) {
            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (projects.isEmpty()) {
            EmptyParityCard(
                if (state.isOffline) "Connect online to browse active sponsor projects."
                else "No active sponsor projects listed yet."
            )
        } else {
            projects.forEach { proj ->
                val pct = (proj.fundedTrees.toFloat() / proj.targetTrees.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                val unitPrice = String.format(Locale.US, "%.2f %s", proj.pricePerTreeCents / 100.0, proj.currency.uppercase())
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(proj.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(proj.partner?.name, proj.region, proj.country).joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        if (proj.speciesSummary.isNotBlank()) {
                            Text(proj.speciesSummary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${proj.fundedTrees} / ${proj.targetTrees} funded (${proj.plantedTrees} planted)", style = MaterialTheme.typography.labelSmall)
                            Text("$unitPrice / tree", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                val target = proj.paymentLinkUrl?.takeIf { it.startsWith("http") } ?: "$siteUrl/sponsor"
                                runCatching { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(target)) }
                                    .onFailure { onFeedback("Unable to open sponsor link.") }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sponsor on Web")
                        }
                    }
                }
            }
        }
    }
}

fun LazyListScope.guidesAndNatureItems() {
    item {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text("5-Year Growth Journey & Field Guides", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "From Day 1 sapling to 5-year shade canopy, plus 6 practical planting guides & 12 stewardship reflections.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    items(WebsiteContentCatalog.growthJourneyExamples, key = { it.stepLabel }) { stage ->
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        label = "${stage.stepLabel} • ${stage.timeframe}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                    Text(stage.heightExample, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
                Text("${stage.stageTitle} — ${stage.statusBadge}", style = MaterialTheme.typography.titleMedium)
                Text(stage.caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    items(WebsiteContentCatalog.fieldPlantingGuides, key = { it.slug }) { guide ->
        var expanded by remember(guide.slug) { mutableStateOf(false) }
        Card(
            onClick = { expanded = !expanded },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(guide.title, style = MaterialTheme.typography.titleMedium)
                        Text(guide.audience, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
                }
                Text(guide.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (expanded) {
                    guide.checklist.forEach { tip ->
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                            Text(tip, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }

    items(WebsiteContentCatalog.natureMoralThoughts, key = { it.id }) { moral ->
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(moral.theme.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                Text("“${moral.quote}”", style = MaterialTheme.typography.titleMedium)
                Text(moral.reflection, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun AdminModerationPanel(
    repository: TreequillRepository,
    overview: AdminOverviewDto?,
    reports: List<ContentReportDto>,
    partners: List<PartnerOrgDto>,
    loading: Boolean,
    isOffline: Boolean,
    onRefresh: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScopeWrapper()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Admin Platform Overview", style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onRefresh, enabled = !loading && !isOffline) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh admin")
                    }
                }
                overview?.let { st ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrgStatTile("Users", st.totalUsers.toString(), Modifier.weight(1f))
                        OrgStatTile("Pro/Team", "${st.proSubscriptions}/${st.teamSubscriptions}", Modifier.weight(1f))
                        OrgStatTile("Trees", st.totalTrees.toString(), Modifier.weight(1f))
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reports (${reports.size})", style = MaterialTheme.typography.titleMedium)
                if (reports.isEmpty()) {
                    Text("No open reports.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    reports.forEach { rep ->
                        Text("${rep.targetType}: ${rep.reason} (${rep.status})", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    runCatching { repository.api.resolveContentReport(rep.id, "actioned"); onRefresh() }
                                        .onFailure { onFeedback(SafeErrors.toSafeMessage(it)) }
                                }
                            }) { Text("Action") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    runCatching { repository.api.resolveContentReport(rep.id, "dismissed"); onRefresh() }
                                        .onFailure { onFeedback(SafeErrors.toSafeMessage(it)) }
                                }
                            }) { Text("Dismiss") }
                        }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Partner Applications (${partners.size})", style = MaterialTheme.typography.titleMedium)
                if (partners.isEmpty()) {
                    Text("No partner applications yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    partners.forEach { p ->
                        Text("${p.name} (${p.country}) • ${p.status}", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                scope.launch {
                                    runCatching { repository.api.updatePartnerStatus(p.id, "approved"); onRefresh() }
                                        .onFailure { onFeedback(SafeErrors.toSafeMessage(it)) }
                                }
                            }) { Text("Approve") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    runCatching { repository.api.updatePartnerStatus(p.id, "suspended"); onRefresh() }
                                        .onFailure { onFeedback(SafeErrors.toSafeMessage(it)) }
                                }
                            }) { Text("Suspend") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrgStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyParityCard(text: String) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp)
        )
    }
}

@Composable
private fun rememberCoroutineScopeWrapper(): CoroutineScope = androidx.compose.runtime.rememberCoroutineScope()
