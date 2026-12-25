package dev.treequill.app.ui.screens

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.treequill.app.core.BillingUrlHelper
import dev.treequill.app.core.Config
import dev.treequill.app.core.PlayBillingManager
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.findActivity
import dev.treequill.app.data.PlanTier
import dev.treequill.app.data.TreequillRepository
import dev.treequill.app.data.WorkspaceUiState
import dev.treequill.app.ui.components.PlanTierBadge
import dev.treequill.app.ui.components.StatusPill
import dev.treequill.app.ui.theme.TreequillColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlansAndBillingDialog(
    state: WorkspaceUiState,
    repository: TreequillRepository,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val billingCfg = remember { Config.getBillingConfig() }
    val supabaseCfg = remember { Config.getSupabaseConfig(context) }

    var yearly by remember { mutableStateOf(true) }
    var refreshingPlan by remember { mutableStateOf(false) }

    val playManager = remember(context) {
        PlayBillingManager(
            context = context,
            scope = scope,
            onVerifyPurchase = { token, productId ->
                repository.api.verifyGooglePlaySubscription(
                    purchaseToken = token,
                    productId = productId,
                    packageName = context.packageName
                )
                repository.refreshFromCloud(syncFirst = false)
            },
            onFeedback = onFeedback
        )
    }
    val playState by playManager.state.collectAsState()

    DisposableEffect(playManager) {
        playManager.connectAndLoad()
        onDispose { playManager.destroy() }
    }

    val sub = state.subscription
    val isLaunchPass = state.effectivePlan == PlanTier.PRO &&
        sub?.status == "trialing" &&
        !sub.currentPeriodEnd.isNullOrBlank()
    val uid = state.session?.userId.orEmpty()
    val email = state.session?.email.orEmpty()

    val proProductId = if (yearly) BillingUrlHelper.PLAY_PRO_YEARLY else BillingUrlHelper.PLAY_PRO_MONTHLY
    val teamProductId = if (yearly) BillingUrlHelper.PLAY_TEAM_YEARLY else BillingUrlHelper.PLAY_TEAM_MONTHLY
    val playProOffer = playState.offersByProductId[proProductId]
    val playTeamOffer = playState.offersByProductId[teamProductId]

    val stripeProUrl = BillingUrlHelper.buildStripeCheckoutUrl(
        if (yearly) billingCfg.stripeProYearly else billingCfg.stripeProMonthly,
        uid,
        email
    )
    val stripeTeamUrl = BillingUrlHelper.buildStripeCheckoutUrl(
        if (yearly) billingCfg.stripeTeamYearly else billingCfg.stripeTeamMonthly,
        uid,
        email
    )
    val rzpProUrl = if (billingCfg.razorpayEnabled) {
        BillingUrlHelper.buildRazorpayCheckoutUrl(billingCfg.razorpayProLink, uid, email, PlanTier.PRO)
    } else null
    val rzpTeamUrl = if (billingCfg.razorpayEnabled) {
        BillingUrlHelper.buildRazorpayCheckoutUrl(billingCfg.razorpayTeamLink, uid, email, PlanTier.TEAM)
    } else null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Plans & Subscriptions", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
                        }
                    },
                    actions = {
                        IconButton(
                            enabled = !refreshingPlan && !state.isOffline,
                            onClick = {
                                refreshingPlan = true
                                scope.launch {
                                    try {
                                        repository.refreshFromCloud(syncFirst = false)
                                        onFeedback("Subscription status refreshed.")
                                    } catch (ex: Throwable) {
                                        onFeedback(SafeErrors.toSafeMessage(ex))
                                    } finally {
                                        refreshingPlan = false
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh plan status")
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Current subscription banner
                item {
                    Spacer(Modifier.height(4.dp))
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, TreequillColors.ProGold.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, tint = TreequillColors.ProGold)
                                    Text(
                                        text = when {
                                            isLaunchPass -> "1-Year Free Pro Launch Pass"
                                            state.effectivePlan == PlanTier.PRO -> "Treequill Pro"
                                            state.effectivePlan == PlanTier.TEAM -> "Treequill Team"
                                            else -> "Treequill Free"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                PlanTierBadge(plan = state.effectivePlan)
                            }
                            Text(
                                text = when {
                                    isLaunchPass -> "Active free until ${sub?.currentPeriodEnd?.take(10)} • Reverts to Free (25 trees) afterward unless upgraded."
                                    sub?.currentPeriodEnd != null && state.effectivePlan != PlanTier.FREE ->
                                        "Active via ${sub.provider.replace('_', ' ')} through ${sub.currentPeriodEnd.take(10)}."
                                    else -> "Free tier includes up to 25 active photo-verified trees."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Billing cycle toggle
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = yearly,
                            onClick = { yearly = true },
                            label = { Text("Yearly (Save ~27%)") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = !yearly,
                            onClick = { yearly = false },
                            label = { Text("Monthly") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                // Free Tier Card
                item {
                    PlanComparisonCard(
                        title = "Free",
                        priceLabel = "$0",
                        subtitle = "Backyard planters & beginners getting started",
                        perks = listOf(
                            "Up to 25 active photo-verified trees",
                            "1 proof photo per planting (5 MB max)",
                            "30+ native species & survival check-ins",
                            "Printable QR stake tags & JSON export"
                        ),
                        isCurrent = state.effectivePlan == PlanTier.FREE
                    )
                }

                // Pro Tier Card
                item {
                    val fallbackPrice = if (yearly) "$79 / year" else "$9 / month"
                    PlanComparisonCard(
                        title = "Pro",
                        priceLabel = playProOffer?.formattedPrice ?: fallbackPrice,
                        subtitle = "Dedicated growers, arborists & field stewards",
                        perks = listOf(
                            "Unlimited active trees & custom species",
                            "Up to 5 proof photos per site + full timelines",
                            "Verifiable A4 PDF certificates & Impact Reports",
                            "Plot spacing planner, CSV & GeoJSON exports",
                            "Automated care & watering notifications"
                        ),
                        isCurrent = state.effectivePlan == PlanTier.PRO,
                        highlighted = true
                    ) {
                        if (playProOffer != null) {
                            Button(
                                onClick = {
                                    val act = context.findActivity()
                                    if (act != null) playManager.launchSubscription(act, proProductId, uid)
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Subscribe via Google Play (${playProOffer.formattedPrice})")
                            }
                        }
                        if (rzpProUrl != null) {
                            OutlinedButton(
                                onClick = { openExternalBillingUrl(context, rzpProUrl, onFeedback) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pay in INR via Razorpay (UPI / Card)")
                            }
                        }
                        if (stripeProUrl != null) {
                            OutlinedButton(
                                onClick = { openExternalBillingUrl(context, stripeProUrl, onFeedback) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Checkout with Stripe ($fallbackPrice)")
                            }
                        }
                    }
                }

                // Team Tier Card
                item {
                    val fallbackPrice = if (yearly) "$249 / year" else "$29 / month"
                    PlanComparisonCard(
                        title = "Team",
                        priceLabel = playTeamOffer?.formattedPrice ?: fallbackPrice,
                        subtitle = "Schools, NGOs, Panchayats & planting drives",
                        perks = listOf(
                            "Everything in Pro + 10 photos per site",
                            "Shared organization workspace (5 seats included)",
                            "Owner, admin & field member roles",
                            "Team challenges & branded PDF impact reports"
                        ),
                        isCurrent = state.effectivePlan == PlanTier.TEAM
                    ) {
                        if (playTeamOffer != null) {
                            Button(
                                onClick = {
                                    val act = context.findActivity()
                                    if (act != null) playManager.launchSubscription(act, teamProductId, uid)
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Subscribe Team via Google Play (${playTeamOffer.formattedPrice})")
                            }
                        }
                        if (rzpTeamUrl != null) {
                            OutlinedButton(
                                onClick = { openExternalBillingUrl(context, rzpTeamUrl, onFeedback) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pay Team INR via Razorpay")
                            }
                        }
                        if (stripeTeamUrl != null) {
                            OutlinedButton(
                                onClick = { openExternalBillingUrl(context, stripeTeamUrl, onFeedback) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Checkout Team with Stripe ($fallbackPrice)")
                            }
                        }
                    }
                }

                // Google Play Restore & Web Billing / Portal Controls
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!playState.statusNote.isNullOrBlank()) {
                                Text(
                                    text = playState.statusNote.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { playManager.restorePurchases() },
                                    enabled = !playState.isLoading,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restore Play")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val pricingUrl = "${supabaseCfg.siteUrl.trimEnd('/')}/pricing"
                                        openExternalBillingUrl(context, pricingUrl, onFeedback)
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Web Pricing")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    openExternalBillingUrl(
                                        context,
                                        "https://play.google.com/store/account/subscriptions",
                                        onFeedback
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text("Manage or Cancel in Google Play")
                            }
                            if (billingCfg.stripePortalUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { openExternalBillingUrl(context, billingCfg.stripePortalUrl, onFeedback) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text("Manage or Cancel in Stripe Portal")
                                }
                            }
                            Text(
                                text = "Honest policy: Treequill never makes surprise charges. Subscriptions can be canceled anytime with 2 taps in Google Play or Stripe before renewal.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun PlanComparisonCard(
    title: String,
    priceLabel: String,
    subtitle: String,
    perks: List<String>,
    isCurrent: Boolean,
    highlighted: Boolean = false,
    actions: @Composable () -> Unit = {}
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (isCurrent) {
                    StatusPill(
                        label = "Current plan",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Text(
                text = priceLabel,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            perks.forEach { perk ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(perk, style = MaterialTheme.typography.bodyMedium)
                }
            }
            actions()
        }
    }
}

private fun openExternalBillingUrl(
    context: android.content.Context,
    url: String,
    onFeedback: (String) -> Unit
) {
    runCatching {
        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
    }.onFailure {
        onFeedback("Unable to open browser checkout on this device.")
    }
}
