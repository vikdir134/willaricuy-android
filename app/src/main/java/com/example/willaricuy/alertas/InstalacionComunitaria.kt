package com.example.willaricuy.alertas

import android.content.Context
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.cuenta.SesionManager
import java.security.SecureRandom
import java.util.UUID

internal class InstalacionComunitaria(contexto: Context) {
    private val app = contexto.applicationContext
    fun tokenReceptor(): String? = SesionManager.obtener(app).cuenta()?.takeIf { it.receptora }?.let { "cuenta.${it.token}" }
    // Guardo la identidad y el estado en el teléfono. La ubicación se envía solo al usar la función.
    private val preferencias = contexto.getSharedPreferences(
        "alertas_comunitarias_${BuildConfig.API_COMUNITARIA_URL.hashCode()}", Context.MODE_PRIVATE
    )

    fun token(): String = tokenReceptor() ?: tokenInvitado()

    fun tokenInvitado(): String = synchronized(InstalacionComunitaria::class.java) {
        preferencias.getString("token", null) ?: crearToken()
    }

    fun renovarInvitado(vencido: String): String = synchronized(InstalacionComunitaria::class.java) {
        val actual = tokenInvitado()
        if (actual == vencido) crearToken() else actual
    }

    private fun crearToken(): String {
        val bytes = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        val token = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        // Debo conservar el mismo token aunque la app se cierre durante la primera solicitud.
        check(preferencias.edit().putString("token", token).commit())
        return token
    }

    fun tiempoRestanteParticipacionMs(): Long =
        (preferencias.getLong("participacionHasta", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    fun participacionVigente(): Boolean = tokenReceptor() != null && tiempoRestanteParticipacionMs() > 0L

    fun guardarParticipacion(hasta: Long) {
        preferencias.edit().putLong("participacionHasta", hasta).apply()
    }

    fun solicitudPendiente(): String {
        val ahora = System.currentTimeMillis()
        val id = preferencias.getString("idSolicitud", null)
        if (id != null && ahora - preferencias.getLong("fechaSolicitud", 0L) in 0..VIGENCIA_SOLICITUD_MS) {
            return id
        }
        val nuevo = UUID.randomUUID().toString()
        check(preferencias.edit().putString("idSolicitud", nuevo).putLong("fechaSolicitud", ahora).commit())
        return nuevo
    }

    fun cerrarSolicitud() {
        preferencias.edit().remove("idSolicitud").remove("fechaSolicitud").apply()
    }

    companion object {
        private const val VIGENCIA_SOLICITUD_MS = 3_600_000L
    }
}
