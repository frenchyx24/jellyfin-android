package org.jellyfin.mobile.player.ui

import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.view.OrientationEventListener
import android.view.MotionEvent
import android.widget.ImageButton
import androidx.core.view.isVisible
import androidx.media3.ui.PlayerView
import org.jellyfin.mobile.databinding.FragmentPlayerBinding
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.extensions.lockOrientation
import org.jellyfin.mobile.utils.isAutoRotateOn

class PlayerLockScreenHelper(
    private val playerFragment: PlayerFragment,
    private val playerBinding: FragmentPlayerBinding,
    private val orientationListener: OrientationEventListener,
) {
    private val playerView: PlayerView by playerBinding::playerView
    private val unlockScreenButton: ImageButton by playerBinding::unlockScreenButton
    private var locked = false
    private var pressStartedAt = 0L
    private val unlockProgress = UnlockProgressDrawable()
    private val unlockAction = Runnable { unlockScreen() }
    private val updateProgress = object : Runnable {
        override fun run() {
            if (!locked || pressStartedAt == 0L) return
            unlockProgress.progress = ((android.os.SystemClock.uptimeMillis() - pressStartedAt) / UNLOCK_HOLD_MS.toFloat()).coerceIn(0f, 1f)
            unlockScreenButton.invalidate()
            if (unlockProgress.progress >= 1f) unlockAction.run() else unlockScreenButton.postDelayed(this, 16L)
        }
    }

    /**
     * Runnable that hides the unlock screen button, used by [peekUnlockButton]
     */
    private val hideUnlockButtonAction = Runnable {
        hideUnlockButton()
    }

    init {
        val originalBackground = unlockScreenButton.background ?: ColorDrawable(Color.TRANSPARENT)
        unlockScreenButton.background = LayerDrawable(arrayOf(originalBackground, unlockProgress))
        unlockScreenButton.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (locked) {
                        playerView.removeCallbacks(hideUnlockButtonAction)
                        pressStartedAt = android.os.SystemClock.uptimeMillis()
                        unlockScreenButton.post(updateProgress)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    unlockScreenButton.removeCallbacks(updateProgress)
                    pressStartedAt = 0L
                    if (locked && unlockProgress.progress < 1f) unlockProgress.progress = 0f
                    unlockScreenButton.invalidate()
                    if (locked) peekUnlockButton()
                    true
                }
                else -> locked
            }
        }
    }

    fun lockScreen() {
        locked = true
        unlockProgress.progress = 0f
        playerView.useController = false
        orientationListener.disable()
        playerFragment.requireActivity().lockOrientation()
        peekUnlockButton()
    }

    private fun unlockScreen() {
        if (!locked) return
        locked = false
        unlockProgress.progress = 0f
        hideUnlockButton()
        val activity = playerFragment.requireActivity()
        if (activity.isAutoRotateOn()) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        orientationListener.enable()
        if (!AndroidVersion.isAtLeastN || !activity.isInPictureInPictureMode) {
            playerView.useController = true
            playerView.apply {
                if (!isControllerFullyVisible) showController()
            }
        }
    }

    fun peekUnlockButton() {
        playerView.removeCallbacks(hideUnlockButtonAction)
        unlockScreenButton.isVisible = true
        playerView.postDelayed(hideUnlockButtonAction, Constants.DEFAULT_CONTROLS_TIMEOUT_MS.toLong())
    }

    fun hideUnlockButton() {
        unlockScreenButton.isVisible = false
    }

    fun isLocked(): Boolean = locked

    private class UnlockProgressDrawable : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        var progress: Float = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            if (progress <= 0f) return
            val inset = paint.strokeWidth
            canvas.drawArc(RectF(bounds).apply { inset(inset, inset) }, -90f, progress * 360f, false, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private companion object {
        const val UNLOCK_HOLD_MS = 2_000L
    }
}
