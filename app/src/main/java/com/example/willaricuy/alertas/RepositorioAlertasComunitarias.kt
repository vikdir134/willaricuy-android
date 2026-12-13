package com.example.willaricuy.alertas

import android.content.Context
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.R
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.emergencia.PosicionUbicacion
import com.example.willaricuy.emergencia.red.ApiClient
import com.example.willaricuy.emergencia.red.RespuestaApi
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.round

class ErrorComunitario(mensaje: String, val codigo: Int = 0) : Exception(mensaje)

class RepositorioAlertasComunitarias private constructor(private val contexto: Context) {
    private val instalacion = InstalacionComunitaria(contexto)
    private val api by lazy {
        val url = BuildConfig.API_COMUNITARIA_URL
        if (url.isBlank()) throw ErrorComunitario(contexto.getString(R.string.comunidad_sin_servidor))
        ApiClient(url, permitirHttpLocal = BuildConfig.DEBUG)
    }

    fun emitir(posicion: PosicionUbicacion, idSolicitud: String): AlertaComunitaria {
        val cuerpo = coordenadas(posicion).put("id", idSolicitud).put("encuentro", true)
        val token = instalacion.token()
        val respuesta = api.post(ALERTAS, cuerpo, token)
        // Solo el invitado vencido recibe 410. Una revocación o suspensión conserva el bloqueo.
        val resultado = if (respuesta.codigo == 410) {
            api.post(ALERTAS, cuerpo, instalacion.renovarInvitado(token))
        } else respuesta
        return leerAlerta(validar(resultado).objeto())
    }

    fun emitidas(): List<AlertaComunitaria> {
        val cuenta = instalacion.tokenReceptor() ?: return listar("emitidas", instalacion.tokenInvitado())
        return (listar("emitidas", cuenta) + listar("emitidas", instalacion.tokenInvitado()))
            .sortedByDescending { it.creadaEn }
    }

    fun recibidas(): List<AlertaComunitaria> = instalacion.tokenReceptor()?.let { listar("recibidas", it) }.orEmpty()

    fun detalle(id: String): AlertaComunitaria =
        consultarAlerta { api.get(rutaAlerta(id), it) }

    fun responder(id: String, aceptar: Boolean, punto: PosicionUbicacion? = null): AlertaComunitaria {
        val cuerpo = JSONObject().put("respuesta", if (aceptar) "ACEPTADA" else "RECHAZADA")
        if (aceptar && punto != null) cuerpo.put("punto", coordenadas(punto))
        val respuesta = api.put("${rutaAlerta(id)}/respuesta", cuerpo, instalacion.token())
        return leerAlerta(validar(respuesta).objeto())
    }

    fun actualizarPosicion(id: String, posicion: PosicionUbicacion) =
        consultarAlerta { api.put("${rutaAlerta(id)}/ubicacion", coordenadas(posicion), it) }

    fun compartirZona(id: String, compartir: Boolean): AlertaComunitaria {
        val datos = JSONObject().put("compartir", compartir)
        return leerAlerta(validar(api.put("${rutaAlerta(id)}/zona", datos, instalacion.token())).objeto())
    }

    fun cancelar(id: String): AlertaComunitaria =
        consultarAlerta { api.put("${rutaAlerta(id)}/cancelacion", token = it) }

    // Las emisiones anteriores a la verificación conservan su credencial local.
    private fun consultarAlerta(operacion: (String) -> RespuestaApi): AlertaComunitaria {
        val cuenta = instalacion.tokenReceptor()
        val respuesta = cuenta?.let(operacion)
        val final = if (respuesta == null || respuesta.codigo == 404) operacion(instalacion.tokenInvitado()) else respuesta
        return leerAlerta(validar(final).objeto())
    }

    internal fun consultarParticipacion() {
        guardarEstado(api.get(PARTICIPACION, instalacion.token()))
    }

    internal fun cambiarParticipacion(posicion: PosicionUbicacion?, tokenFcm: String?) {
        val cuerpo = if (posicion == null) JSONObject().put("activo", false) else {
            if (tokenFcm.isNullOrBlank() || !NotificacionesComunitarias.permitidas(contexto)) {
                throw ErrorComunitario(contexto.getString(R.string.comunidad_avisos_no_disponibles))
            }
            coordenadas(posicion, aproximada = true).put("activo", true).put("tokenFcm", tokenFcm)
        }
        guardarEstado(api.put(PARTICIPACION, cuerpo, instalacion.token()))
    }

