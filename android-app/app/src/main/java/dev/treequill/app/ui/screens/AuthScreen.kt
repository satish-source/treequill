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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.treequill.app.core.Config
import dev.treequill.app.core.SafeErrors
import dev.treequill.app.core.Validation
import dev.treequill.app.data.SupabaseClient
import dev.treequill.app.ui.components.TreequillLogoMark
import dev.treequill.app.ui.theme.TreequillTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    supabaseClient: SupabaseClient?,
    initialError: String? = null,
    isCompletingExternalAuth: Boolean = false,
    onAuthenticated: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var isSignupMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember(initialError) { mutableStateOf(initialError) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var needsVerification by remember { mutableStateOf(false) }
    var awaitingGoogleReturn by remember { mutableStateOf(false) }

    val latestCompleting by rememberUpdatedState(isCompletingExternalAuth)
    val latestError by rememberUpdatedState(errorMsg)
    val latestInfo by rememberUpdatedState(infoMsg)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingGoogleReturn) {
                scope.launch {
                    delay(750)
                    if (awaitingGoogleReturn && !latestCompleting && latestError == null && latestInfo == null) {
                        awaitingGoogleReturn = false
                        errorMsg =
                            "Google sign-in did not redirect back to the app. Confirm that dev.treequill.app://auth/callback is added to Supabase → Authentication → URL Configuration → Redirect URLs."
                    } else if (!latestCompleting) {
                        awaitingGoogleReturn = false
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val isBusy = busy || isCompletingExternalAuth

    var runtimeCfg by remember { mutableStateOf(Config.getSupabaseConfig(context)) }
    var showConfigEditor by remember { mutableStateOf(!runtimeCfg.isConfigured) }
    var customUrl by remember { mutableStateOf(runtimeCfg.url) }
    var customAnon by remember { mutableStateOf(runtimeCfg.anonKey) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TreequillLogoMark(size = 44.dp)
                Column {
                    Text("Treequill", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Record every tree you plant and follow how it grows.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (showConfigEditor) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (runtimeCfg.isConfigured) "Supabase connection override" else "Connect Supabase project",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = customUrl,
                            onValueChange = { customUrl = it },
                            label = { Text("Supabase Project URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customAnon,
                            onValueChange = { customAnon = it },
                            label = { Text("Supabase Anon Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                Config.saveCustomSupabaseConfig(context, customUrl, customAnon)
                                runtimeCfg = Config.getSupabaseConfig(context)
                                if (runtimeCfg.isConfigured) {
                                    showConfigEditor = false
                                    infoMsg = "Supabase keys saved locally."
                                } else {
                                    errorMsg = "Enter a valid https:// Supabase URL and anon key."
                                }
                            }
                        ) {
                            Text("Save connection")
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        if (isSignupMode) "Create free Treequill account" else "Sign in to workspace",
                        style = MaterialTheme.typography.titleLarge
                    )

                    OutlinedButton(
                        onClick = {
                            if (supabaseClient == null || !runtimeCfg.isConfigured) {
                                errorMsg = "Configure Supabase URL & anon key first."
                                showConfigEditor = true
                                return@OutlinedButton
                            }
                            errorMsg = null
                            infoMsg = null
                            try {
                                val uri = supabaseClient.buildGoogleOAuthUrl()
                                awaitingGoogleReturn = true
                                CustomTabsIntent.Builder().build().launchUrl(context, uri)
                            } catch (ex: Throwable) {
                                awaitingGoogleReturn = false
                                errorMsg = SafeErrors.toAuthMessage(ex)
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (isCompletingExternalAuth) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Text("Completing Google sign-in...")
                            }
                        } else {
                            Text("Continue with Google")
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(modifier = Modifier.weight(1f))
                        Text(
                            "  OR EMAIL  ",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f))
                    }

                    if (isSignupMode) {
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Full name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email address") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isSignupMode) {
                        PasswordRequirementsChecklist(password)
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(
                                onClick = {
                                    val emailErr = Validation.validateEmail(email)
                                    if (emailErr != null) {
                                        errorMsg = emailErr
                                        return@TextButton
                                    }
                                    if (supabaseClient == null || !runtimeCfg.isConfigured) {
                                        errorMsg = "Configure Supabase first."
                                        return@TextButton
                                    }
                                    busy = true
                                    errorMsg = null
                                    infoMsg = null
                                    scope.launch {
                                        try {
                                            supabaseClient.sendPasswordReset(email)
                                            infoMsg = "Password reset link sent to ${email.trim()}."
                                        } catch (ex: Throwable) {
                                            errorMsg = SafeErrors.toAuthMessage(ex)
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !isBusy
                            ) {
                                Text("Forgot password?")
                            }
                        }
                    }

                    errorMsg?.let { errText ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f))) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = errText,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (needsVerification && supabaseClient != null) {
                                    TextButton(
                                        onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    supabaseClient.resendSignupConfirmation(email)
                                                    infoMsg = "Verification email sent. Check your inbox."
                                                    needsVerification = false
                                                    errorMsg = null
                                                } catch (ex: Throwable) {
                                                    errorMsg = SafeErrors.toAuthMessage(ex)
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        }
                                    ) {
                                        Text("Resend verification email")
                                    }
                                }
                            }
                        }
                    }

                    infoMsg?.let { infoText ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Text(
                                text = infoText,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            errorMsg = null
                            infoMsg = null
                            needsVerification = false
                            if (supabaseClient == null || !runtimeCfg.isConfigured) {
                                showConfigEditor = true
                                errorMsg = "Enter Supabase Project URL and anon key first."
                                return@Button
                            }
                            if (isSignupMode) {
                                val nameErr = Validation.validateFullName(fullName)
                                val emailErr = Validation.validateEmail(email)
                                val passErr = Validation.validatePassword(password)
                                val firstErr = nameErr ?: emailErr ?: passErr
                                if (firstErr != null) {
                                    errorMsg = firstErr
                                    return@Button
                                }
                            } else {
                                val emailErr = Validation.validateEmail(email)
                                val firstErr = emailErr ?: if (password.isBlank()) "Enter your password." else null
                                if (firstErr != null) {
                                    errorMsg = firstErr
                                    return@Button
                                }
                            }

                            busy = true
                            scope.launch {
                                try {
                                    if (isSignupMode) {
                                        val signedInImmediately = supabaseClient.signUp(fullName, email, password)
                                        if (signedInImmediately) {
                                            onAuthenticated()
                                        } else {
                                            infoMsg = "Verification email sent to ${email.trim()}. Click the link in your email, then sign in."
                                            isSignupMode = false
                                        }
                                    } else {
                                        supabaseClient.signInWithPassword(email, password)
                                        onAuthenticated()
                                    }
                                } catch (ex: Throwable) {
                                    val msg = SafeErrors.toAuthMessage(ex)
                                    if (msg.contains("verify your email", ignoreCase = true)) {
                                        needsVerification = true
                                    }
                                    errorMsg = msg
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        if (busy) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Text(
                                    if (isSignupMode) "Creating account..." else "Signing in...",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        } else {
                            Text(if (isSignupMode) "Create account" else "Sign in")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isSignupMode) "Already have an account?" else "New to Treequill?",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(
                            onClick = {
                                isSignupMode = !isSignupMode
                                errorMsg = null
                                infoMsg = null
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                if (isSignupMode) "Sign in" else "Create free account",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val site = runtimeCfg.siteUrl.trimEnd('/')
                TextButton(
                    onClick = {
                        runCatching {
                            CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse("$site/privacy"))
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Privacy Policy")
                }
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(
                    onClick = {
                        runCatching {
                            CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse("$site/terms"))
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Terms")
                }
            }
        }
    }
}

@Composable
private fun PasswordRequirementsChecklist(password: String) {
    val rules = listOf(
        "10+ chars" to (password.length >= 10),
        "Lowercase" to password.any { it in 'a'..'z' },
        "Uppercase" to password.any { it in 'A'..'Z' },
        "Number" to password.any { it in '0'..'9' }
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        rules.forEach { (label, ok) ->
            Text(
                text = (if (ok) "✓ " else "• ") + label,
                style = MaterialTheme.typography.labelMedium,
                color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewAuthScreen() {
    TreequillTheme {
        AuthScreen(supabaseClient = null, onAuthenticated = {})
    }
}
