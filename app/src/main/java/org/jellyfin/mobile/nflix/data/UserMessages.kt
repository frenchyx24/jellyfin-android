package org.jellyfin.mobile.nflix.data

import kotlinx.serialization.SerializationException
import java.io.IOException

/** What a screen shows when a load fails: French, never a raw network or parser error. */
object UserMessages {
    const val OFFLINE = "Pas de connexion au serveur. Vérifiez votre réseau."
    const val GENERIC = "Erreur de chargement"

    fun of(error: Throwable, fallback: String = GENERIC): String = when (error) {
        is NflixHttpException -> "Le serveur a répondu par une erreur (${error.code})."
        is IOException -> OFFLINE
        is SerializationException -> fallback
        else -> error.message ?: fallback
    }
}
