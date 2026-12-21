package com.iris.reader

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.ui.reader.LocalVolumeKeyRegistrar
import com.iris.reader.core.ui.theme.IrisReaderTheme
import com.iris.reader.ui.IrisReaderRoot
import com.iris.reader.ui.SharedTextIntent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    @Volatile
    private var volumeKeyHandler: ((KeyEvent) -> Boolean)? = null

    private val pendingSharedText = MutableStateFlow<SharedTextIntent?>(null)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handler = volumeKeyHandler
        if (handler != null && handler(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingShareIntent(intent)
        }
        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val sharedPayload by pendingSharedText.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = prefs.darkModeOverride ?: systemDark

            IrisReaderTheme(
                accentTheme = prefs.accentTheme,
                darkTheme = effectiveDark,
                useDynamicColor = prefs.useDynamicColor,
                isEInkMode = prefs.isEInkMode,
            ) {
                CompositionLocalProvider(
                    LocalVolumeKeyRegistrar provides { handler -> volumeKeyHandler = handler },
                ) {
                    IrisReaderRoot(
                        preferences = prefs,
                        preferencesRepository = preferencesRepository,
                        pendingSharedText = sharedPayload,
                        onConsumeSharedText = { pendingSharedText.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val mime = intent.type?.lowercase().orEmpty()
        if (!mime.startsWith("text/")) return
        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: return
        if (sharedText.isBlank()) return
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        pendingSharedText.value = SharedTextIntent(
            id = System.nanoTime(),
            text = sharedText,
            subject = subject,
            mimeType = mime,
        )
    }
}
