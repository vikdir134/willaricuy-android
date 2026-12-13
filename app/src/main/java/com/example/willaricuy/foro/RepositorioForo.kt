package com.example.willaricuy.foro

import android.content.Context
import com.example.willaricuy.cuenta.SesionManager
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
    val cantidadComentarios: Int = 0,
    val abrazos: Int = 0,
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

        return compartidas.orEmpty().filter { publicacion ->
            if (filtro != FiltroForo.MIS_PUBLICACIONES && publicacion.estado != EstadoForo.APROBADA) return@filter false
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

}

private val tildesForo = Regex("\\p{M}+")
private val espaciosForo = Regex("\\s+")

internal fun normalizarBusquedaForo(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFD)
        .replace(tildesForo, "")
        .lowercase(Locale.ROOT)
        .trim()
        .replace(espaciosForo, " ")
