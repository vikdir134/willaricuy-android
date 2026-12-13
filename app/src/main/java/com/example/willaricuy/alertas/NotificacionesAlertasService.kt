package com.example.willaricuy.alertas

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.willaricuy.AlertaRecibidaActivity
import com.example.willaricuy.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.UUID

class NotificacionesAlertasService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        if (InstalacionComunitaria(this).participacionVigente()) {
            NotificacionesComunitarias.enviarToken(applicationContext, token)
        }
    }

    @SuppressLint("MissingPermission")
    override fun onMessageReceived(mensaje: RemoteMessage) {
        if (!InstalacionComunitaria(this).participacionVigente() ||
            !NotificacionesComunitarias.permitidas(this)) return
        val id = mensaje.data["alertaId"] ?: return
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return

        (application as? AvisosEnApp)?.comprobar()
        crearCanal()
        val abrirAlerta = Intent(this, AlertaRecibidaActivity::class.java).apply {
            data = Uri.parse("willaricuy://alertas/$id")
            putExtra(ExtrasAlerta.ID, id)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val accion = PendingIntent.getActivity(this, 0, abrirAlerta, flags)

        // El aviso no muestra ubicación ni detalles de la alerta en la pantalla bloqueada.
        val notificacion = NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_campana_blanco)
            .setContentTitle(getString(R.string.comunidad_notificacion_titulo))
            .setContentText(getString(R.string.comunidad_notificacion_texto))
            .setContentIntent(accion)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setDefaults(0)
            .setSilent(true)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(this).notify(id, 1, notificacion)
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val canal = NotificationChannel(CANAL, getString(R.string.comunidad_notificacion_titulo), NotificationManager.IMPORTANCE_LOW)
        canal.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    companion object {
        private const val CANAL = "avisos_comunitarios"
    }
}
