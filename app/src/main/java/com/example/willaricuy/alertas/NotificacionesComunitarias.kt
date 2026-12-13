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
    fun configuradas(contexto: Context): Boolean = FirebaseApp.getApps(contexto).isNotEmpty()

    fun permitidas(contexto: Context): Boolean {
        val permiso = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val ajustes = contexto.getSharedPreferences("preferenciasWillaricuy", Context.MODE_PRIVATE)
        return permiso && ajustes.getBoolean("notificarAlertas", true) &&
            NotificationManagerCompat.from(contexto).areNotificationsEnabled()
    }

    fun obtenerToken(contexto: Context, alTerminar: (String?) -> Unit) {
        val aplicacion = contexto.applicationContext
        if (!configuradas(aplicacion) || !permitidas(aplicacion)) {
            alTerminar(null)
            return
        }
        FirebaseMessaging.getInstance().token.addOnCompleteListener { resultado ->
            alTerminar(if (resultado.isSuccessful && permitidas(aplicacion)) resultado.result else null)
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
