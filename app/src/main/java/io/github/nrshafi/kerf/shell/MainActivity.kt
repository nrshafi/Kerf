package io.github.nrshafi.kerf.shell

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.graphics.drawable.toDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.NavKey
import io.github.nrshafi.kerf.core.designsystem.KerfTheme
import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import io.github.nrshafi.kerf.core.plugin.CounterRoute
import io.github.nrshafi.kerf.core.plugin.HubRoute
import io.github.nrshafi.kerf.core.plugin.LocalVolumeKeyRegistry
import io.github.nrshafi.kerf.core.plugin.MediaRoute
import io.github.nrshafi.kerf.core.plugin.SorterRoute
import io.github.nrshafi.kerf.core.plugin.ToolIds
import io.github.nrshafi.kerf.core.plugin.VolumeKeyDirection
import io.github.nrshafi.kerf.core.plugin.VolumeKeyRegistry
import io.github.nrshafi.kerf.core.storage.KerfPreferences
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private var pendingExternalRoute by mutableStateOf<NavKey?>(null)
    private val volumeKeyRegistry = VolumeKeyRegistry()
    private var consumedVolumeUp = false
    private var consumedVolumeDown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as KerfApplication).appContainer
        lifecycleScope.launch(appContainer.dispatchers.io) {
            try {
                appContainer.trashManager.purgeExpired()
            } catch (_: java.io.IOException) {
                // Retry on next app open if storage is temporarily unavailable.
            } catch (_: SecurityException) {
                // Skip auto-purge when All files access has not been granted.
            }
        }
        val initialPrefs = runBlocking {
            withTimeoutOrNull(400L) {
                appContainer.preferencesRepository.readCurrentPreferences()
            } ?: KerfPreferences()
        }
        val launchRequest = parseLaunchRequest(intent)
        val pinnedTool = appContainer.toolRegistry.resolvePinnedStartTool(
            pinnedStartToolId = initialPrefs.pinnedStartToolId,
            hiddenIds = initialPrefs.hiddenToolIds,
        )
        val initialBackStack = LaunchIntentResolver.buildInitialBackStack(
            request = launchRequest,
            registry = appContainer.toolRegistry,
            pinnedStartTool = pinnedTool,
        )

        setContent {
            val prefs by appContainer.preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = initialPrefs)
            val isDark = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(prefs.toolOrderIds, prefs.hiddenToolIds) {
                ShortcutSyncHelper.syncDynamicShortcuts(
                    context = applicationContext,
                    visibleOrderedTools = appContainer.toolRegistry.visibleTools(
                        savedOrderIds = prefs.toolOrderIds,
                        hiddenIds = prefs.hiddenToolIds,
                    ),
                )
            }
            KerfTheme(
                themeMode = prefs.themeMode,
                dynamicColorEnabled = prefs.dynamicColorEnabled,
                oledBlackEnabled = prefs.oledBlackEnabled,
            ) {
                val backgroundColor = MaterialTheme.colorScheme.background
                DisposableEffect(isDark, backgroundColor) {
                    val transparent = android.graphics.Color.TRANSPARENT
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(transparent)
                        } else {
                            SystemBarStyle.light(transparent, transparent)
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(transparent)
                        } else {
                            SystemBarStyle.light(transparent, transparent)
                        },
                    )
                    val bgArgb = backgroundColor.toArgb()
                    window.setBackgroundDrawable(bgArgb.toDrawable())
                    window.decorView.setBackgroundColor(bgArgb)
                    onDispose {}
                }
                CompositionLocalProvider(LocalVolumeKeyRegistry provides volumeKeyRegistry) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = backgroundColor,
                    ) {
                        KerfNavHost(
                            appContainer = appContainer,
                            initialBackStack = initialBackStack,
                            pendingExternalNavigation = pendingExternalRoute,
                            onExternalNavigationConsumed = { pendingExternalRoute = null },
                        )
                    }
                }
            }
        }
    }

    override fun onPause() {
        consumedVolumeUp = false
        consumedVolumeDown = false
        super.onPause()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (volumeKeyRegistry.dispatch(VolumeKeyDirection.UP)) {
                    consumedVolumeUp = true
                    return true
                }
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (volumeKeyRegistry.dispatch(VolumeKeyDirection.DOWN)) {
                    consumedVolumeDown = true
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> if (consumedVolumeUp) {
                consumedVolumeUp = false
                return true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (consumedVolumeDown) {
                consumedVolumeDown = false
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val appContainer = (application as KerfApplication).appContainer
        val request = parseLaunchRequest(intent)
        val target = when (request) {
            is LaunchRequest.OpenSharedMedia -> MediaRoute(sharedUris = request.uris)
            is LaunchRequest.OpenSharedText -> io.github.nrshafi.kerf.core.plugin.UrlCleanerRoute(sharedText = request.text)
            is LaunchRequest.OpenTool -> {
                when (request.toolId) {
                    ToolIds.SORTER -> SorterRoute(autoPreview = request.autoPreview)
                    ToolIds.COUNTER -> CounterRoute(initialCounterId = request.counterId)
                    ToolIds.LIGHT -> io.github.nrshafi.kerf.core.plugin.LightRoute(launchFullScreen = request.lightFullScreen)
                    ToolIds.AUTO_CLICKER -> io.github.nrshafi.kerf.core.plugin.AutoClickerRoute(autoStartOverlay = request.autoStartOverlay)
                    else -> appContainer.toolRegistry.findById(request.toolId)?.route
                }
            }
            LaunchRequest.Default -> null
        }
        if (target != null && target != HubRoute) {
            pendingExternalRoute = target
        }
    }

    private fun parseLaunchRequest(intent: Intent?): LaunchRequest {
        if (intent == null) return LaunchRequest.Default
        val sharedUris = extractSharedUris(intent)
        val sharedText = if (sharedUris.isEmpty()) extractSharedText(intent) else null
        val autoPreview = intent.getBooleanExtra(KerfIntentExtras.EXTRA_AUTO_PREVIEW, false) ||
            intent.getStringExtra(KerfIntentExtras.EXTRA_AUTO_PREVIEW).equals("true", ignoreCase = true)
        val lightFullScreen = intent.getBooleanExtra(KerfIntentExtras.EXTRA_LIGHT_FULLSCREEN, false) ||
            intent.getStringExtra(KerfIntentExtras.EXTRA_LIGHT_FULLSCREEN).equals("true", ignoreCase = true)
        val autoStartOverlay = intent.getBooleanExtra(KerfIntentExtras.EXTRA_AUTOCLICKER_START_OVERLAY, false) ||
            intent.getStringExtra(KerfIntentExtras.EXTRA_AUTOCLICKER_START_OVERLAY).equals("true", ignoreCase = true)
        return LaunchIntentResolver.resolve(
            action = intent.action,
            startToolExtra = intent.getStringExtra(KerfIntentExtras.EXTRA_START_TOOL),
            autoPreviewExtra = autoPreview,
            sharedUris = sharedUris,
            sharedText = sharedText,
            counterIdExtra = intent.getStringExtra(KerfIntentExtras.EXTRA_COUNTER_ID),
            lightFullScreenExtra = lightFullScreen,
            autoStartOverlayExtra = autoStartOverlay,
        )
    }

    private fun extractSharedText(intent: Intent): String? {
        if (intent.action != Intent.ACTION_SEND) return null
        val extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (!extraText.isNullOrBlank()) return extraText
        val clip = intent.clipData ?: return null
        for (i in 0 until clip.itemCount) {
            val text = clip.getItemAt(i).text?.toString()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun extractSharedUris(intent: Intent): List<String> {
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.add(it)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.addAll(it)
                }
            }
        }
        if (uris.isEmpty()) {
            intent.clipData?.let { clipData ->
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i).uri?.let { uris.add(it) }
                }
            }
        }
        return uris.map { it.toString() }
    }
}
