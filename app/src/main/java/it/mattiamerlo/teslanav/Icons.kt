package it.mattiamerlo.teslanav

/** Aspetto di un preferito: icona, nome senza icona, colore della casella. */
data class Look(val icon: String, val label: String, val color: Int, val tile: Int)

/**
 * L'icona fa parte del nome (es. "🏠 Casa"), così viaggia anche nella lista di Home Assistant.
 * Se il nome non ha un'icona, la scelgo in base alle parole che contiene.
 */
object Icons {
    private class Cat(val emoji: String, val color: Long, val tile: Int, val words: List<String>)

    private val CATS = listOf(
        Cat("🏠", 0xFF2E8B62, R.drawable.tile_home, listOf("casa", "home")),
        Cat("💼", 0xFF3D63B8, R.drawable.tile_work, listOf("lavoro", "ufficio", "work", "office", "azienda", "stabilimento")),
        Cat("🏋️", 0xFFD0622E, R.drawable.tile_gym, listOf("palestra", "gym", "fit", "sport", "piscina", "crossfit", "tennis", "padel", "calcio")),
        Cat("🛒", 0xFFB63A63, R.drawable.tile_shop, listOf("esselunga", "supermercato", "conad", "coop", "lidl", "eurospin", "carrefour", "iper", "spesa", "mercato", "pam", "aldi", "despar", "famila", "tigros", "md ")),
        Cat("🍽️", 0xFFB98A1E, R.drawable.tile_food, listOf("ristorante", "pizzeria", "trattoria", "osteria", "sushi", "bar ", "caff", "pub", "agriturismo", "gelateria", "pasticceria")),
        Cat("🏥", 0xFFC2403A, R.drawable.tile_health, listOf("ospedale", "medico", "clinica", "farmacia", "dentista", "poliambulatorio", "veterinario")),
        Cat("🏫", 0xFF7A5BC7, R.drawable.tile_school, listOf("scuola", "asilo", "università", "universita", "nido", "liceo")),
        Cat("✈️", 0xFF2A8FB5, R.drawable.tile_travel, listOf("aeroporto", "stazione", "airport", "treno", "porto")),
        Cat("👪", 0xFFB0527F, R.drawable.tile_family, listOf("mamma", "papà", "papa", "nonni", "nonna", "nonno", "suoceri", "genitori", "zio", "zia", "fratello", "sorella")),
        Cat("🌳", 0xFF3E9A7E, R.drawable.tile_nature, listOf("parco", "lago", "montagna", "mare", "spiaggia", "bosco")),
        Cat("⚡", 0xFFC9A21A, R.drawable.tile_charge, listOf("supercharger", "ricarica", "colonnina", "charger")),
    )
    private val DEFAULT = Cat("📍", 0xFF4A5A70, R.drawable.tile_default, emptyList())

    /** Icone proposte nel selettore. */
    val CHOICES: List<String> = CATS.map { it.emoji } + listOf("⭐", "❤️", "⛪", "🎵", "🐶", "🚗", "🏖️", "⛰️", "🎓", "🏦", "📍")

    /** Separa un'eventuale icona iniziale dal nome. */
    fun split(name: String): Pair<String?, String> {
        val t = name.trim()
        val sp = t.indexOf(' ')
        if (sp > 0) {
            val first = t.substring(0, sp)
            if (first.none { it.isLetterOrDigit() }) return first to t.substring(sp + 1).trim()
        }
        if (t.isNotEmpty() && t.none { it.isLetterOrDigit() }) return t to ""
        return null to t
    }

    fun compose(icon: String?, label: String): String =
        if (icon.isNullOrBlank()) label.trim() else "$icon ${label.trim()}"

    /** Icona scelta in automatico dal nome (per il selettore "Auto"). */
    fun autoIcon(label: String): String = guess(label).emoji

    private fun guess(label: String): Cat {
        val l = " ${label.lowercase()} "
        return CATS.firstOrNull { c -> c.words.any { l.contains(it) } } ?: DEFAULT
    }

    fun look(name: String): Look {
        val (icon, label) = split(name)
        val cat = if (icon != null) CATS.firstOrNull { it.emoji == icon } ?: guess(label) else guess(label)
        return Look(icon ?: cat.emoji, label.ifBlank { name }, cat.color.toInt(), cat.tile)
    }
}
