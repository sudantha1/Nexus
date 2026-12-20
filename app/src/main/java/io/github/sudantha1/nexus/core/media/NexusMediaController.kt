package io.github.sudantha1.nexus.core.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import io.github.sudantha1.nexus.core.model.MediaSessionState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface MediaCommand {
    data object Play : MediaCommand
    data object Pause : MediaCommand
    data object TogglePlayPause : MediaCommand
    data object Previous : MediaCommand
    data object Next : MediaCommand
    data object Stop : MediaCommand
    data class SeekTo(val positionMs: Long) : MediaCommand
    data object Duck : MediaCommand
    data object Unduck : MediaCommand
}

/**
 * Coordinates WebView media playback state, Android AudioFocus, Becoming-Noisy headphone
 * disconnect protection, Picture-in-Picture controls, and MediaPlaybackService notifications.
 */
object NexusMediaController {

    private val _state = MutableStateFlow(MediaSessionState())
    val state: StateFlow<MediaSessionState> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<Pair<String, MediaCommand>>(extraBufferCapacity = 16)
    val commands: SharedFlow<Pair<String, MediaCommand>> = _commands.asSharedFlow()

    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequestCompat? = null
    private var resumeOnTransientGain = false
    private var noisyReceiverRegistered = false
    private var appContextRef: Context? = null

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (_state.value.isPlaying) {
                    dispatchCommand(MediaCommand.Pause)
                }
            }
        }
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    fun onWebMediaStateUpdated(
        context: Context,
        newState: MediaSessionState,
        backgroundPlaybackEnabled: Boolean,
    ) {
        val previous = _state.value
        // Ignore idle updates from a non-owning tab while another tab is actively playing
        if (previous.isPlaying && previous.tabId.isNotEmpty() &&
            previous.tabId != newState.tabId && !newState.isPlaying
        ) {
            return
        }

        _state.value = newState

        if (newState.isPlaying) {
            requestAudioFocusAndRegisterNoisy(context.applicationContext)
            if (backgroundPlaybackEnabled) {
                MediaPlaybackService.startOrUpdate(context.applicationContext)
            }
        } else if (previous.isPlaying && !newState.isPlaying) {
            unregisterNoisyReceiver()
            if (newState.hasMedia && backgroundPlaybackEnabled) {
                MediaPlaybackService.startOrUpdate(context.applicationContext)
            }
        }
    }

    fun dispatchCommand(command: MediaCommand) {
        val targetTabId = _state.value.tabId
        if (command is MediaCommand.Stop) {
            abandonAudioFocus()
            unregisterNoisyReceiver()
            _state.value = MediaSessionState()
        }
        _commands.tryEmit(targetTabId to command)
    }

    fun clearForTab(context: Context, tabId: String) {
        if (_state.value.tabId == tabId) {
            abandonAudioFocus()
            unregisterNoisyReceiver()
            _state.value = MediaSessionState()
            MediaPlaybackService.stopService(context.applicationContext)
        }
    }

    private fun requestAudioFocusAndRegisterNoisy(appCtx: Context) {
        val am = audioManager ?: (appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
            ?.also { audioManager = it } ?: return

        if (focusRequest == null) {
            val attrs = AudioAttributesCompat.Builder()
                .setUsage(AudioAttributesCompat.USAGE_MEDIA)
                .setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
                .build()

            focusRequest = AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { focusChange ->
                    when (focusChange) {
                        AudioManager.AUDIOFOCUS_LOSS -> {
                            resumeOnTransientGain = false
                            dispatchCommand(MediaCommand.Unduck)
                            dispatchCommand(MediaCommand.Pause)
                        }
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                            resumeOnTransientGain = _state.value.isPlaying
                            dispatchCommand(MediaCommand.Pause)
                        }
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                            dispatchCommand(MediaCommand.Duck)
                        }
                        AudioManager.AUDIOFOCUS_GAIN -> {
                            dispatchCommand(MediaCommand.Unduck)
                            if (resumeOnTransientGain) {
                                resumeOnTransientGain = false
                                dispatchCommand(MediaCommand.Play)
                            }
                        }
                    }
                }
                .build()
        }

        focusRequest?.let { AudioManagerCompat.requestAudioFocus(am, it) }

        if (!noisyReceiverRegistered) {
            runCatching {
                ContextCompat.registerReceiver(
                    appCtx,
                    noisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                noisyReceiverRegistered = true
            }
        }
    }

    private fun unregisterNoisyReceiver() {
        val ctx = appContextRef ?: return
        if (noisyReceiverRegistered) {
            runCatching { ctx.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    fun abandonAudioFocus() {
        val am = audioManager ?: return
        focusRequest?.let { AudioManagerCompat.abandonAudioFocusRequest(am, it) }
    }
}
