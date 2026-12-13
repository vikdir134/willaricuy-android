package com.example.willaricuy.privacidad

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.text.InputType
import android.util.Base64
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

// PIN local de seis cifras. Android 23+ requiere una clave no exportable del Keystore.
class PinManager(contexto: Context) {
    private val prefs = contexto.applicationContext.getSharedPreferences("pinWillaricuy", Context.MODE_PRIVATE)
    val disponible: Boolean get() = Build.VERSION.SDK_INT >= 23
    fun activo() = prefs.contains("verificador")

    fun configurar(pin: String) {
        require(disponible && pin.matches(Regex("[0-9]{6}"))) { "Usa seis cifras." }
        val hash = Base64.encodeToString(firma(pin), Base64.NO_WRAP)
        check(prefs.edit().putString("verificador", hash).remove("intentos").remove("hasta").commit())
    }

    fun quitar() {
        check(prefs.edit().clear().commit())
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(ALIAS) } }
    }

    private fun comprobar(pin: String): String? {
        if (System.currentTimeMillis() < prefs.getLong("hasta", 0L)) return "Espera 30 segundos antes de volver a intentar."
        val guardado = prefs.getString("verificador", null) ?: return null
        val correcto = runCatching { MessageDigest.isEqual(firma(pin), Base64.decode(guardado, Base64.NO_WRAP)) }.getOrDefault(false)
        if (correcto) {
            prefs.edit().remove("intentos").remove("hasta").apply()
            return null
        }
        val intentos = prefs.getInt("intentos", 0) + 1
        if (intentos >= 5) {
            prefs.edit().putInt("intentos", 0).putLong("hasta", System.currentTimeMillis() + 30_000L).commit()
            return "Demasiados intentos. Espera 30 segundos."
        }
        prefs.edit().putInt("intentos", intentos).commit()
        return "PIN incorrecto."
    }

    @android.annotation.TargetApi(23)
    private fun firma(pin: String): ByteArray {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val clave = (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build())
            }.generateKey()
        return Mac.getInstance("HmacSHA256").apply { init(clave) }.doFinal(pin.toByteArray(Charsets.UTF_8))
    }

    private fun campo(a: AppCompatActivity, pista: String) = EditText(a).apply {
        hint = pista
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(6))
        if (Build.VERSION.SDK_INT >= 26) importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        isSaveEnabled = false
    }

    fun solicitar(a: AppCompatActivity, aceptar: () -> Unit, cancelar: () -> Unit = {}) {
        if (a.isFinishing || a.isDestroyed) return
        if (!activo()) { aceptar(); return }
        val entrada = campo(a, "PIN de seis cifras")
        val dialogo = AlertDialog.Builder(a).setTitle("Verificar PIN").setView(entrada)
            .setPositiveButton("Desbloquear", null).setNegativeButton("Cancelar") { _, _ -> cancelar() }
            .setOnCancelListener { cancelar() }.create()
        dialogo.show()
        dialogo.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (a.isFinishing || a.isDestroyed || !dialogo.isShowing) return@setOnClickListener
            val error = runCatching { comprobar(entrada.text.toString()) }
                .getOrElse { "No se pudo verificar el PIN en este dispositivo." }
            entrada.text.clear()
            if (error == null) { dialogo.dismiss(); aceptar() } else { entrada.requestFocus(); entrada.error = error }
        }
    }

    fun editar(a: AppCompatActivity, actualizado: () -> Unit) {
        if (!disponible) {
            AlertDialog.Builder(a).setMessage("El PIN requiere Android 6 o superior.").setPositiveButton("Aceptar", null).show()
            return
        }
        solicitar(a, {
            val estabaActivo = activo()
            val opciones = if (estabaActivo) arrayOf("Cambiar PIN", "Desactivar PIN") else arrayOf("Activar PIN")
            AlertDialog.Builder(a).setTitle("PIN de privacidad").setItems(opciones) { _, i ->
                if (estabaActivo && i == 1) {
                    AlertDialog.Builder(a).setMessage("¿Desactivar el PIN de privacidad?")
                        .setNegativeButton("Cancelar", null).setPositiveButton("Desactivar") { _, _ ->
                            runCatching { quitar() }.onSuccess { actualizado() }.onFailure {
                                android.widget.Toast.makeText(a, "No se pudo desactivar el PIN.", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }.show()
                } else {
                    val campo1 = campo(a, "Nuevo PIN de seis cifras")
                    val campo2 = campo(a, "Confirmar PIN")
                    val contenedor = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 12, 40, 12); addView(campo1); addView(campo2) }
                    val dialogo = AlertDialog.Builder(a).setTitle("Configurar PIN").setView(contenedor)
                        .setMessage("Protege el perfil y el regreso desde la pantalla discreta. No impide pedir ayuda desde Inicio.")
                        .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create()
                    dialogo.show()
                    dialogo.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        if (a.isFinishing || a.isDestroyed || !dialogo.isShowing) return@setOnClickListener
                        val pin = campo1.text.toString()
                        if (!pin.matches(Regex("[0-9]{6}")) || pin != campo2.text.toString()) {
                            val destino = if (pin.length != 6) campo1 else campo2
                            destino.requestFocus()
                            destino.error = "Los PIN deben coincidir y tener seis cifras."
                        } else runCatching { configurar(pin) }.onSuccess {
                            dialogo.dismiss()
                            if (!a.isFinishing && !a.isDestroyed) actualizado()
                        }.onFailure { campo2.error = "No se pudo guardar el PIN." }
                    }
                }
            }.setNegativeButton("Cancelar", null).show()
        })
    }

    companion object { private const val ALIAS = "willaricuy_pin_hmac" }
}
