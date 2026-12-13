package com.example.willaricuy

import android.Manifest
import com.example.willaricuy.alertas.PanelSeguridad
import com.example.willaricuy.alertas.PuntoMapa
import com.example.willaricuy.alertas.UbicacionComunitaria
import android.widget.Toast
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.contactos.ContactoEmergencia
import com.example.willaricuy.emergencia.FabricaEmergencia
import com.example.willaricuy.emergencia.PosicionUbicacion
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.LlamadaHelper
import com.example.willaricuy.emergencia.util.MotivoFalloUbicacion
import com.example.willaricuy.emergencia.util.UbicacionHelper
import com.example.willaricuy.emergencia.util.UbicacionListener

class CompartirUbicacionActivity : AppCompatActivity(), UbicacionListener {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var ubicacion: UbicacionHelper
    private lateinit var lista: LinearLayout
    private lateinit var estado: TextView
    private val fabrica by lazy { FabricaEmergencia.obtener(this) }
    private var seleccionado: ContactoEmergencia? = null
    private var buscando = false
    private var confirmacion: AlertDialog? = null
    private val reloj = Handler(Looper.getMainLooper())
    private val agotarEspera = Runnable {
        detenerBusqueda()
        estado.setText(R.string.ubicacion_sin_posicion_reciente)
    }

