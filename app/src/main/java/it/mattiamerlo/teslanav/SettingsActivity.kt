package it.mattiamerlo.teslanav

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

class SettingsActivity : Activity() {

    private val fields = LinkedHashMap<String, EditText>()
    private lateinit var result: TextView

    private data class Ent(val id: String, val name: String, val device: String, val state: String) {
        val hay = "$id $name".lowercase()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox()
        root.addView(label("Impostazioni", 28f, true))
        root.addView(section("Home Assistant"))
        field(root, Store.K_URL, "URL (es. https://xxxx.ui.nabu.casa)", InputType.TYPE_TEXT_VARIATION_URI)
        field(root, Store.K_TOKEN, "Token di accesso a lunga durata", InputType.TYPE_TEXT_VARIATION_PASSWORD)
        root.addView(
            label("Il token si crea in HA: Profilo → Sicurezza → Token di accesso a lunga durata → Crea token.", 12f)
                .apply { setTextColor(Pal.SUB); setPadding(dp(4), dp(2), dp(4), dp(4)) }
        )
        field(root, Store.K_SERVICE, "Servizio di navigazione", 0, Store.DEFAULT_SERVICE)

        root.addView(button("Prova connessione") { test() })
        root.addView(button("Rileva automaticamente auto ed entità") { detect() })
        result = label("", 13f).apply { setPadding(dp(4), dp(6), dp(4), dp(6)) }
        root.addView(result)

        root.addView(section("Preferiti in Home Assistant"))
        field(root, Store.K_TODO, "Lista to-do dei preferiti (es. todo.destinazioni_tesla)")
        root.addView(
            label(
                "Crea la lista in HA: Impostazioni → Dispositivi e servizi → Aggiungi integrazione → " +
                    "\"Lista di cose da fare locale\". Ogni elemento è un preferito: titolo = nome, " +
                    "descrizione = indirizzo o link di Google Maps. L'ordine della lista è l'ordine del widget.",
                12f
            ).apply { setTextColor(Pal.SUB); setPadding(dp(4), dp(2), dp(4), dp(4)) }
        )

        root.addView(section("Auto ed entità del viaggio"))
        field(root, Store.K_DEVICE, "ID dispositivo dell'auto")
        field(root, Store.K_ETA, "Tempo/orario di arrivo")
        field(root, Store.K_DIST, "Distanza all'arrivo")
        field(root, Store.K_ENERGY, "Batteria all'arrivo")
        field(root, Store.K_TRAFFIC, "Ritardo per traffico")
        field(root, Store.K_BATT, "Livello batteria attuale")
        field(root, Store.K_DEST, "Destinazione (facoltativa)")
        field(root, Store.K_RANGE, "Autonomia (per stimare la batteria all'arrivo)")

        root.addView(primaryButton("Salva") {
            save()
            Toast.makeText(this, "Salvato", Toast.LENGTH_SHORT).show()
            finish()
        })
        setContentView(page(root))
    }

    private fun field(root: LinearLayout, key: String, title: String, variation: Int = 0, def: String = "") {
        root.addView(sub(title, 12f).apply { setPadding(dp(4), dp(8), 0, 0) })
        val e = input("", Store.get(this@SettingsActivity, key, def)).apply {
            inputType = InputType.TYPE_CLASS_TEXT or variation
        }
        fields[key] = e
        root.addView(e)
    }

    private fun save() {
        fields.forEach { (k, e) -> Store.set(this, k, e.text.toString()) }
    }

    private fun test() {
        save()
        if (!Store.haConfigured(this)) {
            result.text = "Inserisci URL e token."
            return
        }
        result.text = "Verifico…"
        thread {
            val msg = try {
                val base = Store.client(this).ping()
                "✓ Connessione a Home Assistant riuscita ($base)"
            } catch (e: Exception) {
                "✗ Errore: ${e.message}"
            }
            runOnUiThread { result.text = msg }
        }
    }

    private fun detect() {
        save()
        if (!Store.haConfigured(this)) {
            result.text = "Inserisci prima URL e token."
            return
        }
        result.text = "Cerco le entità…"
        val domain = Store.service(this).substringBefore('.')
        val tpl = "{% for e in integration_entities('$domain') %}" +
            "{{ e }}|{{ state_attr(e, 'friendly_name') or '' }}|{{ device_id(e) or '' }}|{{ states(e) }}\n" +
            "{% endfor %}"
        thread {
            try {
                val client = Store.client(this)
                val out = client.template(tpl)
                val ents = out.lines().mapNotNull { line ->
                    val p = line.trim().split("|")
                    if (p.size >= 4 && p[0].contains('.')) Ent(p[0], p[1], p[2], p[3]) else null
                }
                val todos = try {
                    client.template("{{ states.todo | map(attribute='entity_id') | join(',') }}")
                        .split(',').map { it.trim() }.filter { it.startsWith("todo.") }
                } catch (_: Exception) {
                    emptyList()
                }
                runOnUiThread { applyDetection(domain, ents, todos) }
            } catch (e: Exception) {
                runOnUiThread { result.text = "✗ Errore: ${e.message}" }
            }
        }
    }

