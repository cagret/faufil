package org.faufil.data

import android.net.Uri
import org.faufil.classify.Classifier

/** Les modèles repérés en ligne. Faufil ne charge jamais ces pages : il ouvre l'app ou le navigateur. */
object Links {
    private val URL = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

    /** Paramètres qui ne servent qu'à savoir qui a partagé le lien. */
    private val TRACKERS = Regex("igsh|igshid|img_index|fbclid|gclid|sender|sent|sfo|invite_code|utm_.*")

    /** Première adresse web d'un texte partagé, sans ses mouchards ; null s'il n'y en a pas. */
    fun find(text: String): String? {
        val found = URL.find(text)?.value?.trimEnd('.', ',', ';', ')', '»', '!', '?') ?: return null
        val uri = Uri.parse(found)
        if (uri.host.isNullOrEmpty()) return null
        if (uri.queryParameterNames.none(TRACKERS::matches)) return found
        val clean = uri.buildUpon().clearQuery()
        for (k in uri.queryParameterNames) if (!TRACKERS.matches(k)) uri.getQueryParameters(k).forEach { clean.appendQueryParameter(k, it) }
        return clean.build().toString()
    }

    fun site(url: String): String {
        val host = Uri.parse(url).host.orEmpty().lowercase().removePrefix("www.")
        return when {
            host == "instagram.com" || host.endsWith(".instagram.com") -> "Instagram"
            host == "pin.it" || Regex("(.+\\.)?pinterest\\.[a-z.]{2,6}").matches(host) -> "Pinterest"
            else -> host
        }
    }

    /** Ce qui suit le nom du site, pour distinguer deux liens. */
    fun path(url: String): String = Uri.parse(url).run { path.orEmpty().trim('/').ifEmpty { host.orEmpty() } }

    fun pinterest(p: Pattern): String =
        Uri.parse("https://www.pinterest.com/search/pins/").buildUpon().appendQueryParameter("q", listOfNotNull(p.name, p.brand).joinToString(" ")).toString()

    /** Les couturières étiquettent leurs photos du nom du patron, collé : #robecapucine. */
    fun instagram(p: Pattern): String =
        "https://www.instagram.com/explore/tags/${Uri.encode(Classifier.normalize(p.name).filter(Char::isLetterOrDigit))}/"
}
