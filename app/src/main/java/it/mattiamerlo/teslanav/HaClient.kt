package it.mattiamerlo.teslanav

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class HaException(val code: Int, msg: String) : Exception(msg)

/** Client minimale per la REST API di Home Assistant. Da usare fuori dal thread UI. */
class HaClient(baseUrl: String, private val token: String) {
    private val base = baseUrl.trim().trimEnd('/')

    fun request(method: String, path: String, body: String? = null, readTimeoutMs: Int = 15000): String {
        val conn = URL(base + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 7000
            conn.readTimeout = readTimeoutMs
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw HaException(code, "HTTP $code ${text.take(200)}")
            return text
        } finally {
            conn.disconnect()
        }
    }

    /** service = "dominio.servizio". Timeout lungo: se l'auto dorme HA aspetta che si svegli. */
    fun callService(service: String, data: JSONObject, readTimeoutMs: Int = 60000) {
        val domain = service.substringBefore('.')
        val name = service.substringAfter('.')
        request("POST", "/api/services/$domain/$name", data.toString(), readTimeoutMs)
    }

    fun state(entityId: String): JSONObject? = try {
        JSONObject(request("GET", "/api/states/$entityId"))
    } catch (e: HaException) {
        if (e.code == 404) null else throw e
    }

    fun template(template: String): String =
        request("POST", "/api/template", JSONObject().put("template", template).toString())

    fun ping(): String = request("GET", "/api/")
}