    private val gpsMapa by lazy { UbicacionComunitaria(this) }
    private val panel by lazy { findViewById<PanelSeguridad>(R.id.mapaSeguridad) }
    private val permisoMapa = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (gpsMapa.tienePermiso()) consultarZona()
        else Toast.makeText(this, R.string.sin_permiso_ubicacion, Toast.LENGTH_LONG).show()
    }

    private fun consultarZona() {
        if (quickEscape.estaVisible()) return
        findViewById<Button>(R.id.consultarZona).setText(R.string.esperando_ubicacion)
        gpsMapa.obtener { posicion ->
            findViewById<Button>(R.id.consultarZona).setText(R.string.mapa_consultar)
            if (quickEscape.estaVisible()) return@obtener
            if (posicion != null) panel.mostrar(PuntoMapa(posicion.latitud, posicion.longitud, false))
            else Toast.makeText(this, R.string.ubicacion_sin_posicion_reciente, Toast.LENGTH_LONG).show()
        }
    }

    private fun ocultarMapa() {
        gpsMapa.cancelar()
        panel.limpiar()
        findViewById<Button>(R.id.consultarZona).setText(R.string.mapa_consultar)
    }

    private val permisos = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (seleccionado == null) return@registerForActivityResult
        if (ubicacion.tienePermiso()) iniciarBusqueda() else alFallar(MotivoFalloUbicacion.SIN_PERMISO)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_compartir_ubicacion)
        ubicacion = UbicacionHelper(this)
        quickEscape = QuickEscapeNavigator(this)
        quickEscape.restaurarEstado(savedInstanceState)
        lista = findViewById(R.id.listaDestinatarios)
        estado = findViewById(R.id.textoEstadoGps)
        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.titulo_compartir_ubicacion)
        findViewById<View>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            setOnClickListener { finish() }
        }
        findViewById<View>(R.id.botonOcultar).setOnClickListener {
            confirmacion?.dismiss()
            detenerBusqueda()
            estado.text = ""
            ocultarMapa()
            quickEscape.mostrar()
        }
        findViewById<Button>(R.id.botonAgregarContactoUbicacion).setOnClickListener {
            startActivity(Intent(this, ContactosEmergenciaActivity::class.java))
        }
        findViewById<Button>(R.id.consultarZona).setOnClickListener {
            if (gpsMapa.tienePermiso()) consultarZona()
            else permisoMapa.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
        seleccionado = savedInstanceState?.getString("contactoPermiso")?.let { id ->
            fabrica.contactos().obtenerTodos().firstOrNull { it.id == id }
        }
    }

    override fun onResume() {
        super.onResume()
        mostrarContactos()
    }

    private fun mostrarContactos() {
        lista.removeAllViews()
        if (!fabrica.privacidadProvider.compartirUbicacionContactos()) {
            estado.setText(R.string.habilitar_ubicacion_perfil)
            return
        }
        val contactos = fabrica.contactos().obtenerTodos()
        if (contactos.isEmpty()) estado.setText(R.string.sin_contactos_para_compartir)
        contactos.forEach { contacto ->
            val boton = Button(this, null, androidx.appcompat.R.attr.buttonStyle)
            boton.text = getString(R.string.ubicacion_elegir_contacto, contacto.nombre)
            boton.isEnabled = seleccionado == null
            boton.setOnClickListener {
                seleccionado = contacto
                mostrarContactos()
                if (ubicacion.tienePermiso()) iniciarBusqueda() else {
                    permisos.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
            }
            lista.addView(boton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun iniciarBusqueda() {
        if (quickEscape.estaVisible() || !fabrica.privacidadProvider.compartirUbicacionContactos()) {
            detenerBusqueda()
            return
        }
        buscando = true
        estado.setText(R.string.esperando_ubicacion)
        reloj.postDelayed(agotarEspera, 20_000L)
        ubicacion.iniciar(this)
    }

    override fun alRecibirPosicion(posicion: PosicionUbicacion) {
        val contacto = seleccionado ?: return
        if (!buscando || System.currentTimeMillis() - posicion.capturadaEn !in 0..EDAD_MAXIMA_MS) return
        detenerBusqueda()
        estado.text = ""
        if (quickEscape.estaVisible() || !fabrica.privacidadProvider.compartirUbicacionContactos()) return
        confirmacion = AlertDialog.Builder(this)
            .setTitle(getString(R.string.ubicacion_elegir_contacto, contacto.nombre))
            .setMessage(R.string.ubicacion_confirmar_mensaje)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.ubicacion_abrir_mensaje) { _, _ ->
                abrirMensaje(contacto, posicion)
            }.show()
    }

    private fun abrirMensaje(contacto: ContactoEmergencia, posicion: PosicionUbicacion) {
        if (!fabrica.privacidadProvider.compartirUbicacionContactos()) {
            estado.setText(R.string.habilitar_ubicacion_perfil)
            return
        }
        if (System.currentTimeMillis() - posicion.capturadaEn !in 0..EDAD_MAXIMA_MS) {
            estado.setText(R.string.ubicacion_sin_posicion_reciente)
            return
        }
        val mensaje = getString(R.string.ubicacion_texto_mensaje, posicion.enlaceMapa())
        estado.setText(if (LlamadaHelper.abrirWhatsApp(this, contacto.telefono, mensaje)) {
            R.string.ubicacion_confirmar_en_app
        } else R.string.error_sin_mensajeria)
    }

    override fun alFallar(motivo: MotivoFalloUbicacion) {
        detenerBusqueda()
        estado.setText(when (motivo) {
            MotivoFalloUbicacion.SIN_PERMISO -> R.string.sin_permiso_ubicacion
            MotivoFalloUbicacion.SIN_PROVEEDOR -> R.string.sin_proveedor_ubicacion
            MotivoFalloUbicacion.ERROR -> R.string.error_ubicacion
        })
    }

    private fun detenerBusqueda() {
        seleccionado = null
        buscando = false
        reloj.removeCallbacks(agotarEspera)
        ubicacion.detener()
        mostrarContactos()
    }

    override fun onStop() {
        ocultarMapa()
        super.onStop()
        confirmacion?.dismiss()
        if (buscando) {
            detenerBusqueda()
            estado.text = ""
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        quickEscape.guardarEstado(outState)
        if (!buscando) outState.putString("contactoPermiso", seleccionado?.id)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Conserva la vista discreta al volver.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }

    companion object {
        private const val EDAD_MAXIMA_MS = 120_000L
    }
}
