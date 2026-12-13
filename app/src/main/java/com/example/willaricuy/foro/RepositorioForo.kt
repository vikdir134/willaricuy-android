package com.example.willaricuy.foro

import android.content.Context
import com.example.willaricuy.cuenta.SesionManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

internal enum class FiltroForo { TODOS, RECIENTES, MI_DISTRITO, MIS_PUBLICACIONES }
internal enum class EstadoForo { LOCAL, EN_REVISION, APROBADA, RECHAZADA }

internal data class PublicacionForo(
    val id: String,
    val mensaje: String,
    val distrito: String,
    val fecha: Long,
    val propia: Boolean,
    val abrazoEnviado: Boolean = false,
    val comentarios: List<String> = emptyList(),
    val estado: EstadoForo = EstadoForo.LOCAL,
    val aviso: Boolean = false
)

internal class RepositorioForo(contexto: Context) {
    private val idUsuario = SesionManager.obtener(contexto).cuenta()?.usuario?.id ?: "invitado"
    private val preferencias = contexto.getSharedPreferences("foroWillaricuy_$idUsuario", Context.MODE_PRIVATE)

    var miDistrito: String
        get() = preferencias.getString("miDistrito", "").orEmpty()
        set(distrito) {
            preferencias.edit().putString("miDistrito", distrito).apply()
        }

    fun publicaciones(
        filtro: FiltroForo,
        consulta: String,
        compartidas: List<PublicacionForo>?
    ): List<PublicacionForo> {
        val palabras = normalizarBusquedaForo(consulta).split(espaciosForo).filter(String::isNotBlank)
        val distritoElegido = normalizarBusquedaForo(miDistrito)
        val limiteRecientes = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)

        val locales = leerPublicaciones()
        val origen = if (compartidas == null) locales else compartidas + locales.filter { it.propia }
        return origen.filter { publicacion ->
            val pasaFiltro = when (filtro) {
                FiltroForo.TODOS -> true
                FiltroForo.RECIENTES -> publicacion.fecha >= limiteRecientes
                FiltroForo.MI_DISTRITO -> distritoElegido.isNotEmpty() &&
                    normalizarBusquedaForo(publicacion.distrito) == distritoElegido
                FiltroForo.MIS_PUBLICACIONES -> publicacion.propia
            }
            pasaFiltro && (palabras.isEmpty() || run {
                val contenido = normalizarBusquedaForo("${publicacion.distrito} ${publicacion.mensaje}")
                palabras.all { it in contenido }
            })
        }.sortedByDescending(PublicacionForo::fecha)
    }

    fun alternarAbrazo(id: String) = actualizar(id) { it.copy(abrazoEnviado = !it.abrazoEnviado) }

    fun comentar(id: String, mensaje: String) = actualizar(id) {
        it.copy(comentarios = it.comentarios + mensaje)
    }

    private fun actualizar(id: String, cambio: (PublicacionForo) -> PublicacionForo) {
        guardarPublicaciones(leerPublicaciones().map { if (it.id == id) cambio(it) else it })
    }

    private fun leerPublicaciones(): List<PublicacionForo> {
        val guardadas = preferencias.getString("publicaciones", null)
        if (guardadas == null) {
            return ejemplos().also(::guardarPublicaciones)
        }
        val publicaciones = JSONArray(guardadas)
        return List(publicaciones.length()) { indice ->
            val datos = publicaciones.getJSONObject(indice)
            val comentarios = datos.optJSONArray("comentarios") ?: JSONArray()
            PublicacionForo(
                id = datos.getString("id"),
                mensaje = datos.getString("mensaje"),
                distrito = datos.getString("distrito"),
                fecha = datos.getLong("fecha"),
                propia = datos.getBoolean("propia"),
                abrazoEnviado = datos.optBoolean("abrazoEnviado"),
                comentarios = List(comentarios.length(), comentarios::getString)
            )
        }
    }

    private fun guardarPublicaciones(publicaciones: List<PublicacionForo>) {
        val datos = JSONArray()
        publicaciones.forEach { publicacion ->
            datos.put(JSONObject().apply {
                put("id", publicacion.id)
                put("mensaje", publicacion.mensaje)
                put("distrito", publicacion.distrito)
                put("fecha", publicacion.fecha)
                put("propia", publicacion.propia)
                put("abrazoEnviado", publicacion.abrazoEnviado)
                put("comentarios", JSONArray(publicacion.comentarios))
            })
        }
        preferencias.edit().putString("publicaciones", datos.toString()).apply()
    }

    private fun ejemplos(): List<PublicacionForo> {
        val ahora = System.currentTimeMillis()
        return listOf(
            PublicacionForo("ejemplo-1", "¿Qué recursos de orientación psicológica recomiendan en el distrito?",
                "San Isidro", ahora - TimeUnit.HOURS.toMillis(2), propia = false),
            PublicacionForo("ejemplo-2", "Me ayudó preparar mis preguntas antes de buscar orientación legal. Si alguien está empezando, puede anotar primero sus dudas.",
                "Miraflores", ahora - TimeUnit.DAYS.toMillis(2), propia = false),
            PublicacionForo("ejemplo-3", "Busco ideas para acompañar a una amiga cuando pide ayuda. ¿Qué puedo hacer para escucharla mejor?",
                "San Borja", ahora - TimeUnit.DAYS.toMillis(4), propia = false),
            PublicacionForo("ejemplo-4", "Me gustaría conocer espacios de apoyo comunitario en el distrito. ¿Alguien conoce un grupo que se reúna regularmente?",
                "Barranco", ahora - TimeUnit.DAYS.toMillis(10), propia = false)
        )
    }

}

private val tildesForo = Regex("\\p{M}+")
private val espaciosForo = Regex("\\s+")

internal fun normalizarBusquedaForo(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFD)
        .replace(tildesForo, "")
        .lowercase(Locale.ROOT)
        .trim()
        .replace(espaciosForo, " ")
