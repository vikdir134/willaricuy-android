package com.example.willaricuy.emergencia

import android.content.Context
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.contactos.ContactoRemotoApi
import com.example.willaricuy.contactos.ContactoRepository
import com.example.willaricuy.contactos.ContactoRepositoryLocal
import com.example.willaricuy.emergencia.integracion.PrivacidadLocalPorDefecto
import com.example.willaricuy.emergencia.integracion.PrivacidadProvider
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.emergencia.integracion.SesionProvider
import com.example.willaricuy.emergencia.red.AlertaRepositoryRemoto
import com.example.willaricuy.emergencia.red.ApiClient

class FabricaEmergencia private constructor(contexto: Context) {
    private val contexto = contexto.applicationContext

    val preferencias: EmergenciaPreferences by lazy { EmergenciaPreferences(this.contexto) }

    var sesionProvider: SesionProvider = SesionManager.obtener(this.contexto)
    var privacidadProvider: PrivacidadProvider = PrivacidadLocalPorDefecto(this.contexto)

    private val apiClient: ApiClient?
        get() = BuildConfig.API_BASE_URL.takeIf { it.startsWith(PREFIJO_HTTPS) }
            ?.let { ApiClient(it, sesionProvider) }

    fun contactos(): ContactoRepository =
        ContactoRepositoryLocal(preferencias, privacidadProvider, BuildConfig.API_COMUNITARIA_URL
            .takeIf { it.isNotBlank() }?.let { ContactoRemotoApi(ApiClient(it, sesionProvider, BuildConfig.DEBUG)) })

    fun alertas(): AlertaRepository {
        val almacen = AlmacenAlertasLocal(preferencias, privacidadProvider)
        return apiClient?.let { AlertaRepositoryRemoto(it, almacen) } ?: AlertaRepositorySimulado(almacen)
    }

    companion object {
        private const val PREFIJO_HTTPS = "https://"

        @Volatile
        private var instancia: FabricaEmergencia? = null

        fun obtener(contexto: Context): FabricaEmergencia =
            instancia ?: synchronized(this) {
                instancia ?: FabricaEmergencia(contexto).also { instancia = it }
            }
    }
}
