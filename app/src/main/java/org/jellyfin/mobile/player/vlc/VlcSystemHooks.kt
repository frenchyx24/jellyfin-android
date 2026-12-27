package org.jellyfin.mobile.player.vlc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat

/**
 * What ExoPlayer does by itself and libVLC does not: audio focus, pause when the headphones are
 * unplugged, and wake/Wi-Fi locks while playing. All calls are made on the main thread.
 */
class VlcSystemHooks(private val context: Context, private val listener: Listener) {
    interface Listener {
        /** Another app took the sound for good, or the headphones were unplugged. */
        fun pauseRequested()

        /** Short interruption (call, navigation): false = it ended, resume. */
        fun interrupted(active: Boolean)

        fun duck(active: Boolean)
    }

    private val audioManager = context.getSystemService<AudioManager>()!!
    private val wakeLock = context.getSystemService<PowerManager>()!!
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nflix:vlc").apply { setReferenceCounted(false) }

    @Suppress("DEPRECATION")
    private val wifiLock = context.applicationContext.getSystemService<WifiManager>()
        ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "nflix:vlc")?.apply { setReferenceCounted(false) }

    private val focusRequest = AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributesCompat.Builder()
                .setUsage(AudioAttributesCompat.USAGE_MEDIA)
                .setContentType(AudioAttributesCompat.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setOnAudioFocusChangeListener(::onFocusChange)
        .build()

    private var active = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) listener.pauseRequested()
        }
    }

    /** Playback wants to run. Safe to call repeatedly. */
    @Suppress("WakelockTimeout")
    fun start() {
        AudioManagerCompat.requestAudioFocus(audioManager, focusRequest)
        if (active) return
        active = true
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_EXPORTED,
        )
        wakeLock.acquire()
        wifiLock?.acquire()
    }

    /** Paused by the user or by us: keep the focus (so a transient loss can resume), drop the locks. */
    fun pause() {
        if (!active) return
        active = false
        runCatching { context.unregisterReceiver(noisyReceiver) }
        if (wakeLock.isHeld) wakeLock.release()
        if (wifiLock?.isHeld == true) wifiLock.release()
    }

    fun stop() {
        pause()
        AudioManagerCompat.abandonAudioFocusRequest(audioManager, focusRequest)
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> listener.pauseRequested()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> listener.interrupted(true)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> listener.duck(true)
            AudioManager.AUDIOFOCUS_GAIN -> {
                listener.duck(false)
                listener.interrupted(false)
            }
        }
    }
}
