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

        /** Extra per le caselle del widget (unite al PendingIntent modello). */
        fun fillSend(f: Favorite): Intent =
            Intent().putExtra(EX_MODE, "send").putExtra(EX_NAME, f.name).putExtra(EX_DEST, f.destination)

        fun fillMaps(): Intent = Intent().putExtra(EX_MODE, "maps")

        fun statusIntent(c: Context): Intent =
            Intent(c, TripActivity::class.java)
                .putExtra(EX_MODE, "status")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var titleV: TextView
    private lateinit var badgeV: TextView
    private lateinit var diagV: TextView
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

        val head = hbox().apply { setPadding(0, dp(4), 0, dp(8)) }
        badgeV = iconBadge(Icons.look("🧭 Viaggio"), 56)
        head.addView(badgeV)
        val titles = vbox()
        titleV = label("", 24f, true).apply { setPadding(0, 0, 0, 0) }
        destV = sub("", 13f).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        titles.addView(titleV)
        titles.addView(destV)
        head.addView(titles, weight())
        root.addView(head)

        statusV = label("", 15f).apply {
            background = rounded(Pal.CARD2, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = mlp(4, 6)
        }
        root.addView(statusV)

        actions = vbox()
        root.addView(actions)

        root.addView(section("Percorso"))
        root.addView(row(cell("eta", "🕒  Arrivo"), cell("dur", "⏱  Durata")))
        root.addView(row(cell("traffic", "🚦  Traffico"), cell("dist", "📏  Distanza")))
        root.addView(row(cell("energy", "🔋  All'arrivo"), cell("batt", "⚡  Ora")))

        diagV = sub("", 11f).apply { setPadding(dp(4), dp(8), dp(4), 0) }
        root.addView(diagV)

        root.addView(primaryButton("⟳  Aggiorna") { startPolling(0) }.apply { layoutParams = mlp(16, 5) })
        root.addView(button("Chiudi") { finish() })

        setContentView(page(root))
    }

    private fun row(a: LinearLayout, b: LinearLayout): LinearLayout = hbox().apply {
        addView(a, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(0, dp(5), dp(5), dp(5))
        })
        addView(b, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(5), dp(5), 0, dp(5))
        })
    }

    private fun cell(key: String, title: String): LinearLayout = card().apply {
        addView(sub(title, 12f).apply { setPadding(0, 0, 0, dp(4)) })
        val v = label("—", 24f, true).apply { setPadding(0, 0, 0, 0) }
        values[key] = v
        addView(v)
    }

    private fun setValue(key: String, text: String) {
        values[key]?.text = text
    }

    private fun showName(name: String) {
        val look = Icons.look(name)
        titleV.text = look.label
        badgeV.text = look.icon
        (badgeV.background as? android.graphics.drawable.GradientDrawable)?.setColor(look.color)
    }

    // ---------- Flusso ----------

    private fun handle(i: Intent) {
        actions.removeAllViews()
        when {
            i.action == Intent.ACTION_SEND -> {
                val text = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
                showShare(text, i.getStringExtra(Intent.EXTRA_SUBJECT))
            }
            i.getStringExtra(EX_MODE) == "maps" -> {
                try {
                    startActivity(NavWidget.mapsIntent())
                } catch (_: Exception) {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/maps")))
                }
                finish()
            }
            i.getStringExtra(EX_MODE) == "send" -> {
                val name = i.getStringExtra(EX_NAME).orEmpty()
                val dest = i.getStringExtra(EX_DEST).orEmpty()
                destV.text = dest
                send(dest, name)
            }
            else -> {
                showName("🧭 Viaggio")
                destV.text = ""
                currentName = Store.summary(this).removePrefix("→ ").substringBefore(" ·")
                startPolling(0)
            }
        }
    }

    private fun showShare(text: String, subject: String?) {
        showName("📍 Nuova destinazione")
        destV.text = text
        if (text.isBlank()) {
            statusV.text = "Non è arrivato nessun indirizzo."
            return
        }
        val guess = subject?.takeIf { it.isNotBlank() }
            ?: text.lines().map { it.trim() }.firstOrNull { it.isNotBlank() && !it.startsWith("http") }
            ?: "Nuova destinazione"
        statusV.text = "Dai un nome e un'icona, poi scegli cosa fare."
        val nameEdit = input("Nome", guess)
        val picker = IconPicker(this, null)
        val destEdit = input("Indirizzo", text, singleLine = false)
        fun name() = Icons.compose(picker.selected, nameEdit.text.toString().trim().ifBlank { guess })
        fun dest() = destEdit.text.toString().trim().ifBlank { text }

        actions.addView(nameEdit)
        actions.addView(picker.view)
        actions.addView(sub("Indirizzo che verrà salvato e inviato", 12f).apply { setPadding(dp(4), dp(6), 0, 0) })
        actions.addView(destEdit)
        actions.addView(primaryButton("🚗  Invia all'auto") {
            val n = name(); val d = dest(); actions.removeAllViews(); send(d, n)
        })
        actions.addView(button("Invia e salva nei preferiti") {
            val n = name(); val d = dest()
            Store.addFavorite(this, Favorite(n, d))
            actions.removeAllViews()
            send(d, n)
        })
        actions.addView(ghostButton("Salva soltanto") {
            Store.addFavorite(this, Favorite(name(), dest()))
            Toast.makeText(this, "Salvato nei preferiti", Toast.LENGTH_SHORT).show()
            finish()
        })

        // Ricava subito l'indirizzo dal link breve di Google Maps
        if (Dest.hasLink(text)) {
            destEdit.hint = "Ricavo l'indirizzo dal link…"
            thread {
                val r = Dest.resolve(text)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (destEdit.text.toString().trim() == text) destEdit.setText(r)
                    destV.text = if (Dest.hasLink(r)) "Indirizzo non ricavato: controllalo a mano" else ""
                }
            }
        } else {
            destV.text = ""
        }
    }

    /** Se la destinazione è un link di Google Maps, prima ricava l'indirizzo, poi invia. */
    private fun send(dest: String, name: String) {
        currentName = name
        showName(name)
        clearRoute()
        if (!Dest.hasLink(dest)) {
            sendResolved(dest, name)
            return
        }
        statusV.text = "Ricavo l'indirizzo dal link di Google Maps…"
        thread {
            val resolved = Dest.resolve(dest)
            if (resolved != dest) Store.replaceDestination(this, dest, resolved)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                destV.text = resolved
                sendResolved(resolved, name)
            }
        }
    }

    private fun sendResolved(dest: String, name: String) {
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
                // Anche se l'invio è passato dall'app Tesla, leggo il percorso da HA
                if (Store.haConfigured(this) && Store.get(this, Store.K_ETA).isNotBlank()) startPolling(25000)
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
        diagV.text = if (t.active) "" else "Sensori in HA → " + t.raw.joinToString(" · ")
        if (t.active) {
            val eta = t.etaMillis?.let { Fmt.time(it) } ?: "—"
            setValue("eta", eta)
            setValue("dur", Fmt.duration(t.minutes ?: 0.0))
            setValue("traffic", Fmt.traffic(t.trafficMin))
            setValue("dist", Fmt.distance(t.distance, t.distUnit))
            setValue("energy", (if (t.energyEstimated) "≈ " else "") + Fmt.pct(t.energyPct))
            if (t.destination != null && currentName.isBlank()) currentName = t.destination
            if (titleV.text.toString() == "Viaggio" && currentName.isNotBlank()) showName(currentName)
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
