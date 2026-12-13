package it.mattiamerlo.teslanav

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * Invia una destinazione (da widget, app o condivisione da Google Maps)
 * e mostra i dati del viaggio letti da Home Assistant.
 */
class TripActivity : Activity() {

    companion object {
        const val TESLA_PKG = "com.teslamotors.tesla"
        private const val EX_MODE = "mode"
        private const val EX_NAME = "name"
        private const val EX_DEST = "dest"
        private const val WAIT_ROUTE_MS = 4 * 60 * 1000L

        fun sendIntent(c: Context, f: Favorite): Intent =
            Intent(c, TripActivity::class.java)
                .putExtra(EX_MODE, "send")
                .putExtra(EX_NAME, f.name)
                .putExtra(EX_DEST, f.destination)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        fun statusIntent(c: Context): Intent =
            Intent(c, TripActivity::class.java)
                .putExtra(EX_MODE, "status")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var titleV: TextView
    private lateinit var destV: TextView
    private lateinit var statusV: TextView
    private lateinit var actions: LinearLayout
    private val values = HashMap<String, TextView>()

    private var currentName = ""
    private var polling = false
    private var resumed = false
    private var pollStart = 0L
    private val pollRunnable = Runnable { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (polling) schedule(0)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        handler.removeCallbacks(pollRunnable)
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = vbox()
        titleV = label("", 24f, true)
        destV = label("", 13f).apply { maxLines = 3 }
        statusV = label("", 15f)
        root.addView(titleV)
        root.addView(destV)
        root.addView(statusV)

        actions = vbox()
        root.addView(actions)

        val grid = vbox().apply { setPadding(0, dp(12), 0, dp(12)) }
        grid.addView(row(cell("eta", "Arrivo"), cell("dur", "Durata")))
        grid.addView(row(cell("traffic", "Traffico"), cell("dist", "Distanza")))
        grid.addView(row(cell("energy", "Batteria all'arrivo"), cell("batt", "Batteria ora")))
        root.addView(grid)

        val bottom = hbox()
        bottom.addView(button("Aggiorna") { startPolling(0) }, weight())
        bottom.addView(button("Chiudi") { finish() }, weight())
        root.addView(bottom)

        setContentView(page(root))
    }

    private fun row(a: LinearLayout, b: LinearLayout): LinearLayout = hbox().apply {
        addView(a, weight())
        addView(b, weight())
    }

    private fun cell(key: String, title: String): LinearLayout = vbox().apply {
        setPadding(0, dp(8), dp(8), dp(8))
        addView(label(title, 12f).apply { alpha = 0.7f })
        val v = label("—", 22f, true)
        values[key] = v
        addView(v)
    }

    private fun setValue(key: String, text: String) {
        values[key]?.text = text
    }

    // ---------- Flusso ----------

    private fun handle(i: Intent) {
        actions.removeAllViews()
        when {
            i.action == Intent.ACTION_SEND -> {
                val text = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
                showShare(text, i.getStringExtra(Intent.EXTRA_SUBJECT))
            }
            i.getStringExtra(EX_MODE) == "send" -> {
                val name = i.getStringExtra(EX_NAME).orEmpty()
                val dest = i.getStringExtra(EX_DEST).orEmpty()
                destV.text = dest
                send(dest, name)
            }
            else -> {
                titleV.text = "Viaggio"
                destV.text = ""
                currentName = Store.summary(this).removePrefix("→ ").substringBefore(" ·")
                startPolling(0)
            }
        }
    }

    private fun showShare(text: String, subject: String?) {
        titleV.text = "Nuova destinazione"
        destV.text = text
        if (text.isBlank()) {
            statusV.text = "Non è arrivato nessun indirizzo."
            return
        }
        val guess = subject?.takeIf { it.isNotBlank() }
            ?: text.lines().map { it.trim() }.firstOrNull { it.isNotBlank() && !it.startsWith("http") }
            ?: "Nuova destinazione"
        statusV.text = "Nome per i preferiti:"
        val nameEdit = EditText(this).apply {
            setText(guess)
            setSingleLine()
        }
        fun name() = nameEdit.text.toString().trim().ifBlank { guess }

        actions.addView(nameEdit)
        actions.addView(button("Invia all'auto") {
            val n = name(); actions.removeAllViews(); send(text, n)
        })
        actions.addView(button("Invia e salva nei preferiti") {
            val n = name()
            Store.addFavorite(this, Favorite(n, text))
            actions.removeAllViews()
            send(text, n)
        })
        actions.addView(button("Salva soltanto") {
            Store.addFavorite(this, Favorite(name(), text))
            Toast.makeText(this, "Salvato nei preferiti", Toast.LENGTH_SHORT).show()
            finish()
        })
    }

    private fun send(dest: String, name: String) {
        currentName = name
        titleV.text = name
        clearRoute()
        if (!Store.haConfigured(this)) {
            statusV.text = "Home Assistant non configurato: uso l'app Tesla…"
            fallbackTesla(dest)
            return
        }
        statusV.text = "Invio tramite Home Assistant…\n(se l'auto dorme può servire mezzo minuto)"
        val ha = Store.client(this)
        val data = JSONObject()
            .put("device_id", Store.get(this, Store.K_DEVICE))
            .put("destination", dest)
        thread {
            try {
                ha.callService(Store.service(this), data)
                runOnUiThread {
                    statusV.text = "✓ Destinazione inviata. L'auto sta calcolando il percorso…"
                    Store.setSummary(this, "→ $name · calcolo percorso…")
                    startPolling(15000)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusV.text = "Home Assistant non ha risposto (${e.message}).\nProvo con l'app Tesla…"
                    fallbackTesla(dest)
                }
            }
        }
    }

    /** Apre prima l'app Tesla (così rinnova la sessione), poi le condivide l'indirizzo. */
    private fun fallbackTesla(dest: String) {
        val launch = packageManager.getLaunchIntentForPackage(TESLA_PKG)
        if (launch == null) {
            statusV.append("\nApp Tesla non trovata sul telefono.")
            return
        }
        startActivity(launch)
        handler.postDelayed({
            val share = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, dest)
                .setPackage(TESLA_PKG)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(share)
                statusV.append("\nInviato all'app Tesla.")
                Store.setSummary(this, "→ $currentName · inviato con l'app Tesla")
            } catch (e: Exception) {
                statusV.append("\nCondivisione non riuscita: ${e.message}")
            }
        }, 4000)
    }

    // ---------- Dati del viaggio ----------

    private fun startPolling(delayMs: Long) {
        polling = true
        pollStart = System.currentTimeMillis()
        schedule(delayMs)
    }

    private fun schedule(delayMs: Long) {
        handler.removeCallbacks(pollRunnable)
        handler.postDelayed(pollRunnable, delayMs)
    }

    private fun refresh() {
        if (!Store.haConfigured(this) || Store.get(this, Store.K_ETA).isBlank()) {
            statusV.text = "Per vedere arrivo, traffico e batteria configura le entità nelle Impostazioni."
            polling = false
            return
        }
        val ha = Store.client(this)
        val ids = Store.TRIP_KEYS.map { Store.get(this, it) }.filter { it.isNotBlank() }
        thread {
            // Chiede all'integrazione di rileggere subito i dati dall'auto
            try {
                ha.callService("homeassistant.update_entity", JSONObject().put("entity_id", JSONArray(ids)), 30000)
            } catch (_: Exception) {
            }
            var err: String? = null
            val trip = try {
                TripReader.read(this, ha)
            } catch (e: Exception) {
                err = e.message
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val next = render(trip, err)
                if (polling && resumed && next > 0) schedule(next)
            }
        }
    }

    private fun clearRoute() {
        listOf("eta", "dur", "traffic", "dist", "energy").forEach { setValue(it, "—") }
    }

    /** Aggiorna la schermata; restituisce fra quanti ms rileggere (0 = stop). */
    private fun render(t: Trip?, err: String?): Long {
        val now = Fmt.time(System.currentTimeMillis())
        if (t == null) {
            statusV.text = "Errore nella lettura da Home Assistant: $err"
            return 60000
        }
        setValue("batt", Fmt.pct(t.batteryPct))
        if (t.active) {
            val eta = t.etaMillis?.let { Fmt.time(it) } ?: "—"
            setValue("eta", eta)
            setValue("dur", Fmt.duration(t.minutes ?: 0.0))
            setValue("traffic", Fmt.traffic(t.trafficMin))
            setValue("dist", Fmt.distance(t.distance, t.distUnit))
            setValue("energy", Fmt.pct(t.energyPct))
            if (t.destination != null && currentName.isBlank()) currentName = t.destination
            if (titleV.text.toString() == "Viaggio" && currentName.isNotBlank()) titleV.text = currentName
            statusV.text = "Percorso attivo · aggiornato alle $now"
            val energy = t.energyPct?.let { " · 🔋 ${Fmt.pct(it)}" } ?: ""
            Store.setSummary(this, "→ ${currentName.ifBlank { "Viaggio" }} · arrivo $eta$energy (agg. $now)")
            return 60000
        }
        clearRoute()
        return if (System.currentTimeMillis() - pollStart < WAIT_ROUTE_MS) {
            statusV.text = "In attesa che l'auto calcoli il percorso… (controllato alle $now)"
            20000
        } else {
            statusV.text = "Nessun percorso attivo sull'auto."
            polling = false
            Store.setSummary(this, "")
            0
        }
    }
}