    private fun applyDetection(domain: String, all: List<Ent>, todos: List<String>) {
        val todoMsg = detectTodo(todos)
        if (all.isEmpty()) {
            result.text = "Nessuna entità trovata per l'integrazione '$domain'.\n$todoMsg"
            return
        }
        val ents = all.filter { it.id.startsWith("sensor.") }
        fun has(e: Ent, vararg words: String) = words.any { e.hay.contains(it) }
        fun arr(e: Ent) = has(e, "arriv")
        fun find(pred: (Ent) -> Boolean) = ents.firstOrNull(pred)

        val dist = find { arr(it) && has(it, "distance", "distanza") }
        val energy = find { arr(it) && has(it, "charge", "carica", "batter", "energ", "soc") }
        val eta = find { arr(it) && it != dist && it != energy }
        val traffic = find { has(it, "traffic") }
        val batt = find {
            !arr(it) && has(it, "battery_level", "battery level", "livello_batteria", "livello batteria",
                "livello_della_batteria", "livello della batteria")
        }
        val dest = find { !arr(it) && has(it, "destination", "destinazione") }
        val range = find { !arr(it) && has(it, "battery_range", "battery range", "autonomia") }
            ?: find { !arr(it) && has(it, "_range", " range") && !has(it, "ideal", "est") }
        val device = batt?.device?.takeIf { it.isNotBlank() }
            ?: eta?.device?.takeIf { it.isNotBlank() }
            ?: ents.firstOrNull { it.device.isNotBlank() }?.device.orEmpty()

        val found = linkedMapOf(
            Store.K_ETA to ("Arrivo" to eta),
            Store.K_DIST to ("Distanza" to dist),
            Store.K_ENERGY to ("Batteria all'arrivo" to energy),
            Store.K_TRAFFIC to ("Traffico" to traffic),
            Store.K_BATT to ("Batteria attuale" to batt),
            Store.K_DEST to ("Destinazione" to dest),
            Store.K_RANGE to ("Autonomia" to range),
        )
        val sb = StringBuilder("Trovate ${all.size} entità di '$domain'.\n")
        if (device.isNotBlank()) {
            fields[Store.K_DEVICE]?.setText(device)
            sb.append("✓ Auto: $device\n")
        } else sb.append("✗ ID dispositivo non trovato\n")
        var missing = false
        found.forEach { (key, pair) ->
            val (title, e) = pair
            if (e != null) {
                fields[key]?.setText(e.id)
                sb.append("✓ $title: ${e.id} (${e.state})\n")
                if (e.state == "unavailable") missing = true
            } else if (key == Store.K_ENERGY && range != null) {
                sb.append("• $title: sensore assente, la stimo dall'autonomia\n")
            } else {
                sb.append("✗ $title: non trovata\n")
                missing = true
            }
        }
        if (missing) {
            sb.append(
                "\nSe manca qualcosa o è 'unavailable', in HA vai su Impostazioni → Dispositivi → la tua Tesla " +
                    "e abilita le entità disattivate, poi ripeti il rilevamento. Puoi anche scriverle a mano."
            )
        }
        sb.append("\n$todoMsg\n")
        sb.append("\nRicorda di premere Salva.")
        result.text = sb.toString()
    }

    private fun detectTodo(todos: List<String>): String {
        val current = fields[Store.K_TODO]?.text?.toString().orEmpty()
        if (current.isNotBlank() && current in todos) return "✓ Lista preferiti: $current"
        if (current.isNotBlank()) fields[Store.K_TODO]?.setText("")
        val pick = todos.firstOrNull { t -> listOf("tesla", "destin", "nav", "preferit").any { t.contains(it) } }
        return if (pick != null) {
            fields[Store.K_TODO]?.setText(pick)
            "✓ Lista preferiti: $pick"
        } else if (todos.isNotEmpty()) {
            "✗ Lista preferiti non riconosciuta. Liste presenti: ${todos.joinToString(", ")}"
        } else {
            "✗ Nessuna lista to-do in HA: creane una per sincronizzare i preferiti."
        }
    }
}
