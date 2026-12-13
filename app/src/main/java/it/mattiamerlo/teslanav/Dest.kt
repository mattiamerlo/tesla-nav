package it.mattiamerlo.teslanav

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * Trasforma il testo condiviso da Google Maps (spesso solo un link maps.app.goo.gl)
 * in un indirizzo leggibile dall'auto, o in coordinate "lat,lon".
 */
object Dest {
    private val URL_RE = Regex("""https?://\S+""")
    private val COORD_3D4D = Regex("""!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)""")
    private val COORD_AT = Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)""")
    private val COORD_Q = Regex("""[?&](?:q|query|ll|destination)=(-?\d+\.\d+)(?:,|%2C)(-?\d+\.\d+)""")

    fun hasLink(text: String): Boolean = URL_RE.containsMatchIn(text)

    /** Converte i preferiti salvati come link in indirizzi. Fuori dal thread UI. Restituisce quanti ne ha cambiati. */
    fun fixFavorites(c: android.content.Context): Int {
        val favs = Store.favorites(c)
        if (favs.none { hasLink(it.destination) }) return 0
        var n = 0
        val updated = favs.map { f ->
            if (!hasLink(f.destination)) return@map f
            val r = resolve(f.destination)
            if (r != f.destination && !hasLink(r)) {
                n++
                f.copy(destination = r)
            } else f
        }
        if (n > 0) Store.saveFavorites(c, updated) // un solo salvataggio
        return n
    }

    /** Da chiamare fuori dal thread UI. Non lancia eccezioni: in caso di problemi restituisce il testo originale. */
    fun resolve(text: String): String {
        val t = text.trim()
        if (!hasLink(t)) return t

        // Righe di testo senza link (nome e indirizzo, se Maps li ha inclusi)
        val lines = t.lines().map { it.replace(URL_RE, "").trim() }.filter { it.isNotEmpty() }
        val addressLike = lines.any { l -> l.any { it.isDigit() } || l.contains(',') }
        if (lines.size >= 2 || (lines.size == 1 && addressLike)) return lines.joinToString(", ")

        val link = URL_RE.find(t)?.value ?: return t
        val full = try { expand(link) } catch (_: Exception) { link }

        val place = placeText(full)
        val coords = coords(full)
        return when {
            place != null && (place.contains(',') || coords == null) -> place
            coords != null -> coords
            lines.isNotEmpty() -> lines.joinToString(", ")
            else -> t
        }
    }

    /** Segue i redirect (link brevi) finché non arriva a un URL di Google Maps. */
    private fun expand(start: String): String {
        var url = start
        repeat(6) {
            if (isFinal(url)) return url
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) TeslaNav")
                val code = conn.responseCode
                val loc = conn.getHeaderField("Location")
                if (code !in 300..399 || loc.isNullOrBlank()) return url
                url = URL(URL(url), loc).toString()
                // Pagina di consenso UE: l'URL vero è nel parametro "continue"
                if (url.contains("consent.google")) {
                    Regex("""[?&]continue=([^&]+)""").find(url)?.let {
                        url = URLDecoder.decode(it.groupValues[1], "UTF-8")
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        return url
    }

    private fun isFinal(url: String): Boolean =
        url.contains("/maps/place/") || url.contains("/maps/search/") ||
            COORD_AT.containsMatchIn(url) || COORD_Q.containsMatchIn(url)

    private fun placeText(url: String): String? {
        val m = Regex("""/maps/(?:place|search)/([^/?#@]+)""").find(url) ?: return null
        return try {
            URLDecoder.decode(m.groupValues[1], "UTF-8").trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun coords(url: String): String? {
        val m = COORD_3D4D.find(url) ?: COORD_Q.find(url) ?: COORD_AT.find(url) ?: return null
        return "${m.groupValues[1]},${m.groupValues[2]}"
    }
}
