package com.example.willaricuy.alertas

import android.location.Location
import android.content.Context
import com.example.willaricuy.R
import com.example.willaricuy.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.round
import kotlin.math.roundToInt

internal data class ServicioCercano(val punto: PuntoMapa, val hospital: Boolean, val nombre: String) {
    fun distancia(origen: PuntoMapa): Int {
        val resultado = FloatArray(1)
        Location.distanceBetween(origen.latitud, origen.longitud, punto.latitud, punto.longitud, resultado)
        return resultado[0].roundToInt()
    }
}

internal object ServiciosCercanos {
    // Consultar una celda redondeada cubre el radio visible sin enviar la posición GPS.
    fun celda(p: PuntoMapa) = PuntoMapa(round(p.latitud * 100) / 100, round(p.longitud * 100) / 100, true)

    // Cache corta solo en memoria. No persistimos el historial de las zonas consultadas.
    private data class Consulta(val fecha: Long, val datos: List<ServicioCercano>)
    private val cache = linkedMapOf<PuntoMapa, Consulta>()
    private var locales: List<ServicioCercano>? = null

    @Synchronized fun guardados(zona: PuntoMapa): List<ServicioCercano>? =
        cache[zona]?.takeIf { android.os.SystemClock.elapsedRealtime() - it.fecha < 1_800_000 }?.datos

    @Synchronized fun respaldo(contexto: Context): List<ServicioCercano> {
        locales?.let { return it }
        val archivo = contexto.resources.openRawResource(R.raw.centros_lima).bufferedReader().use { it.readText() }
        val filas = JSONObject(archivo).getJSONArray("centros")
        return List(filas.length()) {
            val fila = filas.getJSONArray(it)
            ServicioCercano(PuntoMapa(fila.getDouble(0), fila.getDouble(1), false),
                fila.getString(2) == "hospital", fila.getString(3))
        }.also { locales = it }
    }

    fun consultar(zona: PuntoMapa): List<ServicioCercano> {
        guardados(zona)?.let { return it }
        val datos = try {
            consultar(zona, "overpass-api.de")
        } catch (error: Exception) {
            if (Thread.currentThread().isInterrupted) throw error
            consultar(zona, "overpass.private.coffee")
        }
        synchronized(this) {
            if (cache.size >= 12) cache.remove(cache.keys.first())
            cache[zona] = Consulta(android.os.SystemClock.elapsedRealtime(), datos)
        }
        return datos
    }

    private fun consultar(zona: PuntoMapa, servidor: String): List<ServicioCercano> {
        val consulta = """[out:json][timeout:10];
            nwr["amenity"~"^(police|hospital)$"](around:2900,${zona.latitud},${zona.longitud});
            out center;"""
        val conexion = URL("https://$servidor/api/interpreter").openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 5000
            conexion.readTimeout = 13000
            conexion.requestMethod = "POST"
            conexion.doOutput = true
            conexion.setRequestProperty("User-Agent", "Willaricuy-Android/${BuildConfig.VERSION_NAME}")
            conexion.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conexion.outputStream.use { it.write(("data=" + URLEncoder.encode(consulta, "UTF-8")).toByteArray()) }
            val resultado = JSONObject(conexion.inputStream.bufferedReader().use { it.readText() })
            check(!resultado.has("remark"))
            val elementos = resultado.getJSONArray("elements")
            return (0 until elementos.length()).mapNotNull { i ->
                val elemento = elementos.getJSONObject(i)
                val centro = elemento.optJSONObject("center") ?: elemento
                val etiquetas = elemento.optJSONObject("tags") ?: return@mapNotNull null
                if (!centro.has("lat") || !centro.has("lon")) return@mapNotNull null
                val nombre = etiquetas.optString("name").take(90)
                val hospital = etiquetas.optString("amenity") == "hospital"
                // Muchos puestos de serenazgo también están clasificados como police.
                if (!nombre.contains(if (hospital) "hospital" else "comisar", ignoreCase = true)) return@mapNotNull null
                ServicioCercano(
                    PuntoMapa(centro.getDouble("lat"), centro.getDouble("lon"), false),
                    hospital, nombre
                )
            }
        } finally {
            conexion.disconnect()
        }
    }
}
