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
        val solicitud = runCatching { FirebaseMessaging.getInstance().token }.getOrNull()
            ?: return alTerminar(null)
        val reloj = android.os.Handler(android.os.Looper.getMainLooper())
        var terminado = false
        val vencer = Runnable { terminado = true; alTerminar(null) }
        reloj.postDelayed(vencer, 25000)
        solicitud.addOnCompleteListener { resultado ->
            if (!terminado) {
                reloj.removeCallbacks(vencer)
                alTerminar(if (resultado.isSuccessful && permitidas(aplicacion)) resultado.result else null)
            }
        }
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
