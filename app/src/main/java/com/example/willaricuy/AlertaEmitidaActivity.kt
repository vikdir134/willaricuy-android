package com.example.willaricuy

import android.Manifest
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.example.willaricuy.alertas.PanelSeguridad
import com.example.willaricuy.alertas.PuntoMapa
import com.example.willaricuy.alertas.UbicacionComunitaria
import com.example.willaricuy.alertas.AlertaComunitaria

class AlertaEmitidaActivity : PantallaAlertasActivity() {
    override val tituloBandeja = R.string.alertas_emitidas_titulo
    override val tituloDetalle = R.string.alerta_emitida_titulo
    override val mensajeVacio = R.string.alertas_emitidas_vacias

    private val mapa by lazy { findViewById<PanelSeguridad>(R.id.mapaSeguridad) }
    private val botonVivo by lazy { findViewById<Button>(R.id.botonEnVivo) }
    private val gps by lazy { UbicacionComunitaria(this) }
    private val relojGps = Handler(Looper.getMainLooper())
    private var enVivo = false
    private var iniciada: String? = null
    private val permisos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (gps.tienePermiso() && !quickEscape.estaVisible()) iniciarActualizacion()
        else Toast.makeText(this, R.string.sin_permiso_ubicacion, Toast.LENGTH_LONG).show()
    }

    override fun initUi() {
        super.initUi()
        findViewById<View>(R.id.botonOcultar).setOnClickListener {
            detenerActualizacion()
            mapa.limpiar()
            quickEscape.mostrar()
        }
    }

    private fun confirmarActualizacion() {
        AlertDialog.Builder(this)
            .setTitle(R.string.mapa_iniciar)
            .setMessage(R.string.mapa_detalle_vivo)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.mapa_iniciar) { _, _ ->
                if (gps.tienePermiso()) iniciarActualizacion()
                else permisos.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }.show()
    }

    private fun iniciarActualizacion() {
        val id = idAlerta ?: return
        if (quickEscape.estaVisible() || isFinishing || isDestroyed) return
        if (!gps.tienePermiso()) return detenerActualizacion()
        enVivo = true
        botonVivo.setText(R.string.mapa_detener)
        gps.obtener { posicion ->
            if (!enVivo || quickEscape.estaVisible() || id != idAlerta) return@obtener
            if (posicion == null) {
                Toast.makeText(this, R.string.mapa_actualizacion_error, Toast.LENGTH_LONG).show()
            } else {
                guardarCambio { repositorio.actualizarPosicion(id, posicion) }
            }
        }
        relojGps.postDelayed(::iniciarActualizacion, 20_000)
    }

    private fun detenerActualizacion() {
        enVivo = false
        relojGps.removeCallbacksAndMessages(null)
        gps.cancelar()
        botonVivo.setText(R.string.mapa_iniciar)
    }

    override fun limpiarContenido() {
        super.limpiarContenido()
        if (enVivo) iniciada = null
        detenerActualizacion()
        botonVivo.visibility = View.GONE
        mapa.limpiar()
    }

    override fun buscarLista() = repositorio.emitidas()

    override fun mostrarDetalle(alerta: AlertaComunitaria) {
        val destinatarios = alerta.destinatarios ?: 0
        val activada = alerta.estado == "ACTIVA"
        val resumen = when {
            !activada -> getString(R.string.alerta_concluida)
            destinatarios == 0 -> getString(R.string.alerta_emitida_sin_receptores)
            else -> getString(R.string.alerta_emitida_resumen, destinatarios, alerta.aceptadas ?: 0)
        }
        pintarDetalle(alerta, resumen)
        if (!activada || alerta.latitud == null || alerta.longitud == null || quickEscape.estaVisible()) {
            detenerActualizacion()
            botonVivo.visibility = View.GONE
            mapa.limpiar()
            if (!activada) return
        } else {
            mapa.mostrar(PuntoMapa(alerta.latitud, alerta.longitud, false), alerta.ayudantes,
                precisa = alerta.encuentro, hora = alerta.actualizadaEn)
            if (alerta.encuentro && iniciada != alerta.id && gps.tienePermiso()) {
                iniciada = alerta.id
                iniciarActualizacion()
            }
            mostrarAccion(botonVivo, if (enVivo) R.string.mapa_detener else R.string.mapa_iniciar) {
                if (enVivo) detenerActualizacion() else confirmarActualizacion()
            }
            mostrarAccion(accionPrincipal, R.string.mapa_emergencia_ver) { abrirMapa(alerta.id, enVivo) }
        }
        mostrarAccion(accionSecundaria, R.string.alerta_cancelar_envio) { confirmarCancelacion(alerta.id) }
    }

    // Solicito confirmación para evitar cancelar la ayuda por tocar el botón sin querer.
    private fun confirmarCancelacion(id: String) {
        detenerActualizacion()
        AlertDialog.Builder(this)
            .setTitle(R.string.alerta_cancelar_pregunta)
            .setMessage(R.string.alerta_cancelar_descripcion)
            .setNegativeButton(R.string.alerta_mantener_activa, null)
            .setPositiveButton(R.string.alerta_cancelar_envio) { _, _ ->
                guardarCambio { repositorio.cancelar(id) }
            }
            .show()
    }
}
