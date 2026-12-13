package com.example.willaricuy.alertas

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.willaricuy.emergencia.util.EjecutorTareas
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging

internal object NotificacionesComunitarias {
    fun configuradas(contexto: Context): Boolean = runCatching {
        FirebaseApp.getApps(contexto).any { it.name == FirebaseApp.DEFAULT_APP_NAME } ||
            FirebaseApp.initializeApp(contexto.applicationContext) != null
    }.getOrDefault(false)

    fun permitidas(contexto: Context): Boolean {
        val permiso = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val ajustes = contexto.getSharedPreferences("preferenciasWillaricuy", Context.MODE_PRIVATE)
        val canal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            contexto.getSystemService(android.app.NotificationManager::class.java)
                .getNotificationChannel(NotificacionesAlertasService.CANAL)
        } else null
        val canalHabilitado = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            canal?.importance != android.app.NotificationManager.IMPORTANCE_NONE
        return permiso && canalHabilitado && ajustes.getBoolean("notificarAlertas", true) &&
            NotificationManagerCompat.from(contexto).areNotificationsEnabled()
    }

    fun obtenerToken(contexto: Context, alTerminar: (String?) -> Unit) {
        val aplicacion = contexto.applicationContext
        if (!configuradas(aplicacion) || !permitidas(aplicacion)) {
            alTerminar(null)
            return
        }
        val reloj = android.os.Handler(android.os.Looper.getMainLooper())
        var terminado = false
        fun terminar(valor: String?) {
            if (terminado) return
            terminado = true
            reloj.removeCallbacksAndMessages(null)
            alTerminar(valor)
        }
        // Una instalación nueva puede seguir registrándose después de 25 segundos.
        // Reintentar errores transitorios sin invalidar el token ni duplicar la activación.
        fun intentar(numero: Int) {
            if (terminado || !permitidas(aplicacion)) return terminar(null)
            val solicitud = runCatching { FirebaseMessaging.getInstance().token }.getOrNull()
                ?: return terminar(null)
            solicitud.addOnCompleteListener { resultado ->
                if (terminado) return@addOnCompleteListener
                val token = if (resultado.isSuccessful) resultado.result else null
                when {
                    !permitidas(aplicacion) -> terminar(null)
                    !token.isNullOrBlank() -> terminar(token)
                    numero < 2 -> reloj.postDelayed({ intentar(numero + 1) }, 2500L * (numero + 1))
                    else -> terminar(null)
                }
            }
        }
        reloj.postDelayed({ terminar(null) }, 70000L)
        intentar(0)
    }

    fun sincronizarPermiso(contexto: Context) {
        val aplicacion = contexto.applicationContext
        if (!InstalacionComunitaria(aplicacion).participacionVigente()) return
        if (!permitidas(aplicacion)) enviarToken(aplicacion, null)
        else obtenerToken(aplicacion) { token -> if (token != null) enviarToken(aplicacion, token) }
    }

    fun enviarToken(contexto: Context, token: String?) {
        val aplicacion = contexto.applicationContext
        EjecutorTareas.enSegundoPlano {
            val tokenAutorizado = token.takeIf { permitidas(aplicacion) }
            RepositorioAlertasComunitarias.obtener(aplicacion).actualizarTokenFcm(tokenAutorizado)
        }
    }
}
