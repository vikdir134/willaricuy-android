package com.example.willaricuy

import android.content.Intent
import androidx.appcompat.app.AlertDialog
import android.view.View
import com.example.willaricuy.alertas.AlertaComunitaria

class AlertaRecibidaActivity : PantallaAlertasActivity() {
    override val tituloBandeja = R.string.alertas_recibidas_titulo
    override val tituloDetalle = R.string.alerta_recibida_titulo
    override val mensajeVacio = R.string.alertas_recibidas_vacias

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
                pintarDetalle(alerta, getString(R.string.alerta_recibida_pendiente))
                mostrarAccion(accionPrincipal, R.string.alerta_aceptar_ayuda) {
                    guardarCambio(abrirAlAceptar = true) { repositorio.responder(alerta.id, aceptar = true) }
                }
                mostrarAccion(accionSecundaria, R.string.alerta_rechazar_ayuda) {
                    guardarCambio { repositorio.responder(alerta.id, aceptar = false) }
                }
            }
            "ACEPTADA" -> {
                pintarDetalle(alerta, getString(R.string.alerta_recibida_aceptada))
                // Muestro el mapa cuando el servidor confirma la aceptación y entrega la ubicación.
                if (alerta.latitud != null && alerta.longitud != null) {
                    mostrarAccion(accionPrincipal, R.string.mapa_emergencia_ver) { abrirMapa(alerta.id) }
                    if (alerta.comparteZona) {
                        mostrarAccion(accionSecundaria, R.string.zona_retirar) {
                            guardarCambio { repositorio.compartirZona(alerta.id, false) }
                        }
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
