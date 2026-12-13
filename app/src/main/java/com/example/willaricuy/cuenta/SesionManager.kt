package com.example.willaricuy.cuenta

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.alertas.InstalacionComunitaria
import com.example.willaricuy.emergencia.EmergenciaPreferences
import com.example.willaricuy.emergencia.integracion.SesionProvider
import com.example.willaricuy.emergencia.integracion.SesionUsuario
import com.example.willaricuy.emergencia.integracion.TipoSesion
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Usuario(val id: String, val alias: String, val correo: String, val respaldoContactos: Boolean,
                   val rol: String = "USUARIO", val demo: Boolean = false) {
    fun json() = JSONObject().put("id", id).put("alias", alias).put("correo", correo)
        .put("respaldoContactos", respaldoContactos).put("rol", rol).put("demo", demo)
    companion object {
        fun desde(json: JSONObject) = Usuario(json.getString("id"), json.getString("alias"),
            json.getString("correo"), json.getBoolean("respaldoContactos"),
            json.optString("rol", "USUARIO"), json.optBoolean("demo"))
    }
}

data class CuentaSesion(val usuario: Usuario, val token: String, val expiraEn: Long, val receptora: Boolean = false) {
    fun json() = JSONObject().put("usuario", usuario.json()).put("token", token).put("expiraEn", expiraEn)
        .put("receptora", receptora)
    companion object {
        fun desde(json: JSONObject) = CuentaSesion(Usuario.desde(json.getJSONObject("usuario")),
            json.getString("token"), json.getLong("expiraEn"), json.optBoolean("receptora"))
    }
}

// En Android 21/22 se conserva la sesión en memoria; no se escribe el token sin cifrado.
class SesionManager private constructor(contexto: Context) : SesionProvider {
    private val ctx = contexto.applicationContext
    private val almacenamiento = ctx.getSharedPreferences("cuenta_${BuildConfig.API_COMUNITARIA_URL.hashCode()}", Context.MODE_PRIVATE)
    private val privacidad = ctx.getSharedPreferences("preferenciasWillaricuy", Context.MODE_PRIVATE)
    private var actual: CuentaSesion? = restaurar()

    init { actualizarConsentimiento(actual?.usuario?.respaldoContactos == true) }

    @Synchronized fun cuenta(): CuentaSesion? {
        if (actual?.let { it.expiraEn <= System.currentTimeMillis() } == true) cerrar()
        return actual
    }

    @Synchronized fun guardar(sesion: CuentaSesion) {
        if (actual?.token != sesion.token) InstalacionComunitaria(ctx).guardarParticipacion(0L)
        actual = sesion
        actualizarConsentimiento(sesion.usuario.respaldoContactos)
        if (Build.VERSION.SDK_INT >= 23) {
            // Ante un fallo de Keystore se conserva solo en memoria.
            val cifrado = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, clave())
                val datos = cipher.doFinal(sesion.json().toString().toByteArray(Charsets.UTF_8))
                Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(datos, Base64.NO_WRAP)
            }.getOrNull()
            almacenamiento.edit().putString("sesion", cifrado).commit()
        }
    }

    @Synchronized fun actualizar(usuario: Usuario, tokenEsperado: String) {
        val sesion = cuenta() ?: return
        if (sesion.token == tokenEsperado && sesion.usuario.id == usuario.id) guardar(sesion.copy(usuario = usuario))
    }

    @Synchronized fun cerrar(tokenEsperado: String? = null) {
        if (tokenEsperado != null && actual?.token != tokenEsperado) return
        actual = null
        InstalacionComunitaria(ctx).guardarParticipacion(0L)
        almacenamiento.edit().remove("sesion").commit()
        actualizarConsentimiento(false)
    }

    @Synchronized fun verificarReceptor(token: String) {
        val sesion = cuenta()
        check(sesion != null && sesion.token == token) { "La sesión cambió. Inténtalo de nuevo." }
        guardar(sesion.copy(receptora = true))
    }

    private fun actualizarConsentimiento(permitido: Boolean) {
        privacidad.edit().putBoolean("sincronizarContactos", permitido).apply()
    }

    override fun obtenerSesion(): SesionUsuario {
        val identificador = EmergenciaPreferences(ctx).obtenerIdentificadorLocal()
        val sesion = cuenta()
        return if (sesion == null) SesionUsuario(TipoSesion.INVITADO, identificador)
        else SesionUsuario(TipoSesion.REGISTRADO, identificador, sesion.usuario.id, sesion.token)
    }

    private fun restaurar(): CuentaSesion? {
        if (Build.VERSION.SDK_INT < 23) return null
        val texto = almacenamiento.getString("sesion", null) ?: return null
        return runCatching {
            val (iv, datos) = texto.split(":", limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            CuentaSesion.desde(JSONObject(String(cipher.doFinal(Base64.decode(datos, Base64.NO_WRAP)), Charsets.UTF_8)))
                .takeIf { it.expiraEn > System.currentTimeMillis() }
        }.getOrNull()
    }

    @android.annotation.TargetApi(23)
    private fun clave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val nombre = "willaricuy_cuenta_clave"
        return (ks.getKey(nombre, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(nombre, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
    }

    companion object {
        @Volatile private var instancia: SesionManager? = null
        fun obtener(contexto: Context): SesionManager = instancia ?: synchronized(this) {
            instancia ?: SesionManager(contexto).also { instancia = it }
        }
    }
}
