package it.mattiamerlo.teslanav

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class Trip(
    val etaMillis: Long?,
    val minutes: Double?,
    val trafficMin: Double?,
    val distance: Double?,
    val distUnit: String,
    val energyPct: Double?,
    val batteryPct: Double?,
    val destination: String?,
    /** Stato grezzo dei sensori, per la diagnostica. */
    val raw: List<String> = emptyList(),
) {
    val active: Boolean get() = minutes != null && minutes >= 0
}

object TripReader {
    private val INVALID = setOf("", "unknown", "unavailable", "none")

    fun read(c: Context, ha: HaClient): Trip {
        val raw = ArrayList<String>()
        val names = mapOf(
            Store.K_ETA to "arrivo", Store.K_DIST to "distanza", Store.K_ENERGY to "batt. arrivo",
            Store.K_TRAFFIC to "traffico", Store.K_BATT to "batteria", Store.K_DEST to "destinazione"
        )
        fun st(key: String): JSONObject? {
            val id = Store.get(c, key)
            if (id.isBlank()) {
                raw.add("${names[key]}: non impostata")
                return null
            }
            val o = ha.state(id)
            raw.add("${names[key]}: " + (o?.optString("state") ?: "non trovata ($id)"))
            return o
        }
        fun num(o: JSONObject?): Double? = o?.optString("state")?.toDoubleOrNull()

        val now = System.currentTimeMillis()
        var eta: Long? = null
        var minutes: Double? = null
        val etaState = st(Store.K_ETA)?.optString("state")
        val etaNum = etaState?.toDoubleOrNull()
        if (etaNum != null) {
            // Sensore in minuti
            minutes = etaNum
            eta = now + (etaNum * 60000).toLong()
        } else if (etaState != null && etaState.lowercase() !in INVALID) {
            // Sensore timestamp (orario di arrivo)
            try {
                val e = OffsetDateTime.parse(etaState).toInstant().toEpochMilli()
                eta = e
                minutes = (e - now) / 60000.0
            } catch (_: Exception) {
            }
        }

        val distObj = st(Store.K_DIST)
        val unit = distObj?.optJSONObject("attributes")?.optString("unit_of_measurement")
            .orEmpty().ifBlank { "km" }
        val dest = st(Store.K_DEST)?.optString("state")?.takeIf { it.lowercase() !in INVALID }

        return Trip(
            etaMillis = eta,
            minutes = minutes,
            trafficMin = num(st(Store.K_TRAFFIC)),
            distance = num(distObj),
            distUnit = unit,
            energyPct = num(st(Store.K_ENERGY)),
            batteryPct = num(st(Store.K_BATT)),
            destination = dest,
            raw = raw,
        )
    }
}

object Fmt {
    fun time(ms: Long): String = SimpleDateFormat("HH:mm", Locale.ITALY).format(Date(ms))

    fun duration(min: Double): String {
        val m = min.roundToInt().coerceAtLeast(0)
        return if (m >= 60) "${m / 60} h ${"%02d".format(m % 60)} min" else "$m min"
    }

    fun pct(v: Double?): String = v?.let { "${it.roundToInt()} %" } ?: "—"

    fun traffic(v: Double?): String = when {
        v == null -> "—"
        v < 1 -> "nessuno"
        else -> "+${v.roundToInt()} min"
    }

    fun distance(v: Double?, unit: String): String =
        v?.let { if (it < 10) "%.1f %s".format(Locale.ITALY, it, unit) else "${it.roundToInt()} $unit" } ?: "—"
}
