package com.cognara.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cognara.app.ui.CognaraApp

class MainActivity : ComponentActivity() {
    // Text shared into COGNARA (ACTION_SEND text/plain, see manifest).
    // Held as Compose state so onNewIntent (singleTop) can deliver a
    // second share without recreating the activity; CognaraApp consumes
    // it once and clears it through the callback below.
    private var sharedText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Only a fresh launch reads the share extra: after a rotation the
        // same intent is redelivered and must not re-trigger creation.
        if (savedInstanceState == null) {
            sharedText = extractSharedText(intent)
        }
        setContent {
            CognaraApp(
                sharedText = sharedText,
                onSharedTextConsumed = { sharedText = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)?.let { sharedText = it }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (intent.type?.startsWith("text/") != true) return null
        return intent.getStringExtra(Intent.EXTRA_TEXT)
            ?.trim()?.takeIf { it.isNotEmpty() }
    }
}
