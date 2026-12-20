package io.github.sudantha1.nexus

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.sudantha1.nexus.core.media.MediaCommand
import io.github.sudantha1.nexus.core.media.NexusMediaController
import io.github.sudantha1.nexus.core.model.ExternalPlayerFallback
import io.github.sudantha1.nexus.core.model.MediaSessionState
import io.github.sudantha1.nexus.core.model.ThemeMode
import io.github.sudantha1.nexus.core.player.NextPlayerIntegration
import io.github.sudantha1.nexus.core.player.NextPlayerRequest
import io.github.sudantha1.nexus.core.webview.ExternalAppPrompt
import io.github.sudantha1.nexus.core.webview.SitePermissionPrompt
import io.github.sudantha1.nexus.ui.browser.BrowserScreen
import io.github.sudantha1.nexus.ui.browser.BrowserViewModel
import io.github.sudantha1.nexus.ui.theme.NexusTheme
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()

    private var isInPipState by mutableStateOf(false)
    private var askedNotificationPermThisSession = false
    private var pipReceiverRegistered = false

    private val nextPlayerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val parsed = NextPlayerIntegration.parseActivityResult(result.resultCode, result.data)
        viewModel.onNextPlayerResult(parsed)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            viewModel.postSnackbar("Notification permission denied; lock-screen media card may be hidden")
        }
    }

    private val hardwarePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ -> }

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            when (intent.getStringExtra(EXTRA_PIP_CMD)) {
                "toggle" -> NexusMediaController.dispatchCommand(MediaCommand.TogglePlayPause)
                "next" -> NexusMediaController.dispatchCommand(MediaCommand.Next)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        splashScreen.setKeepOnScreenCondition { !viewModel.isReady.value }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        registerPipReceiverIfNeeded()

        if (savedInstanceState == null) {
            handleIncomingBrowserIntent(intent)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.nextPlayerLaunchEvents.collectLatest { request ->
                        launchNextPlayerOrFallback(request)
                    }
                }
                launch {
                    viewModel.mediaState.collectLatest { media ->
                        if (media.isPlaying) {
                            requestNotificationPermissionIfNeeded()
                        }
                        updatePipParameters(media)
                    }
                }
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val useDarkIcons = when (settings.themeMode) {
                ThemeMode.LIGHT -> true
                ThemeMode.SYSTEM -> !systemDark
                ThemeMode.DARK_SLATE, ThemeMode.AMOLED -> false
            }

            LaunchedEffect(useDarkIcons) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = useDarkIcons
                controller.isAppearanceLightNavigationBars = useDarkIcons
            }

            NexusTheme(
                themeMode = settings.themeMode,
                animationMode = settings.animationMode,
            ) {
                BrowserScreen(
                    viewModel = viewModel,
                    isInPipMode = isInPipState,
                    onSetImmersiveBars = ::setImmersiveSystemBars,
                    onEnterPipRequested = ::enterPipNow,
                    onRequestAndroidPermissionsForSite = ::requestAndroidPermissionsForSite,
                    onLaunchExternalIntentSafely = ::launchExternalAppSafely,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingBrowserIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.webViewPool.onActivityResumed()
    }

    override fun onPause() {
        viewModel.webViewPool.onActivityPaused()
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Fallback auto-PiP for API 26-30 when leaving an actively playing HTML5 video
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O..Build.VERSION_CODES.R) {
            val settings = viewModel.settings.value
            val media = viewModel.mediaState.value
            if (settings.autoPipEnabled && media.isPlaying && media.videoWidth > 0) {
                enterPipNow()
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipState = isInPictureInPictureMode
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            viewModel.webViewPool.onLowMemoryTrim()
        }
    }

    override fun onDestroy() {
        unregisterPipReceiver()
        super.onDestroy()
    }

    private fun handleIncomingBrowserIntent(incoming: Intent?) {
        val intent = incoming ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val url = intent.dataString?.trim()
                if (!url.isNullOrEmpty()) {
                    viewModel.openExternalIncomingUrl(url)
                }
            }
            Intent.ACTION_WEB_SEARCH -> {
                val query = intent.getStringExtra(SearchManager.QUERY)?.trim()
                if (!query.isNullOrEmpty()) {
                    viewModel.openExternalIncomingUrl(query)
                }
            }
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!sharedText.isNullOrEmpty()) {
                    val extractedUrl = Regex("https?://\\S+").find(sharedText)?.value ?: sharedText
                    viewModel.openExternalIncomingUrl(extractedUrl)
                }
            }
        }
    }

    private fun launchNextPlayerOrFallback(request: NextPlayerRequest) {
        val installedPkg = NextPlayerIntegration.resolveInstalledNextPlayerPackage(this)
        if (installedPkg != null) {
            val intent = NextPlayerIntegration.buildNextPlayerIntent(installedPkg, request)
            try {
                nextPlayerLauncher.launch(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Proceed to configured fallback below
            }
        }

        when (viewModel.settings.value.externalPlayerFallback) {
            ExternalPlayerFallback.SYSTEM_CHOOSER -> {
                runCatching {
                    startActivity(NextPlayerIntegration.buildSystemChooserIntent(request))
                }.onFailure {
                    viewModel.postSnackbar("No external video player found")
                }
            }
            ExternalPlayerFallback.BUILT_IN_WEBVIEW -> {
                viewModel.loadUrlInCurrentTab(request.streamUrl)
            }
            ExternalPlayerFallback.INSTALL_PROMPT -> {
                viewModel.createNewTab(
                    url = NextPlayerIntegration.NEXTPLAYER_RELEASES_URL,
                    selectImmediately = true,
                )
                viewModel.postSnackbar("Next Player not installed — opened sudantha1/nextplayer releases")
            }
        }
    }

    private fun launchExternalAppSafely(prompt: ExternalAppPrompt) {
        val extIntent = prompt.sanitized.intent ?: return
        try {
            startActivity(extIntent)
        } catch (_: ActivityNotFoundException) {
            val fallback = prompt.sanitized.fallbackUrl
            if (!fallback.isNullOrBlank()) {
                viewModel.loadUrlInCurrentTab(fallback)
            } else {
                viewModel.postSnackbar("No installed app handles ${prompt.sanitized.targetScheme}: links")
            }
        }
    }

    private fun requestAndroidPermissionsForSite(prompt: SitePermissionPrompt) {
        val needed = mutableListOf<String>()
        if (prompt.isGeolocation) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
                needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        } else {
            if (prompt.resources.any { it.contains("VIDEO_CAPTURE") } &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.CAMERA)
            }
            if (prompt.resources.any { it.contains("AUDIO_CAPTURE") } &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                needed.add(Manifest.permission.RECORD_AUDIO)
            }
        }
        if (needed.isNotEmpty()) {
            hardwarePermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (askedNotificationPermThisSession) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                askedNotificationPermThisSession = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun setImmersiveSystemBars(immersive: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun enterPipNow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            viewModel.postSnackbar("Picture-in-Picture requires Android 8.0+")
            return
        }
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            viewModel.postSnackbar("Picture-in-Picture is not supported on this device")
            return
        }
        val params = buildPipParams(viewModel.mediaState.value)
        runCatching { enterPictureInPictureMode(params) }
            .onFailure { viewModel.postSnackbar("Unable to enter Picture-in-Picture right now") }
    }

    private fun updatePipParameters(media: MediaSessionState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching { setPictureInPictureParams(buildPipParams(media)) }
    }

    private fun buildPipParams(media: MediaSessionState): PictureInPictureParams {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw UnsupportedOperationException("PiP requires API 26+")
        }
        val rawRatio = if (media.videoWidth > 0 && media.videoHeight > 0) {
            media.videoWidth.toFloat() / media.videoHeight.toFloat()
        } else {
            16f / 9f
        }
        val clamped = rawRatio.coerceIn(0.42f, 2.38f)
        val rational = Rational((clamped * 1000).toInt(), 1000)

        val toggleIntent = PendingIntent.getBroadcast(
            this,
            201,
            Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_PIP_CMD, "toggle"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val nextIntent = PendingIntent.getBroadcast(
            this,
            202,
            Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_PIP_CMD, "next"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val actions = listOf(
            RemoteAction(
                Icon.createWithResource(
                    this,
                    if (media.isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play,
                ),
                getString(R.string.pip_play_pause),
                getString(R.string.pip_play_pause),
                toggleIntent,
            ),
            RemoteAction(
                Icon.createWithResource(this, R.drawable.ic_media_next),
                getString(R.string.pip_next),
                getString(R.string.pip_next),
                nextIntent,
            ),
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(rational)
            .setActions(actions)

        val decor = window?.decorView
        if (decor != null && decor.width > 0 && decor.height > 0) {
            builder.setSourceRectHint(android.graphics.Rect(0, 0, decor.width, decor.height))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val autoEnter = viewModel.settings.value.autoPipEnabled &&
                media.isPlaying &&
                media.videoWidth > 0
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun registerPipReceiverIfNeeded() {
        if (pipReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                this,
                pipControlReceiver,
                IntentFilter(ACTION_PIP_CONTROL),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            pipReceiverRegistered = true
        }
    }

    private fun unregisterPipReceiver() {
        if (pipReceiverRegistered) {
            runCatching { unregisterReceiver(pipControlReceiver) }
            pipReceiverRegistered = false
        }
    }

    companion object {
        private const val ACTION_PIP_CONTROL = "io.github.sudantha1.nexus.PIP_CONTROL"
        private const val EXTRA_PIP_CMD = "cmd"
    }
}
