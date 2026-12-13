package it.mattiamerlo.teslanav

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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

        // Intestazione
        val head = hbox()
        val titles = vbox()
        titles.addView(label("Tesla Nav", 30f, true).apply { setPadding(0, 0, 0, 0) })
        haInfo = sub("")
        titles.addView(haInfo)
        head.addView(titles, weight())
        head.addView(label("⚙", 24f, color = Pal.SUB).apply {
            setPadding(dp(12), dp(8), dp(4), dp(8))
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        })
        root.addView(head)

        // Viaggio
        root.addView(primaryButton("🧭  Viaggio in corso") { startActivity(TripActivity.statusIntent(this)) })

        // Preferiti
        val favHead = hbox()
        favHead.addView(section("Preferiti"), weight())
        favHead.addView(label("⟳ Sincronizza", 13f, true, Pal.ACCENT).apply {
            setPadding(dp(8), dp(20), dp(4), dp(8))
            setOnClickListener { syncNow() }
        })
        root.addView(favHead)
        syncInfo = sub("", 12f).apply { setPadding(dp(4), 0, 0, dp(6)) }
        root.addView(syncInfo)
        list = vbox()
        root.addView(list)

        root.addView(button("＋  Aggiungi preferito") { editDialog(null, -1) })
        root.addView(ghostButton("🗺️  Nuova destinazione da Google Maps") { openMaps() })
        root.addView(
            sub(
                "Tocca un preferito per inviarlo all'auto, tienilo premuto per modificarlo. " +
                    "Da Google Maps: Condividi → Tesla Nav. Il widget mostra i primi 6.",
                12f
            ).apply { setPadding(dp(4), dp(12), dp(4), 0) }
        )
        setContentView(page(root))
    }

    override fun onResume() {
        super.onResume()
        haInfo.text = if (Store.haConfigured(this)) "Home Assistant collegato" else "Home Assistant non configurato"
        haInfo.setTextColor(if (Store.haConfigured(this)) Pal.OK else Pal.WARN)
        render()
        NavWidget.updateAll(this)
        syncNow()
    }

    private fun syncNow() {
        if (!Sync.enabled(this)) {
            syncInfo.text = "Salvati solo sul telefono (lista HA non impostata)"
            thread {
                val fixed = try { Dest.fixFavorites(this) } catch (_: Exception) { 0 }
                if (fixed > 0) runOnUiThread { render() }
            }
            return
        }
        Sync.schedule(this)
        syncInfo.text = "Sincronizzazione…"
        thread {
            val msg = try {
                Sync.sync(this)
            } catch (e: Exception) {
                "⚠ Sincronizzazione non riuscita (${e.message}). Uso la copia sul telefono."
            }
            val fixed = try { Dest.fixFavorites(this) } catch (_: Exception) { 0 }
            val fullMsg = if (fixed > 0) "$msg\nConvertiti $fixed link in indirizzi ✓" else msg
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                syncInfo.text = fullMsg
                render()
            }
        }
    }

    private fun render() {
        list.removeAllViews()
        val favs = Store.favorites(this)
        if (favs.isEmpty()) {
            list.addView(card().apply {
                addView(label("Nessun preferito", 16f, true))
                addView(sub("Aggiungine uno a mano o condividilo da Google Maps."))
            })
            return
        }
        favs.forEachIndexed { i, f ->
            val look = Icons.look(f.name)
            val c = card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                background = ripple(rounded(Pal.CARD, 18), 18)
                isClickable = true
                setOnClickListener { startActivity(TripActivity.sendIntent(this@MainActivity, f)) }
                setOnLongClickListener { menu(i); true }
            }
            c.addView(iconBadge(look))
            val texts = vbox()
            texts.addView(label(look.label, 17f, true).apply { setPadding(0, 0, 0, 0) }.oneLine())
            texts.addView(sub(shortDest(f.destination)).apply { setPadding(0, dp(2), 0, 0) }.oneLine())
            c.addView(texts, weight())
            c.addView(label("›", 26f, color = Pal.SUB).apply { setPadding(dp(8), 0, 0, 0) })
            list.addView(c)
        }
    }

    private fun shortDest(d: String): String =
        d.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("http") }
            .joinToString(" · ").ifBlank { d }

    private fun menu(i: Int) {
        val favs = Store.favorites(this)
        if (i !in favs.indices) return
        val items = arrayOf("✎  Modifica", "↑  Sposta su", "↓  Sposta giù", "✕  Elimina")
        AlertDialog.Builder(this)
            .setTitle(Icons.look(favs[i].name).label)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> editDialog(favs[i], i)
                    1 -> move(i, -1)
                    2 -> move(i, 1)
                    3 -> delete(i)
                }
            }
            .show()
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
            .setMessage("Eliminare \"${Icons.look(favs[i].name).label}\"?")
            .setPositiveButton("Elimina") { _, _ ->
                favs.removeAt(i)
                Store.saveFavorites(this, favs)
                render()
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun editDialog(f: Favorite?, index: Int) {
        val (icon, labelText) = Icons.split(f?.name.orEmpty())
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val nameE = input("Nome (es. Casa, Lavoro)", labelText)
        val picker = IconPicker(this, icon)
        val destE = input("Indirizzo o link Google Maps", f?.destination.orEmpty(), singleLine = false)
        box.addView(nameE)
        box.addView(sub("Icona", 12f))
        box.addView(picker.view)
        box.addView(destE)
        AlertDialog.Builder(this)
            .setTitle(if (f == null) "Nuovo preferito" else "Modifica preferito")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                val n = nameE.text.toString().trim()
                val d = destE.text.toString().trim()
                if (n.isNotEmpty() && d.isNotEmpty()) {
                    val fav = Favorite(Icons.compose(picker.selected, n), d)
                    val favs = Store.favorites(this)
                    if (index in favs.indices) favs[index] = fav else favs.add(fav)
                    Store.saveFavorites(this, favs)
                    render()
                    if (Dest.hasLink(d)) thread {
                        Dest.fixFavorites(this)
                        runOnUiThread { render() }
                    }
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