    private fun guardarEstado(respuesta: RespuestaApi) {
        if (respuesta.codigo == 403) instalacion.guardarParticipacion(0L)
        val estado = validar(respuesta).objeto()
        val fecha = if (estado.getBoolean("activo")) fechaEnMilisegundos(estado.getString("expiraEn")) else 0L
        instalacion.guardarParticipacion(fecha)
    }

    internal fun actualizarTokenFcm(token: String?) {
        if (!instalacion.participacionVigente()) return
        val cuerpo = JSONObject().put("tokenFcm", token ?: JSONObject.NULL)
        validar(api.put("$PARTICIPACION/token", cuerpo, instalacion.token()))
    }

    private fun listar(tipo: String, token: String): List<AlertaComunitaria> {
        val respuesta = validar(api.get("$ALERTAS?tipo=$tipo", token))
        val lista = respuesta.comoArreglo() ?: respuestaInvalida()
        return List(lista.length()) { indice -> leerAlerta(lista.getJSONObject(indice)) }
    }

    // Cada pantalla pide la misma ficha. El servidor decide qué campos puede ver el solicitante.
    private fun leerAlerta(alerta: JSONObject) = AlertaComunitaria(
        id = alerta.getString("id"),
        estado = alerta.getString("estado"),
        creadaEn = alerta.getString("creadaEn"),
        expiraEn = alerta.getString("expiraEn"),
        latitud = if (alerta.isNull("latitud")) null else alerta.getDouble("latitud"),
        longitud = if (alerta.isNull("longitud")) null else alerta.getDouble("longitud"),
        respuesta = if (alerta.isNull("respuesta")) null else alerta.getString("respuesta"),
        destinatarios = if (alerta.isNull("destinatarios")) null else alerta.getInt("destinatarios"),
        aceptadas = if (alerta.isNull("aceptadas")) null else alerta.getInt("aceptadas"),
        encuentro = alerta.optBoolean("encuentro"),
        gpsMutuo = alerta.optBoolean("gpsMutuo"),
        actualizadaEn = alerta.optString("actualizadaEn"),
        comparteZona = alerta.optBoolean("comparteZona"),
        ayudantes = alerta.optJSONArray("ayudantes")?.let { zonas ->
            List(zonas.length()) {
                val zona = zonas.getJSONObject(it)
                ZonaAyuda(zona.getDouble("latitud"), zona.getDouble("longitud"), zona.optString("actualizadaEn"))
            }
        }.orEmpty()
    )

    private fun validar(respuesta: RespuestaApi): RespuestaApi {
        if (respuesta.exitosa) return respuesta
        if (respuesta.codigo == 401) instalacion.tokenReceptor()?.let {
            SesionManager.obtener(contexto).cerrar(it.removePrefix("cuenta."))
        }
        val mensaje = respuesta.comoJson()?.optString("mensaje").orEmpty()
        throw ErrorComunitario(mensaje.ifBlank { contexto.getString(R.string.comunidad_error_servidor) }, respuesta.codigo)
    }

    private fun RespuestaApi.objeto(): JSONObject = comoJson() ?: respuestaInvalida()

    private fun respuestaInvalida(): Nothing = throw ErrorComunitario(contexto.getString(R.string.comunidad_error_servidor))

    private fun rutaAlerta(id: String) = "$ALERTAS/${UUID.fromString(id)}"

    private fun coordenadas(posicion: PosicionUbicacion, aproximada: Boolean = false): JSONObject {
        fun valor(coordenada: Double) = if (aproximada) round(coordenada * 1000) / 1000 else coordenada
        return JSONObject()
            .put("latitud", valor(posicion.latitud))
            .put("longitud", valor(posicion.longitud))
            .put("precisionM", posicion.precisionM.toDouble())
            .put("edadMs", System.currentTimeMillis() - posicion.capturadaEn)
    }

    private fun fechaEnMilisegundos(fecha: String): Long {
        val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        formato.timeZone = TimeZone.getTimeZone("UTC")
        return formato.parse(fecha)?.time ?: respuestaInvalida()
    }

    companion object {
        private const val ALERTAS = "/api/comunidad/alertas"
        private const val PARTICIPACION = "/api/comunidad/participacion"

        fun obtener(contexto: Context) = RepositorioAlertasComunitarias(contexto.applicationContext)
    }
}
