package io.github.sudantha1.nexus

import android.app.Application
import android.os.Build
import android.webkit.WebView
import io.github.sudantha1.nexus.core.media.MediaPlaybackService
import io.github.sudantha1.nexus.core.media.NexusMediaController

class NexusApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = getProcessName()
            if (processName != packageName) {
                runCatching { WebView.setDataDirectorySuffix(processName.substringAfter(':', "sub")) }
            }
        }
        NexusMediaController.init(this)
        MediaPlaybackService.ensureChannel(this)
    }
}
