package org.jellyfin.mobile.nflix.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.family.FamilyException
import org.jellyfin.mobile.nflix.family.TraktInfo
import org.jellyfin.mobile.nflix.family.TraktRepository
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Nflix

/** Pure: the status line shown under « Trakt » (unit-tested). */
internal fun traktSubtitle(info: TraktInfo?): String = when {
    info == null -> "Chargement…"
    !info.configured -> "Pas encore activé sur ce serveur."
    info.pending != null -> "Entrez le code sur trakt.tv/activate."
    info.linked -> buildString {
        append("Relié à ").append(info.username?.takeIf { it.isNotBlank() } ?: "Trakt")
        if (info.syncedCount > 0) append(" · ").append(info.syncedCount).append(if (info.syncedCount == 1) " titre envoyé" else " titres envoyés")
    }
    else -> "Envoie automatiquement ce que vous regardez sur Trakt (téléphone, TV et web)."
}

/** Settings card: link this account to Trakt with a code (device sign-in), see the sync, unlink. */
@Composable
internal fun TraktSection() {
    val deps = LocalDeps.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val repo = remember(deps) { TraktRepository(deps.api) }
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<TraktInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun run(block: suspend () -> TraktInfo) {
        busy = true
        error = null
        scope.launch {
            try {
                info = block()
            } catch (e: FamilyException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        info = runCatching { repo.status() }.getOrElse { error = (it as? FamilyException)?.message ?: "Trakt indisponible."; TraktInfo() }
    }
    // While a code is shown, ask the server every few seconds whether it was approved.
    val pending = info?.pending
    LaunchedEffect(pending?.userCode) {
        if (pending == null) return@LaunchedEffect
        while (true) {
            delay(pending.interval.coerceIn(2, 30) * 1000L)
            val next = try {
                repo.poll()
            } catch (e: FamilyException) {
                // Only an expired / refused code ends the wait; a network blip keeps polling.
                if (e.code == 409 || e.code == 401 || e.code == 403) {
                    error = e.message
                    info = info?.copy(pending = null)
                    break
                }
                continue
            }
            info = next
            if (next.pending == null) break
        }
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(Icons.Rounded.Sync, SettingTints.Coral)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Trakt", fontWeight = FontWeight.SemiBold, color = Nflix.Text)
                Text(traktSubtitle(info), fontSize = 12.sp, color = Nflix.Muted, lineHeight = 17.sp)
            }
            if (busy) CircularProgressIndicator(Modifier.padding(4.dp), color = Nflix.Red, strokeWidth = 2.dp)
        }
        val current = info
        if (current?.pending != null) {
            val code = current.pending.userCode
            Text(code, fontFamily = FontFamily.Monospace, fontSize = 30.sp, fontWeight = FontWeight.Black, color = Nflix.Text, letterSpacing = 4.sp)
            Text("Ouvrez trakt.tv/activate, connectez-vous et entrez ce code. Cette page se met à jour toute seule.", fontSize = 12.sp, color = Nflix.Muted, lineHeight = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(current.pending.verificationUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red),
                ) { Text("Copier et ouvrir Trakt") }
                OutlinedButton(onClick = { run { repo.unlink() } }) { Text("Annuler") }
            }
        } else if (current?.configured == true) {
            if (current.linked) {
                current.lastError?.let { Text(it, fontSize = 12.sp, color = Nflix.Red) }
                OutlinedButton(onClick = { run { repo.unlink() } }, enabled = !busy) { Text("Délier Trakt") }
            } else {
                Button(onClick = { run { repo.link() } }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Nflix.Red)) { Text("Relier mon compte Trakt") }
            }
        }
        error?.let { Text(it, fontSize = 12.sp, color = Nflix.Red) }
    }
}
