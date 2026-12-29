package org.jellyfin.mobile.nflix.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import org.jellyfin.mobile.nflix.ui.Nflix

enum class MiraPlan(val label: String, val color: Color) {
    NONE("", Color.Transparent),
    STANDARD("Standard", Nflix.Info),
    PRO("Pro", Nflix.Red),
    DIEU("Dieu", Nflix.Warning);

    companion object {
        fun fromGroups(groups: Set<String>): MiraPlan {
            val normalized = groups.map { it.lowercase().filterNot(Char::isWhitespace) }.toSet()
            return when {
                "plan_dieu" in normalized -> DIEU
                "plan_pro" in normalized -> PRO
                "plan_standard" in normalized -> STANDARD
                else -> NONE
            }
        }
    }
}
