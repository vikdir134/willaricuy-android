package com.example.willaricuy.cuenta

import android.content.Context
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.R
import com.example.willaricuy.contactos.ContactoJson
import com.example.willaricuy.contactos.ContactoEmergencia
import com.example.willaricuy.emergencia.EmergenciaPreferences
import com.example.willaricuy.emergencia.red.ApiClient
import com.example.willaricuy.emergencia.red.RespuestaApi
import org.json.JSONArray
import org.json.JSONObject

class CuentaRepository(private val contexto: Context) {
    private val sesiones = SesionManager.obtener(contexto)
    private val api: ApiClient
        get() {
            val url = BuildConfig.API_COMUNITARIA_URL
            require(url.isNotBlank()) { contexto.getString(R.string.cuenta_sin_api) }
            return ApiClient(url, permitirHttpLocal = BuildConfig.DEBUG)
        }

    fun registrar(alias: String, correo: String, clave: String, respaldo: Boolean): CuentaSesion =
        autenticar("/api/auth/registro", JSONObject().put("alias", alias).put("correo", correo)
            .put("clave", clave).put("respaldoContactos", respaldo))

    fun ingresar(correo: String, clave: String): CuentaSesion =
        autenticar("/api/auth/login", JSONObject().put("correo", correo).put("clave", clave))

    private fun autenticar(ruta: String, datos: JSONObject): CuentaSesion {
        val sesion = CuentaSesion.desde(validar(api.post(ruta, datos)))
        sesiones.guardar(sesion)
        return sesion
    }

    fun consultar(): Usuario = conSesion { s ->
        Usuario.desde(validar(api.get("/api/usuarios/me", s.token), s.token)).also { sesiones.actualizar(it, s.token) }
    }
    fun prepararReceptor(): JSONObject = conSesion { s ->
        val estado = validar(api.post("/api/usuarios/receptor/verificar", JSONObject(), s.token), s.token)
        if (estado.getBoolean("vinculada")) sesiones.verificarReceptor(s.token)
        estado
    }

    fun vincularReceptor(idToken: String) = conSesion { s ->
        val datos = JSONObject().put("idToken", idToken)
        validar(api.post("/api/usuarios/receptor/vincular", datos, s.token), s.token)
        sesiones.verificarReceptor(s.token)
    }
    fun editar(alias: String): Usuario = conSesion { s ->
        Usuario.desde(validar(api.put("/api/usuarios/me", JSONObject().put("alias", alias), s.token), s.token))
            .also { sesiones.actualizar(it, s.token) }
    }
    fun consentimiento(permitido: Boolean): Usuario = conSesion { s ->
        Usuario.desde(validar(api.put("/api/usuarios/preferencias", JSONObject().put("respaldoContactos", permitido), s.token), s.token))
            .also { sesiones.actualizar(it, s.token) }
    }
    fun respaldar() = conSesion { s ->
        require(s.usuario.respaldoContactos) { "Primero autoriza el respaldo." }
        val datos = JSONArray()
        EmergenciaPreferences(contexto).obtenerContactos().forEach { datos.put(ContactoJson.aJson(it)) }
        validar(api.post("/v1/contactos/respaldo", JSONObject().put("usuarioId", s.usuario.id).put("contactos", datos), s.token), s.token)
        Unit
    }
    fun recuperar(): List<ContactoEmergencia> = conSesion { s ->
        require(s.usuario.respaldoContactos) { "Primero autoriza el respaldo." }
        val datos = validar(api.get("/v1/contactos/respaldo", s.token), s.token).getJSONArray("contactos")
        (0 until datos.length()).map { ContactoJson.desdeJson(datos.getJSONObject(it)) }
    }

    // La recuperación agrega contactos sin eliminar los existentes del dispositivo.
    fun combinarContactosRecuperados(remotos: List<ContactoEmergencia>): Int {
        val almacen = EmergenciaPreferences(contexto)
        val locales = almacen.obtenerContactos().toMutableList()
        var nuevos = 0
        for (contacto in remotos) {
            val numero = ContactoEmergencia.claveTelefono(contacto.telefono)
            if (locales.none { it.id == contacto.id || ContactoEmergencia.claveTelefono(it.telefono) == numero }) {
                locales.add(contacto)
                nuevos++
            }
        }
        // El módulo de emergencia mantiene un único contacto prioritario.
        val prioritario = locales.firstOrNull { it.esFavorito } ?: locales.firstOrNull()
        locales.forEach { it.esFavorito = it.id == prioritario?.id }
        almacen.guardarContactos(locales)
        return nuevos
    }

    // Si no hay conexión, cierra la sesión local de todos modos.
    fun salir(): Boolean {
        val sesion = sesiones.cuenta() ?: return true
        return try {
            validar(api.post("/api/auth/logout", JSONObject(), sesion.token), sesion.token)
            true
        } catch (e: Exception) { false }
        finally { sesiones.cerrar(sesion.token) }
    }

    private fun <T> conSesion(accion: (CuentaSesion) -> T): T =
        accion(sesiones.cuenta() ?: error("Inicia sesión para continuar."))

    private fun validar(respuesta: RespuestaApi, token: String? = null): JSONObject {
        if (respuesta.exitosa) return respuesta.comoJson() ?: JSONObject()
        if (respuesta.codigo == 401 && token != null) sesiones.cerrar(token)
        error(respuesta.comoJson()?.optString("mensaje")?.takeIf { it.isNotBlank() } ?: "No se pudo completar la solicitud.")
    }
}
