package com.example.willaricuy.alertas

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.willaricuy.R
import com.example.willaricuy.emergencia.util.EjecutorTareas

// Una sola muestra y un envío mientras Teléfono está al frente. No se guarda GPS en el estado.
class ServicioEmergencia : Service() {
    internal enum class Fase { GPS, ENVIANDO, CONFIRMADA, SIN_GPS, SIN_CONFIRMAR }
    internal data class Estado(val id: String, val fase: Fase)
    private val gps by lazy { UbicacionComunitaria(this) }
    private var solicitud: String? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(ExtrasAlerta.ID) ?: return START_NOT_STICKY
        if (solicitud == id) return START_NOT_STICKY
        solicitud = id
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val canal = NotificationChannel(CANAL, getString(R.string.emergencia_servicio),
                    NotificationManager.IMPORTANCE_LOW)
                getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
            }
            val aviso = NotificationCompat.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_campana_blanco)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.emergencia_proceso))
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setOngoing(true).setSilent(true).build()
            startForeground(1051, aviso)
            if (!gps.tienePermiso()) finalizar(id, Fase.SIN_GPS)
            else gps.obtener { posicion ->
                if (solicitud != id) return@obtener
                if (posicion == null) return@obtener finalizar(id, Fase.SIN_GPS)
                progreso.value = Estado(id, Fase.ENVIANDO)
                val repositorio = RepositorioAlertasComunitarias.obtener(applicationContext)
                EjecutorTareas.enSegundoPlano({ repositorio.emitir(posicion, id) }) { resultado ->
                    if (solicitud == id) finalizar(id, if (resultado.isSuccess) Fase.CONFIRMADA else Fase.SIN_CONFIRMAR)
                }
            }
        } catch (_: RuntimeException) {
            finalizar(id, Fase.SIN_GPS)
        }
        return START_NOT_STICKY
    }

    private fun finalizar(id: String, fase: Fase) {
        solicitud = null
        if (fase == Fase.CONFIRMADA) {
            getSharedPreferences(CANAL, MODE_PRIVATE).edit().putString("confirmada", id).apply()
        }
        progreso.value = Estado(id, fase)
        stopSelf()
    }

    override fun onDestroy() {
        gps.cancelar()
        solicitud?.let { progreso.value = Estado(it, Fase.SIN_CONFIRMAR) }
        solicitud = null
        super.onDestroy()
    }

    companion object {
        private const val CANAL = "solicitudes_en_curso"
        private val progreso = MutableLiveData<Estado>()
        internal val estado: LiveData<Estado> get() = progreso

        internal fun confirmada(contexto: Context, id: String) =
            contexto.getSharedPreferences(CANAL, Context.MODE_PRIVATE).getString("confirmada", null) == id

        internal fun iniciar(contexto: Context, id: String) {
            val anterior = progreso.value
            if (anterior?.id == id && anterior.fase in listOf(Fase.GPS, Fase.ENVIANDO, Fase.CONFIRMADA)) return
            progreso.value = Estado(id, Fase.GPS)
            try {
                ContextCompat.startForegroundService(contexto, Intent(contexto, ServicioEmergencia::class.java)
                    .putExtra(ExtrasAlerta.ID, id))
            } catch (_: RuntimeException) {
                progreso.value = Estado(id, Fase.SIN_GPS)
            }
        }
    }
}
