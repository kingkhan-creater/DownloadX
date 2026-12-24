package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.navigation.AppNavGraph
import com.example.ui.DownloadXViewModel
import com.example.ui.theme.DownloadXTheme
import com.example.ui.theme.ProvideAppLanguage

class MainActivity : ComponentActivity() {
    private val viewModel: DownloadXViewModel by viewModels {
        DownloadXViewModel.Factory((application as DownloadXApp).container)
    }

    private var pendingSharedUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingSharedUrl = extractIncomingUrl(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            DownloadXTheme(themePreference = settings.theme) {
                ProvideAppLanguage(preference = settings.language) {
                    AppNavGraph(
                        viewModel = viewModel,
                        incomingSharedUrl = pendingSharedUrl,
                        onConsumeSharedUrl = { pendingSharedUrl = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUrl(intent)?.let { pendingSharedUrl = it }
    }

    private fun extractIncomingUrl(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                    if (!text.isNullOrBlank()) {
                        Regex("""https?://\S+|magnet:\?\S+""", RegexOption.IGNORE_CASE)
                            .find(text)?.value
                    } else null
                } else null
            }
            Intent.ACTION_VIEW -> intent.dataString?.takeIf {
                it.startsWith("magnet:", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true) ||
                    it.startsWith("http://", ignoreCase = true)
            }
            else -> null
        }
    }
}
