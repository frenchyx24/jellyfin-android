package org.jellyfin.mobile.nflix.family

/** Family 1.6: profiles without account have technical Jellyfin names ("nfp.Owner.Name-1a2b"). */
object ProfileNames {
    private val technical = Regex("""^nfp\.[^.]*\.(.+)-[0-9a-f]{4,6}$""", RegexOption.IGNORE_CASE)

    /** The readable name of a user: the profile part of an "nfp." name, the name itself otherwise. */
    fun pretty(userName: String?): String {
        val name = userName.orEmpty()
        return technical.find(name)?.groupValues?.get(1) ?: name
    }
}
