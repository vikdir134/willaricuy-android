package com.example.willaricuy.alertas

import android.location.Location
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

    fun consultar(zona: PuntoMapa): List<ServicioCercano> {
        return try {
            consultar(zona, "overpass.kumi.systems")
        } catch (error: Exception) {
            if (Thread.currentThread().isInterrupted) throw error
            consultar(zona, "overpass-api.de")
        }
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
                ServicioCercano(
                    PuntoMapa(centro.getDouble("lat"), centro.getDouble("lon"), false),
                    etiquetas.optString("amenity") == "hospital", etiquetas.optString("name").take(90)
                )
            }
        } finally {
            conexion.disconnect()
        }
    }
}
