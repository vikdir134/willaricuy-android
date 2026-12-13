package com.example.willaricuy.foro

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.R
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.emergencia.red.ApiClient
import com.example.willaricuy.emergencia.red.RespuestaApi
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

internal data class DistritoForo(
    val id: String,
    val nombre: String,
    val latitud: Double,
    val longitud: Double,
    val reportes: Int
) {
    override fun toString() = nombre
}

internal class ErrorForo(mensaje: String, val codigo: Int = 0) : Exception(mensaje)

internal data class PublicacionDistrito(val mensaje: String, val fecha: Long)

internal class ForoComunitario(private val contexto: Context) {
    private val sesion = SesionManager.obtener(contexto)
    init {
        // El token antiguo del foro ya no es válido. No se conserva en texto plano.
        contexto.getSharedPreferences("cuentaForoWillaricuy", Context.MODE_PRIVATE)
            .edit().remove("usuario").remove("token").apply()
    }
    private val api by lazy {
        if (!configurado) throw ErrorForo(contexto.getString(R.string.foro_sin_servidor))
        ApiClient(BuildConfig.API_COMUNITARIA_URL, permitirHttpLocal = BuildConfig.DEBUG)
    }
    val configurado: Boolean get() = BuildConfig.API_COMUNITARIA_URL.isNotBlank()
    val usuario: String? get() = sesion.cuenta()?.usuario?.id

    private fun tokenRequerido(): String = sesion.cuenta()?.token
        ?: throw ErrorForo(contexto.getString(R.string.foro_requiere_cuenta), 401)

    private fun respuestaAutenticada(token: String, respuesta: RespuestaApi): RespuestaApi {
        if (respuesta.codigo == 401) sesion.cerrar(token)
        return validar(respuesta)
    }

    fun publicaciones(): List<PublicacionForo> {
        val actual = tokenRequerido()
        val respuesta = respuestaAutenticada(actual, api.get("/api/foro/publicaciones", actual))

        return arreglo(respuesta) { publicacion ->
            PublicacionForo(
                id = publicacion.getString("id"),
                mensaje = publicacion.getString("mensaje"),
                distrito = publicacion.getString("distrito"),
                fecha = publicacion.getLong("fecha"),
                abrazos = publicacion.optInt("abrazos"),
                abrazoEnviado = publicacion.optBoolean("abrazoEnviado"),
                cantidadComentarios = publicacion.optInt("cantidadComentarios"),
                propia = publicacion.getBoolean("propia"),
                estado = EstadoForo.valueOf(publicacion.getString("estado")),
                aviso = publicacion.getString("tipo") == "AVISO"
            )
        }
    }

    private fun ruta(id: String) = "/api/foro/publicaciones/${java.util.UUID.fromString(id)}"

    fun abrazo(id: String, activo: Boolean) {
        val token = tokenRequerido()
        validar(respuestaAutenticada(token, api.put(ruta(id) + "/abrazo", JSONObject().put("activo", activo), token)))
    }

    fun comentarios(id: String): List<String> {
        val token = tokenRequerido()
        return arreglo(respuestaAutenticada(token, api.get(ruta(id) + "/comentarios", token))) { it.getString("texto") }
    }

    fun comentar(id: String, texto: String, solicitud: String) {
        val token = tokenRequerido()
        val datos = JSONObject().put("texto", texto).put("solicitud", solicitud)
        validar(respuestaAutenticada(token, api.post(ruta(id) + "/comentarios", datos, token)))
    }

    fun distritos(): List<DistritoForo> {
        val actual = tokenRequerido()
        return arreglo(respuestaAutenticada(actual, api.get("/api/foro/distritos", actual))) { distrito ->
            DistritoForo(
                distrito.getString("id"), distrito.getString("nombre"),
                distrito.getDouble("latitud"), distrito.getDouble("longitud"), distrito.getInt("reportes")
            )
        }
    }

    fun publicacionesDistrito(distrito: DistritoForo): List<PublicacionDistrito> {
        val token = tokenRequerido()
        val respuesta = api.get("/api/foro/distritos/${distrito.id}/publicaciones", token)
        return arreglo(respuestaAutenticada(token, respuesta)) {
            PublicacionDistrito(it.getString("mensaje"), it.getLong("fecha"))
        }
    }

    fun enviar(datos: JSONObject) {
        val actual = tokenRequerido()
        respuestaAutenticada(actual, api.post("/api/foro/publicaciones", datos, actual))
    }

    private fun <T> arreglo(respuesta: RespuestaApi, convertir: (JSONObject) -> T): List<T> {
        val datos: JSONArray = validar(respuesta).comoArreglo() ?: respuestaInvalida()
        return List(datos.length()) { convertir(datos.getJSONObject(it)) }
    }

    private fun validar(respuesta: RespuestaApi): RespuestaApi {
        if (respuesta.exitosa) return respuesta
        val mensaje = respuesta.comoJson()?.optString("mensaje").orEmpty()
        throw ErrorForo(mensaje.ifBlank { contexto.getString(R.string.foro_error_servidor) }, respuesta.codigo)
    }

    private fun respuestaInvalida(): Nothing = throw ErrorForo(contexto.getString(R.string.foro_error_servidor))
}

internal class TareasForo(private val actividad: AppCompatActivity) {
    private val ejecutor = Executors.newSingleThreadExecutor()

    fun <T> ejecutar(operacion: () -> T, terminar: (Result<T>) -> Unit) {
        ejecutor.execute {
            val resultado = runCatching(operacion)
            actividad.runOnUiThread {
                if (!actividad.isFinishing && !actividad.isDestroyed) terminar(resultado)
            }
        }
    }

    fun cerrar() = ejecutor.shutdownNow()
}
