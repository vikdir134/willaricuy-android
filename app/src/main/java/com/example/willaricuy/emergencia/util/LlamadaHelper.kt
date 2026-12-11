package com.example.willaricuy.emergencia.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

// La llamada ocurre fuera de la app (marcador nativo). Aquí solo se abren apps externas.
object LlamadaHelper {

    fun abrirMarcador(contexto: Context, numero: String): Boolean =
        lanzar(contexto, Intent(Intent.ACTION_DIAL, Uri.fromParts(ESQUEMA_TELEFONO, numero, null)))

    fun abrirMensaje(contexto: Context, numero: String, texto: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts(ESQUEMA_SMS, numero, null))
        intent.putExtra(EXTRA_CUERPO_SMS, texto)
        return lanzar(contexto, intent)
    }

    // Abre el chat https://wa.me/51XXXXXXXXX?text=... en WhatsApp (o WhatsApp Business).
    // Se fija el paquete para que, si WhatsApp no está instalado, NO se abra el navegador
    // sino que se haga el fallback automático a SMS.
    fun abrirWhatsApp(contexto: Context, telefono: String, mensaje: String): Boolean {
        if (telefono.isBlank()) return false
        val enlace = Uri.Builder()
            .scheme(ESQUEMA_HTTPS)
            .authority(DOMINIO_WHATSAPP)
            .appendPath(normalizarParaWhatsApp(telefono))
            .appendQueryParameter(PARAMETRO_TEXTO, mensaje)
            .build()
        val abierto = PAQUETES_WHATSAPP.any { paquete ->
            lanzar(contexto, Intent(Intent.ACTION_VIEW, enlace).setPackage(paquete))
        }
        return abierto || abrirMensaje(contexto, telefono, mensaje)
    }

    // wa.me exige solo dígitos con código de país: un celular peruano de 9 dígitos recibe el prefijo 51.
    private fun normalizarParaWhatsApp(telefono: String): String {
        val digitos = telefono.filter { it.isDigit() }
        return if (digitos.length == DIGITOS_CELULAR_PERU) PREFIJO_PAIS_PERU + digitos else digitos
    }

    private fun lanzar(contexto: Context, intent: Intent): Boolean = try {
        if (contexto !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        contexto.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    private const val ESQUEMA_TELEFONO = "tel"
    private const val ESQUEMA_SMS = "smsto"
    private const val ESQUEMA_HTTPS = "https"
    private const val DOMINIO_WHATSAPP = "wa.me"
    private const val PARAMETRO_TEXTO = "text"
    private const val EXTRA_CUERPO_SMS = "sms_body"
    private const val PREFIJO_PAIS_PERU = "51"
    private const val DIGITOS_CELULAR_PERU = 9
    private val PAQUETES_WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")
}
