package dev.treequill.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.treequill.app.core.OAuthRedirectParser
import dev.treequill.app.core.ParsedOAuthRedirect
import dev.treequill.app.ui.TreequillAppRoot

class MainActivity : ComponentActivity() {

    private var pendingOAuthRedirect by mutableStateOf<ParsedOAuthRedirect?>(null)
    private var incomingAuthError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as TreequillApplication).container
        setContent {
            TreequillAppRoot(
                container = container,
                incomingOAuthRedirect = pendingOAuthRedirect,
                incomingAuthError = incomingAuthError,
                onConsumedOAuth = {
                    pendingOAuthRedirect = null
                    incomingAuthError = null
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val rawUri = intent?.data?.toString() ?: return
        when (val parsed = OAuthRedirectParser.parse(rawUri)) {
            is ParsedOAuthRedirect.AuthorizationCode,
            is ParsedOAuthRedirect.ImplicitTokens -> {
                pendingOAuthRedirect = parsed
                incomingAuthError = null
            }
            is ParsedOAuthRedirect.Error -> {
                pendingOAuthRedirect = null
                incomingAuthError = parsed.message
            }
            ParsedOAuthRedirect.EmptyAuthCallback -> {
                pendingOAuthRedirect = null
                incomingAuthError =
                    "Google sign-in returned without an authorization code. Confirm dev.treequill.app://auth/callback is added to Supabase → Authentication → URL Configuration → Redirect URLs."
            }
            ParsedOAuthRedirect.Ignored -> Unit
        }
    }
}
