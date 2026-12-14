package com.example.willaricuy

import android.Manifest
import android.os.Handler
import android.os.Looper
import android.view.View
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import com.example.willaricuy.alertas.ServicioEmergencia
import com.example.willaricuy.alertas.ServicioEmergencia.Fase
import com.example.willaricuy.emergencia.FabricaEmergencia
import com.example.willaricuy.emergencia.EstadoAlerta
import com.example.willaricuy.emergencia.util.LlamadaHelper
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

    private val emergencia get() = intent.getBooleanExtra(DESDE_EMERGENCIA, false) && idAlerta != null
    private var pedirAlVolver = false
    private var atendida = false
    private var buscandoMapaLocal = false
    private val permisoEmergencia = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (gps.tienePermiso() && !quickEscape.estaVisible()) iniciarEnvio()
        else consultar()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!emergencia) return
        val id = idAlerta ?: return
        pedirAlVolver = savedInstanceState?.getBoolean("pedirAlVolver") ?: !gps.tienePermiso()
        atendida = savedInstanceState?.getBoolean("atendida") == true || ServicioEmergencia.confirmada(this, id)
        if (atendida) pedirAlVolver = false
        ServicioEmergencia.estado.observe(this) {
            if (it.id == id && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) consultar()
        }
        if (savedInstanceState == null) {
            // El servicio se solicita desde la pantalla visible antes de abrir Teléfono.
            // Nunca esperamos un resultado de GPS, permisos o red para mostrar el 105.
            abrirMarcador = true
        }
    }

    private var abrirMarcador = false

    override fun onStart() {
        super.onStart()
        if (abrirMarcador) {
            abrirMarcador = false
            if (!atendida && gps.tienePermiso()) iniciarEnvio()
            if (!LlamadaHelper.abrirMarcador(this, getString(R.string.numero_emergencia))) {
                Toast.makeText(this, R.string.error_sin_marcador, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && pedirAlVolver && !quickEscape.estaVisible() && !isFinishing) {
            pedirAlVolver = false
            iniciarEnvio()
        }
    }

    private fun iniciarEnvio() {
        val id = idAlerta ?: return
        if (quickEscape.estaVisible()) return
        if (gps.tienePermiso()) ServicioEmergencia.iniciar(this, id)
        else permisoEmergencia.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("pedirAlVolver", pedirAlVolver)
        outState.putBoolean("atendida", atendida)
        super.onSaveInstanceState(outState)
    }

    override fun consultar(conIndicador: Boolean) {
        if (!emergencia || atendida) return super.consultar(conIndicador)
        if (quickEscape.estaVisible()) return
        val fase = ServicioEmergencia.estado.value?.takeIf { it.id == idAlerta }?.fase
        if (fase == Fase.CONFIRMADA) {
            atendida = true
            mapa.limpiar()
            gps.cancelar()
            buscandoMapaLocal = false
            accionPrincipal.visibility = View.GONE
            return super.consultar(true)
        }
        mostrarMensaje(when (fase) {
            Fase.GPS -> R.string.emergencia_preparando
            Fase.ENVIANDO -> R.string.emergencia_enviando
            Fase.SIN_GPS -> R.string.emergencia_sin_gps
            else -> if (!gps.tienePermiso()) R.string.emergencia_permiso else R.string.emergencia_sin_confirmar
        })
        if (fase == Fase.GPS || fase == Fase.ENVIANDO) {
            accionPrincipal.visibility = View.GONE
        } else {
            mostrarAccion(accionPrincipal, R.string.emergencia_reintentar) { iniciarEnvio() }
        }
        // El mapa local es útil incluso sin respuesta del servidor. No implica que se haya enviado.
        if (fase != Fase.GPS && gps.tienePermiso() && !buscandoMapaLocal && mapa.visibility != View.VISIBLE) {
            buscandoMapaLocal = true
            gps.obtener { ubicacion ->
                buscandoMapaLocal = false
                if (!atendida && !quickEscape.estaVisible() && ubicacion != null) {
                    mapa.mostrar(PuntoMapa(ubicacion.latitud, ubicacion.longitud, false))
                }
            }
        }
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
        buscandoMapaLocal = false
        if (enVivo) iniciada = null
        detenerActualizacion()
        botonVivo.visibility = View.GONE
        mapa.limpiar()
    }

    override fun buscarLista() = repositorio.emitidas()

    override fun mostrarDetalle(alerta: AlertaComunitaria) {
        val destinatarios = alerta.destinatarios ?: 0
        val activada = alerta.estado == "ACTIVA"
        if (!activada) {
            val locales = FabricaEmergencia.obtener(this).alertas()
            (listOfNotNull(locales.obtenerActiva()) + locales.obtenerHistorial())
                .firstOrNull { it.id == alerta.id && it.estaVigente() }
                ?.let { locales.terminar(it, EstadoAlerta.FINALIZADA) }
        }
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
    companion object {
        const val DESDE_EMERGENCIA = "desde_emergencia"
    }
}
