package com.ovigest.feature.screenstreaming.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.lifecycle.ViewModel
import com.ovigest.feature.screenstreaming.ControlMode
import com.ovigest.feature.screenstreaming.DiscoveredDevice
import com.ovigest.feature.screenstreaming.FrameRate
import com.ovigest.feature.screenstreaming.ScreenStreamingManager
import com.ovigest.feature.screenstreaming.ScreenStreamingState
import com.ovigest.feature.screenstreaming.VideoResolution
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class ScreenStreamingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val manager: ScreenStreamingManager,
) : ViewModel() {

    val state: StateFlow<ScreenStreamingState> = manager.state
    val discovered: StateFlow<List<DiscoveredDevice>> = manager.discovered

    fun bindActivity(activity: Activity?) = manager.bindActivity(activity)

    /**
     * Intent de consentement Android 14 : createConfigForUserChoice laisse l'utilisateur
     * choisir écran complet OU une seule application (dialog système). Nouveau consentement
     * requis à CHAQUE session (exigence Android 14, jamais contournée).
     */
    fun consentIntent(): Intent {
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForUserChoice())
        } else {
            mpm.createScreenCaptureIntent()
        }
    }

    fun onConsent(resultCode: Int, data: Intent?) {
        if (resultCode == Activity.RESULT_OK && data != null) manager.start(resultCode, data)
    }

    fun pause() = manager.pause()
    fun resume() = manager.resume()
    fun stop() = manager.stop()
    fun setResolution(resolution: VideoResolution) = manager.setResolution(resolution)
    fun setFrameRate(frameRate: FrameRate) = manager.setFrameRate(frameRate)
    fun setControlMode(mode: ControlMode) = manager.setControlMode(mode)
    fun accessibilityEnabled(): Boolean = manager.accessibilityEnabled()
    fun clearError() = manager.clearError()
    fun clearMessage() = manager.clearMessage()
}