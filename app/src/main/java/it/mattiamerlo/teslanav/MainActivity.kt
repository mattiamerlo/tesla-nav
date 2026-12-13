package it.mattiamerlo.teslanav

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var list: LinearLayout
    private lateinit var haInfo: TextView
    private lateinit var syncInfo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox()
        root.addView(label("Tesla Nav", 26f, true))
        haInfo = label("", 13f)
        root.addView(haInfo)

        root.addView(label("Preferiti", 18f, true).apply { setPadding(0, dp(16), 0, dp(4)) })
        syncInfo = label("", 12f).apply { alpha = 0.7f }
        root.addView(syncInfo)
        list = vbox()
        root.addView(list)
        root.addView(button("⟳ Sincronizza ora") { syncNow() })
        root.addView(button("＋ Aggiungi a mano") { editDialog(null, -1) })
        root.addView(button("Nuova destinazione da Google Maps") { openMaps() })
        root.addView(
            label(
                "Per aggiungere un luogo: in Google Maps aprilo → Condividi → Tesla Nav. " +
                    "Potrai inviarlo all'auto e salvarlo tra i preferiti. Il widget mostra i primi 6.",
                13f
            ).apply { alpha = 0.7f }
        )

        root.addView(label("", 8f))
        root.addView(button("Viaggio in corso") { startActivity(TripActivity.statusIntent(this)) })
        root.addView(button("Impostazioni Home Assistant") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        setContentView(page(root))
    }

    override fun onResume() {
        super.onResume()
        haInfo.text = if (Store.haConfigured(this)) "Home Assistant configurato ✓"
        else "⚠ Configura Home Assistant nelle impostazioni (altrimenti uso l'app Tesla)"
        render()
        NavWidget.updateAll(this)
        syncNow()
    }

    private fun syncNow() {
        if (!Sync.enabled(this)) {
            syncInfo.text = "Preferiti salvati solo sul telefono (lista HA non impostata)."
            return
        }
        Sync.schedule(this)
        syncInfo.text = "Sincronizzazione con Home Assistant…"
        thread {
            val msg = try {
                Sync.sync(this)
            } catch (e: Exception) {
                "⚠ Sincronizzazione non riuscita (${e.message}). Uso la copia sul telefono."
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                syncInfo.text = msg
                render()
            }
        }
    }

    private fun render() {
        list.removeAllViews()
        val favs = Store.favorites(this)
        if (favs.isEmpty()) {
            list.addView(label("Nessun preferito.", 14f).apply { alpha = 0.7f })
            return
        }
        favs.forEachIndexed { i, f ->
            val row = hbox()
            val name = label(f.name, 17f).apply {
                setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { startActivity(TripActivity.sendIntent(this@MainActivity, f)) }
            }
            row.addView(name, weight())
            row.addView(iconButton("↑") { move(i, -1) })
            row.addView(iconButton("↓") { move(i, 1) })
            row.addView(iconButton("✎") { editDialog(f, i) })
            row.addView(iconButton("✕") { delete(i) })
            list.addView(row)
        }
    }

    private fun move(i: Int, d: Int) {
        val favs = Store.favorites(this)
        val j = i + d
        if (j !in favs.indices) return
        val tmp = favs[i]
        favs[i] = favs[j]
        favs[j] = tmp
        Store.saveFavorites(this, favs)
        render()
    }

    private fun delete(i: Int) {
        val favs = Store.favorites(this)
        AlertDialog.Builder(this)
            .setMessage("Eliminare \"${favs[i].name}\"?")
            .setPositiveButton("Elimina") { _, _ ->
                favs.removeAt(i)
                Store.saveFavorites(this, favs)
                render()
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun editDialog(f: Favorite?, index: Int) {
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val nameE = EditText(this).apply {
            hint = "Nome (es. Casa, Lavoro)"
            setSingleLine()
            setText(f?.name.orEmpty())
        }
        val destE = EditText(this).apply {
            hint = "Indirizzo o link Google Maps"
            setText(f?.destination.orEmpty())
        }
        box.addView(nameE)
        box.addView(destE)
        AlertDialog.Builder(this)
            .setTitle(if (f == null) "Nuovo preferito" else "Modifica preferito")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                val n = nameE.text.toString().trim()
                val d = destE.text.toString().trim()
                if (n.isNotEmpty() && d.isNotEmpty()) {
                    val favs = Store.favorites(this)
                    if (index in favs.indices) favs[index] = Favorite(n, d) else favs.add(Favorite(n, d))
                    Store.saveFavorites(this, favs)
                    render()
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun openMaps() {
        try {
            startActivity(NavWidget.mapsIntent())
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps")))
        }
    }
}
