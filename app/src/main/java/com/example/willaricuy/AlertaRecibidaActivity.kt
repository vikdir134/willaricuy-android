package com.example.willaricuy

import android.content.Intent
import androidx.appcompat.app.AlertDialog
import android.view.View
import android.widget.Toast
import com.example.willaricuy.alertas.UbicacionComunitaria
import androidx.activity.result.contract.ActivityResultContracts
import com.example.willaricuy.alertas.AlertaComunitaria

class AlertaRecibidaActivity : PantallaAlertasActivity() {
    override val tituloBandeja = R.string.alertas_recibidas_titulo
    override val tituloDetalle = R.string.alerta_recibida_titulo
    override val mensajeVacio = R.string.alertas_recibidas_vacias

    private val gps by lazy { UbicacionComunitaria(this) }
    private var solicitudGps: String? = null
    private val permisos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val id = solicitudGps ?: return@registerForActivityResult
        if (gps.tienePermiso()) aceptarConGps(id)
        else Toast.makeText(this, R.string.comunidad_ubicacion_permisos, Toast.LENGTH_LONG).show()
    }

    private fun confirmarGps(id: String) {
        AlertDialog.Builder(this).setTitle("Compartir GPS para ayudar")
            .setMessage("Tú y quien pidió ayuda podrán ver sus puntos GPS. Solo esa persona verá el tuyo. Se actualizará con el mapa abierto y quedará el último punto al salir. Puedes dejar de compartir o esperar a que termine la alerta. El mapa consulta la zona en OpenStreetMap.")
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton("Aceptar y compartir") { _, _ ->
                solicitudGps = id
                if (gps.tienePermiso()) aceptarConGps(id)
                else permisos.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION))
            }.show()
    }

    private fun aceptarConGps(id: String) {
        if (idAlerta != id || quickEscape.estaVisible()) return
        Toast.makeText(this, R.string.comunidad_buscando_ubicacion, Toast.LENGTH_SHORT).show()
        accionPrincipal.isEnabled = false
        accionSecundaria.isEnabled = false
        gps.obtener { punto ->
            if (isFinishing || isDestroyed || idAlerta != id || quickEscape.estaVisible()) return@obtener
            accionPrincipal.isEnabled = true
            accionSecundaria.isEnabled = true
            if (punto == null) Toast.makeText(this, R.string.comunidad_ubicacion_no_disponible, Toast.LENGTH_LONG).show()
            else guardarCambio(abrirAlAceptar = true) { repositorio.responder(id, aceptar = true, punto = punto) }
        }
    }

    override fun onPause() {
        gps.cancelar()
        super.onPause()
    }

    override fun initUi() {
        super.initUi()
        findViewById<View>(R.id.botonParticipacionComunitaria).setOnClickListener {
            startActivity(Intent(this, ParticipacionComunitariaActivity::class.java))
        }
        findViewById<View>(R.id.botonMisAlertas).setOnClickListener {
            startActivity(Intent(this, AlertaEmitidaActivity::class.java))
        }
    }

    override fun actualizarAccesosBandeja(esBandeja: Boolean) {
        findViewById<View>(R.id.opcionesBandejaComunitaria).visibility =
            if (esBandeja) View.VISIBLE else View.GONE
    }

    override fun buscarLista() = repositorio.recibidas()

    override fun mostrarDetalle(alerta: AlertaComunitaria) {
        if (alerta.estado != "ACTIVA") {
            pintarDetalle(alerta, getString(R.string.alerta_concluida))
            return
        }

        when (alerta.respuesta) {
            "PENDIENTE" -> {
                pintarDetalle(alerta, if (alerta.encuentro) "Acepta y comparte tu GPS para ver el punto de la persona que pidió ayuda." else getString(R.string.alerta_recibida_pendiente))
                mostrarAccion(accionPrincipal, R.string.alerta_aceptar_ayuda) {
                    if (alerta.encuentro) confirmarGps(alerta.id)
                    else guardarCambio(abrirAlAceptar = true) { repositorio.responder(alerta.id, aceptar = true) }
                }
                mostrarAccion(accionSecundaria, R.string.alerta_rechazar_ayuda) {
                    guardarCambio { repositorio.responder(alerta.id, aceptar = false) }
                }
            }
            "ACEPTADA" -> {
                pintarDetalle(alerta, if (alerta.gpsMutuo) "Estás compartiendo tu último punto GPS con quien pidió ayuda. Abre el mapa para actualizarlo." else getString(R.string.alerta_recibida_aceptada))
                // Muestro el mapa cuando el servidor confirma la aceptación y entrega la ubicación.
                if (alerta.latitud != null && alerta.longitud != null) {
                    mostrarAccion(accionPrincipal, R.string.mapa_emergencia_ver) { abrirMapa(alerta.id) }
                    if (alerta.comparteZona) {
                        mostrarAccion(accionSecundaria, if (alerta.gpsMutuo) R.string.gps_retirar else R.string.zona_retirar) {
                            guardarCambio { repositorio.compartirZona(alerta.id, false) }
                        }
                    } else if (alerta.encuentro) {
                        mostrarAccion(accionSecundaria, R.string.gps_reanudar) { confirmarGps(alerta.id) }
                    } else {
                        mostrarAccion(accionSecundaria, R.string.zona_compartir) {
                            AlertDialog.Builder(this)
                                .setTitle(R.string.zona_compartir)
                                .setMessage(R.string.zona_consentimiento)
                                .setNegativeButton(R.string.cancelar, null)
                                .setPositiveButton(R.string.zona_compartir) { _, _ ->
                                    guardarCambio { repositorio.compartirZona(alerta.id, true) }
                                }.show()
                        }
                    }
                }
            }
            "RECHAZADA" -> pintarDetalle(alerta, getString(R.string.alerta_recibida_rechazada))
            else -> pintarDetalle(alerta, getString(R.string.alerta_concluida))
        }
    }
}
