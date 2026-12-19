package dev.treequill.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.treequill.app.ui.TreequillAppRoot

class MainActivity : ComponentActivity() {

    private var pendingOAuthCode by mutableStateOf<String?>(null)
    private var incomingAuthError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as TreequillApplication).container
        setContent {
            TreequillAppRoot(
                container = container,
                incomingOAuthCode = pendingOAuthCode,
                incomingAuthError = incomingAuthError,
                onConsumedOAuthCode = {
                    pendingOAuthCode = null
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
        val data: Uri = intent?.data ?: return
        if (data.scheme == "dev.treequill.app" && data.host == "auth") {
            val code = data.getQueryParameter("code")
            val error = data.getQueryParameter("error_description") ?: data.getQueryParameter("error")
            if (!code.isNullOrBlank()) {
                pendingOAuthCode = code
            } else if (!error.isNullOrBlank()) {
                incomingAuthError = "Google sign-in canceled or denied: $error"
            }
        }
    }
}
