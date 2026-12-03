package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.local.FolioDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.repository.FolioRepository
import com.example.engine.DocumentEngineCoordinator

class MainActivity : ComponentActivity() {

    private var pendingExternalUri by mutableStateOf<Uri?>(null)

    private val repository: FolioRepository by lazy {
        val db = FolioDatabase.getInstance(applicationContext)
        val prefs = PreferencesRepository(applicationContext)
        val engine = DocumentEngineCoordinator(applicationContext)
        FolioRepository(
            context = applicationContext,
            dao = db.folioDao(),
            preferences = prefs,
            engine = engine
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            captureIncomingIntent(intent)
        }

        setContent {
            FolioApp(
                repository = repository,
                incomingUri = pendingExternalUri,
                onIncomingUriConsumed = { pendingExternalUri = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { uri ->
                    pendingExternalUri = uri
                } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri?.let { uri ->
                    pendingExternalUri = uri
                }
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val streamUri: Uri? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val resolved = streamUri
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                if (resolved != null) {
                    pendingExternalUri = resolved
                }
            }
        }
    }
}
