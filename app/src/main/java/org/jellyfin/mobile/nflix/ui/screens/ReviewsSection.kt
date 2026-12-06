package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jellyfin.mobile.nflix.family.ReviewsInfo
import org.jellyfin.mobile.nflix.ui.LocalDeps
import org.jellyfin.mobile.nflix.ui.Nflix
import org.jellyfin.mobile.nflix.ui.ToastKind
import org.jellyfin.mobile.nflix.ui.Toasts

@Composable
fun ReviewsSection(itemId: String) {
    val deps = LocalDeps.current
    val scope = rememberCoroutineScope()
    var reviews by remember(itemId) { mutableStateOf(ReviewsInfo()) }
    var rating by remember(itemId) { mutableIntStateOf(0) }
    var text by remember(itemId) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    suspend fun reload() {
        reviews = deps.social15.reviews(itemId)
        reviews.items.firstOrNull { it.mine }?.let { rating = it.rating; text = it.text }
    }
    LaunchedEffect(itemId) { runCatching { reload() } }

    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Avis entre membres", color = Nflix.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(
            if (reviews.average == null) "Aucun avis" else "★ ${"%.1f".format(reviews.average)} · ${reviews.count} avis",
            color = Nflix.Muted, fontSize = 13.sp,
        )
        reviews.items.forEach { review ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("${review.name} · ${"★".repeat(review.rating.coerceIn(0, 5))} · ${review.createdUtc.take(10)}", color = Nflix.Text, fontWeight = FontWeight.SemiBold)
                if (review.text.isNotBlank()) Text(review.text, color = Nflix.Muted, fontSize = 13.sp)
                if (review.mine) TextButton(onClick = {
                    scope.launch {
                        runCatching { deps.social15.deleteReview(review.id); reload() }
                            .onFailure { Toasts.show(it.message ?: "Suppression impossible.", ToastKind.Warning) }
                    }
                }) { Text("Supprimer mon avis", color = Nflix.Red) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..5).forEach { stars ->
                TextButton(onClick = { rating = stars }) { Text(if (stars <= rating) "★" else "☆", color = Color(0xFFFFC107), fontSize = 22.sp) }
            }
        }
        OutlinedTextField(text, { text = it.take(280) }, modifier = Modifier.fillMaxWidth(), label = { Text("Votre avis") }, supportingText = { Text("${text.length}/280") })
        TextButton(enabled = rating in 1..5 && !busy, onClick = {
            scope.launch {
                busy = true
                runCatching { deps.social15.saveReview(itemId, rating, text); reload() }
                    .onFailure { Toasts.show(it.message ?: "Enregistrement impossible.", ToastKind.Warning) }
                busy = false
            }
        }) { Text("Publier mon avis") }
    }
}
