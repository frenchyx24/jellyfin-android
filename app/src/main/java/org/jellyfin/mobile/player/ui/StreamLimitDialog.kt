package org.jellyfin.mobile.player.ui

import android.app.Dialog
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.jellyfin.mobile.nflix.data.StreamLimit

/**
 * « Trop d'écrans en même temps » (Nflix Family 1.9 stream limit): one row per screen of the account with
 * « Arrêter » on the other screens; a stop starts the playback again here, « Annuler » leaves the player.
 */
object StreamLimitDialog {
    fun show(
        context: Context,
        limit: StreamLimit?,
        onStop: (sessionId: String, done: (Boolean) -> Unit) -> Unit,
        onCancel: () -> Unit,
    ): Dialog {
        val dp = context.resources.displayMetrics.density
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * dp).toInt(), (8 * dp).toInt(), (24 * dp).toInt(), 0)
        }
        val error = TextView(context).apply {
            setTextColor(0xFFFF8A8A.toInt())
            visibility = android.view.View.GONE
        }
        val buttons = mutableListOf<Button>()
        lateinit var dialog: Dialog
        limit?.screens.orEmpty().forEach { s ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
            }
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(context).apply {
                text = s.device + if (s.current) " (cet appareil)" else ""
                textSize = 16f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (s.detail.isNotEmpty()) texts.addView(TextView(context).apply {
                text = s.detail
                textSize = 13f
                alpha = .7f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val sessionId = s.sessionId
            if (s.canStop && sessionId != null) {
                val stop = Button(context, null, android.R.attr.borderlessButtonStyle).apply { text = "Arrêter" }
                stop.setOnClickListener {
                    buttons.forEach { it.isEnabled = false }
                    stop.text = "Arrêt…"
                    error.visibility = android.view.View.GONE
                    onStop(sessionId) { ok ->
                        if (ok) {
                            dialog.setOnDismissListener(null)
                            dialog.dismiss()
                        } else {
                            buttons.forEach { it.isEnabled = true }
                            stop.text = "Arrêter"
                            error.text = "Impossible d’arrêter cette lecture. Réessayez."
                            error.visibility = android.view.View.VISIBLE
                        }
                    }
                }
                buttons += stop
                row.addView(stop)
            }
            list.addView(row)
        }
        list.addView(error)
        dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Trop d’écrans en même temps")
            .setMessage(limit?.text ?: "Tous les écrans de votre abonnement sont déjà utilisés. Arrêtez une autre lecture pour regarder ici.")
            .setView(list)
            .setNegativeButton("Annuler") { _, _ -> }
            .setOnDismissListener { onCancel() }
            .show()
        return dialog
    }
}
