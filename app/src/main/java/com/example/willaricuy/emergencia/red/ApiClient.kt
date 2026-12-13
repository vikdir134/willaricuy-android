package com.example.willaricuy.emergencia.red

import com.example.willaricuy.BuildConfig
import com.example.willaricuy.emergencia.integracion.SesionProvider
import com.example.willaricuy.emergencia.integracion.TipoSesion
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ApiException(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa)

class RespuestaApi(val codigo: Int, val cuerpo: String) {
    val exitosa: Boolean
        get() = codigo in 200..299

    fun comoJson(): JSONObject? = try {
        JSONObject(cuerpo)
    } catch (e: org.json.JSONException) {
        null
    }

    fun comoArreglo(): JSONArray? = try {
        JSONArray(cuerpo)
    } catch (e: org.json.JSONException) {
        null
    }
}

class ApiClient(
    private val urlBase: String,
    private val sesionProvider: SesionProvider? = null,
    permitirHttpLocal: Boolean = false
) {

    init {
        val url = URL(urlBase)
        val esLocal = url.protocol == "http" && url.host in setOf("10.0.2.2", "127.0.0.1")
        require(url.protocol == "https" || permitirHttpLocal && esLocal) {
            "La URL base de la API debe usar HTTPS."
        }
    }

    fun get(ruta: String, token: String? = null): RespuestaApi = ejecutar("GET", ruta, null, token)

    fun post(ruta: String, cuerpo: JSONObject, token: String? = null): RespuestaApi =
        ejecutar("POST", ruta, cuerpo, token)

    fun patch(ruta: String, cuerpo: JSONObject, token: String? = null): RespuestaApi =
        ejecutar("PATCH", ruta, cuerpo, token)

    fun put(ruta: String, cuerpo: JSONObject? = null, token: String? = null): RespuestaApi =
        ejecutar("PUT", ruta, cuerpo, token)

    private fun ejecutar(metodo: String, ruta: String, cuerpo: JSONObject?, token: String?): RespuestaApi {
        val conexion = try {
            URL(urlBase.trimEnd('/') + ruta).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw ApiException(MENSAJE_SIN_CONEXION, e)
        }
        try {
            conexion.requestMethod = metodo
            // No reenviar ni almacenar solicitudes que puedan contener credenciales o datos sensibles.
            conexion.instanceFollowRedirects = false
            conexion.useCaches = false
            conexion.connectTimeout = TIEMPO_ESPERA_MS
            conexion.readTimeout = TIEMPO_ESPERA_MS
            conexion.setRequestProperty("Accept", "application/json")
            if (BuildConfig.DEMO_ACCESS_KEY.isNotEmpty() &&
                urlBase == BuildConfig.API_COMUNITARIA_URL && conexion.url.protocol == "https"
            ) {
                conexion.setRequestProperty("X-Willaricuy-Demo", BuildConfig.DEMO_ACCESS_KEY)
            }
            aplicarIdentidad(conexion, token)
            if (cuerpo != null) {
                conexion.doOutput = true
                conexion.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conexion.outputStream.use { it.write(cuerpo.toString().toByteArray(Charsets.UTF_8)) }
            }
            val codigo = conexion.responseCode
            val flujo = if (codigo in 200..299) conexion.inputStream else conexion.errorStream
            val texto = flujo?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return RespuestaApi(codigo, texto)
        } catch (e: IOException) {
            throw ApiException(MENSAJE_SIN_CONEXION, e)
        } finally {
            conexion.disconnect()
        }
    }

    private fun aplicarIdentidad(conexion: HttpURLConnection, tokenExplicito: String?) {
        if (!tokenExplicito.isNullOrBlank()) {
            conexion.setRequestProperty("Authorization", "Bearer $tokenExplicito")
            return
        }
        val sesion = sesionProvider?.obtenerSesion() ?: return
        val token = sesion.token
        when {
            !token.isNullOrBlank() -> conexion.setRequestProperty("Authorization", "Bearer $token")
            sesion.tipo == TipoSesion.INVITADO -> conexion.setRequestProperty(CABECERA_DISPOSITIVO, sesion.identificadorLocal)
        }
    }

    companion object {
        private const val TIEMPO_ESPERA_MS = 10_000
        private const val CABECERA_DISPOSITIVO = "X-Identificador-Local"
        private const val MENSAJE_SIN_CONEXION = "No se pudo conectar con el servidor."
    }
}
