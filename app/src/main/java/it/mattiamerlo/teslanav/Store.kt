package it.mattiamerlo.teslanav

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

data class Favorite(val name: String, val destination: String)

/** Impostazioni e preferiti, salvati nelle SharedPreferences. */
object Store {
    const val K_URL = "ha_url"
    const val K_TOKEN = "ha_token"
    const val K_SERVICE = "service"
    const val K_DEVICE = "device_id"
    const val K_ETA = "e_eta"
    const val K_DIST = "e_dist"
    const val K_ENERGY = "e_energy"
    const val K_TRAFFIC = "e_traffic"
    const val K_BATT = "e_batt"
    const val K_DEST = "e_dest"
    const val K_TODO = "todo_entity"

    val TRIP_KEYS = listOf(K_ETA, K_DIST, K_ENERGY, K_TRAFFIC, K_BATT, K_DEST)

    const val DEFAULT_SERVICE = "tesla_fleet.navigate_to_destination"

    private fun p(c: Context) = c.getSharedPreferences("teslanav", Context.MODE_PRIVATE)

    fun get(c: Context, k: String, def: String = ""): String = p(c).getString(k, def) ?: def

    fun set(c: Context, k: String, v: String) {
        p(c).edit().putString(k, v.trim()).apply()
    }

    fun service(c: Context): String = get(c, K_SERVICE, DEFAULT_SERVICE).ifBlank { DEFAULT_SERVICE }

    fun haConfigured(c: Context): Boolean =
        get(c, K_URL).isNotBlank() && get(c, K_TOKEN).isNotBlank()

    fun client(c: Context) = HaClient(get(c, K_URL), get(c, K_TOKEN))

    fun favorites(c: Context): MutableList<Favorite> {
        val arr = try {
            JSONArray(get(c, "favorites", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        return MutableList(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Favorite(o.optString("name"), o.optString("dest"))
        }
    }

    /** Salva solo sul telefono (usato quando i dati arrivano da HA). */
    fun saveFavoritesLocal(c: Context, list: List<Favorite>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("name", it.name).put("dest", it.destination)) }
        p(c).edit().putString("favorites", arr.toString()).apply()
        NavWidget.updateAll(c)
    }

    /** Salva sul telefono e, se la lista di HA è configurata, la aggiorna in background. */
    fun saveFavorites(c: Context, list: List<Favorite>) {
        saveFavoritesLocal(c, list)
        if (!Sync.enabled(c)) return
        setPushPending(c, true)
        val app = c.applicationContext
        val copy = list.toList()
        thread {
            try {
                Sync.push(app, copy)
                setPushPending(app, false)
            } catch (_: Exception) {
                // resta "in sospeso": verrà riprovato alla prossima sincronizzazione
            }
        }
    }

    fun pushPending(c: Context): Boolean = p(c).getBoolean("todo_pending", false)

    fun setPushPending(c: Context, v: Boolean) {
        p(c).edit().putBoolean("todo_pending", v).apply()
    }

    fun addFavorite(c: Context, f: Favorite) {
        val list = favorites(c)
        list.removeAll { it.name == f.name }
        list.add(f)
        saveFavorites(c, list)
    }

    /** Sostituisce un link con l'indirizzo ricavato, nei preferiti che lo usano. */
    fun replaceDestination(c: Context, old: String, new: String) {
        val list = favorites(c)
        var changed = false
        val updated = list.map { if (it.destination == old) { changed = true; it.copy(destination = new) } else it }
        if (changed) saveFavorites(c, updated)
    }

    fun summary(c: Context): String = get(c, "summary")

    fun setSummary(c: Context, s: String) {
        p(c).edit().putString("summary", s).apply()
        NavWidget.updateAll(c)
    }
}
