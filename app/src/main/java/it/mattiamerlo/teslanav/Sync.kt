package it.mattiamerlo.teslanav

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Sincronizza i preferiti con una lista to-do di Home Assistant.
 * Ogni elemento: titolo = nome, descrizione = indirizzo/link (se vuota si usa il titolo).
 * HA è la fonte principale; le modifiche fatte nell'app vengono riscritte su HA.
 */
object Sync {
    const val ACTION_SYNC = "it.mattiamerlo.teslanav.SYNC"

    private data class Remote(val favs: List<Favorite>, val uids: List<String>)

    /** Tutte le operazioni sulla lista di HA passano da qui, una alla volta. */
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor()

    /** Chiede di riscrivere la lista di HA con i preferiti attuali (in background, in coda). */
    fun requestPush(c: Context) {
        if (!enabled(c)) return
        val app = c.applicationContext
        Store.setPushPending(app, true)
        executor.execute {
            try {
                synchronized(lock) {
                    if (Store.pushPending(app)) {
                        push(app, Store.favorites(app)) // legge i preferiti aggiornati al momento
                        Store.setPushPending(app, false)
                    }
                }
            } catch (_: Exception) {
                // resta in sospeso: riprovo alla prossima sincronizzazione
            }
        }
    }

    fun todoId(c: Context): String = Store.get(c, Store.K_TODO)

    fun enabled(c: Context): Boolean = Store.haConfigured(c) && todoId(c).isNotBlank()

    private fun fetch(c: Context): Remote {
        val id = todoId(c)
        if (Store.client(c).state(id) == null) {
            throw HaException(404, "la lista '$id' non esiste in Home Assistant: controlla il nome in Impostazioni (Rileva automaticamente)")
        }
        val body = JSONObject().put("entity_id", id).toString()
        val resp = Store.client(c).request("POST", "/api/services/todo/get_items?return_response", body, 20000)
        val o = JSONObject(resp)
        val sr = o.optJSONObject("service_response") ?: o
        val items = sr.optJSONObject(id)?.optJSONArray("items") ?: JSONArray()
        val favs = ArrayList<Favorite>()
        val uids = ArrayList<String>()
        for (i in 0 until items.length()) {
            val it = items.getJSONObject(i)
            val name = it.optString("summary").trim()
            if (name.isEmpty()) continue
            val desc = it.optString("description").trim().takeIf { d -> d.isNotEmpty() && d != "null" }
            favs.add(Favorite(name, desc ?: name))
            it.optString("uid").takeIf { u -> u.isNotEmpty() }?.let { u -> uids.add(u) }
        }
        return Remote(favs, uids)
    }

    /** Riscrive la lista di HA con i preferiti locali, nello stesso ordine. Da chiamare dentro il lock. */
    private fun push(c: Context, list: List<Favorite>) {
        val id = todoId(c)
        val ha = Store.client(c)
        // Svuota la lista (ricontrolla: se resta qualcosa, lo toglie di nuovo)
        repeat(3) {
            val uids = fetch(c).uids
            if (uids.isEmpty()) return@repeat
            ha.callService("todo.remove_item", JSONObject().put("entity_id", id).put("item", JSONArray(uids)), 60000)
        }
        if (fetch(c).uids.isNotEmpty()) throw HaException(0, "non riesco a svuotare la lista di HA")
        Store.dedupe(list).forEach {
            ha.callService(
                "todo.add_item",
                JSONObject().put("entity_id", id).put("item", it.name).put("description", it.destination),
                20000
            )
        }
    }

    /** Da chiamare fuori dal thread UI. Restituisce un messaggio per l'utente. */
    fun sync(c: Context): String {
        return syncLocked(c)
    }

    private fun syncLocked(c: Context): String = synchronized(lock) { syncInner(c) }

    private fun syncInner(c: Context): String {
        if (!enabled(c)) return ""
        val local = Store.favorites(c)
        if (Store.pushPending(c)) {
            push(c, local)
            Store.setPushPending(c, false)
            return "Preferiti salvati su Home Assistant ✓"
        }
        val remote = fetch(c)
        if (remote.favs.isEmpty() && local.isNotEmpty()) {
            push(c, local)
            return "Lista di HA vuota: ho caricato lì i tuoi ${local.size} preferiti ✓"
        }
        val clean = Store.dedupe(remote.favs)
        Store.saveFavoritesLocal(c, clean)
        if (clean.size < remote.favs.size) {
            push(c, clean)
            return "Rimossi ${remote.favs.size - clean.size} doppioni ✓ (${clean.size} preferiti)"
        }
        return "Preferiti sincronizzati con Home Assistant ✓ (${clean.size})"
    }

    /** Sincronizzazione periodica (circa ogni ora) per tenere aggiornato il widget. */
    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            c, 0,
            Intent(c, NavWidget::class.java).setAction(ACTION_SYNC),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_HOUR,
            pi
        )
    }
}
