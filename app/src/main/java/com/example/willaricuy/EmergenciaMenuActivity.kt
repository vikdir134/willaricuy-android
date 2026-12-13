package com.example.willaricuy

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import com.example.willaricuy.alertas.ErrorComunitario
import com.example.willaricuy.alertas.ExtrasAlerta
import com.example.willaricuy.alertas.InstalacionComunitaria
import com.example.willaricuy.alertas.RepositorioAlertasComunitarias
import com.example.willaricuy.alertas.UbicacionComunitaria
import com.example.willaricuy.contactos.ContactoRepository
import com.example.willaricuy.emergencia.Alerta
import com.example.willaricuy.emergencia.AlertaRepository
import com.example.willaricuy.emergencia.DestinatarioAlerta
import com.example.willaricuy.emergencia.FabricaEmergencia
import com.example.willaricuy.emergencia.PosicionUbicacion
import com.example.willaricuy.emergencia.TipoAlerta
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.EjecutorTareas
import com.example.willaricuy.emergencia.util.UbicacionHelper

// Menú principal del Módulo 2 (Emergencia y Contactos): reúne las 4 acciones silenciosas.
class EmergenciaMenuActivity : AppCompatActivity() {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var contactoRepository: ContactoRepository
    private lateinit var alertaRepository: AlertaRepository
    private lateinit var ubicacionHelper: UbicacionHelper
    private lateinit var ubicacionComunitaria: UbicacionComunitaria
    private var buscandoUbicacion = false
    private var emitiendoAlerta = false

    private val solicitudPermisoUbicacion = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> iniciarLlamadaEmergencia() }

    private val permisoUbicacionComunitaria = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (ubicacionComunitaria.tienePermiso() && !quickEscape.estaVisible()) buscarUbicacionComunitaria()
        else if (!quickEscape.estaVisible()) mostrarEstado(R.string.comunidad_ubicacion_permisos)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_emergencia_menu)
        initUi()
        quickEscape.restaurarEstado(savedInstanceState)
        // Emergencia en Inicio usa el mismo marcador 105 que ya tiene este menú.
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_LLAMAR_EMERGENCIA, false)) {
            iniciarLlamadaEmergencia()
        }
    }

    private fun initUi() {
        initVariables()
        initListeners()
        initRecyclerView()
    }

    private fun initVariables() {
        val fabrica = FabricaEmergencia.obtener(this)
        contactoRepository = fabrica.contactos()
        alertaRepository = fabrica.alertas()
        ubicacionHelper = UbicacionHelper(this)
        ubicacionComunitaria = UbicacionComunitaria(this)
        quickEscape = QuickEscapeNavigator(this)
        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.titulo_menu_emergencia)
        findViewById<View>(R.id.botonVolver).visibility = View.VISIBLE
    }

    private fun initListeners() {
        findViewById<View>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<View>(R.id.botonOcultar).setOnClickListener {
            cancelarBusquedaComunitaria()
            quickEscape.mostrar()
        }
        findViewById<View>(R.id.tarjetaLlamarEmergencias).setOnClickListener { pedirPermisoYLlamarEmergencias() }
        findViewById<View>(R.id.tarjetaCompartirUbicacion).setOnClickListener {
            startActivity(Intent(this, CompartirUbicacionActivity::class.java))
        }
        findViewById<View>(R.id.tarjetaContactarConfianza).setOnClickListener { contactarPersonaDeConfianza() }
        findViewById<View>(R.id.tarjetaAlertaComunitaria).setOnClickListener { activarAlertaComunitaria() }
    }

    // Esta pantalla no muestra listas; se conserva el método por el patrón initUi() del curso.
    private fun initRecyclerView() = Unit

    private fun pedirPermisoYLlamarEmergencias() {
        val concedido = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (concedido) iniciarLlamadaEmergencia()
        else solicitudPermisoUbicacion.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun iniciarLlamadaEmergencia() {
        startActivity(Intent(this, LlamadaEmergenciaActivity::class.java).apply {
            putExtra(LlamadaEmergenciaActivity.EXTRA_MODO, LlamadaEmergenciaActivity.MODO_EMERGENCIA)
            putExtra(LlamadaEmergenciaActivity.EXTRA_ES_NUEVA, true)
        })
        if (intent.getBooleanExtra(EXTRA_LLAMAR_EMERGENCIA, false)) {
            finish()
        }
    }

    private fun contactarPersonaDeConfianza() {
        val prioritario = contactoRepository.obtenerPrioritario()
        if (prioritario == null) {
            mostrarDialogoSinContactos()
            return
        }
        startActivity(Intent(this, LlamadaEmergenciaActivity::class.java).apply {
            putExtra(LlamadaEmergenciaActivity.EXTRA_MODO, LlamadaEmergenciaActivity.MODO_CONTACTO)
            putExtra(LlamadaEmergenciaActivity.EXTRA_CONTACTO_ID, prioritario.id)
            putExtra(LlamadaEmergenciaActivity.EXTRA_CONTACTO_NOMBRE, prioritario.nombre)
            putExtra(LlamadaEmergenciaActivity.EXTRA_CONTACTO_TELEFONO, prioritario.telefono)
            putExtra(LlamadaEmergenciaActivity.EXTRA_ES_NUEVA, true)
        })
    }

    private fun activarAlertaComunitaria() {
        if (buscandoUbicacion || emitiendoAlerta) return
        if (BuildConfig.API_COMUNITARIA_URL.isBlank()) {
            mostrarEstado(R.string.comunidad_sin_servidor)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.comunidad_confirmar_envio)
            .setMessage(R.string.comunidad_confirmar_envio_mensaje)
            .setPositiveButton(R.string.comunidad_confirmar_envio) { _, _ ->
                if (ubicacionComunitaria.tienePermiso()) buscarUbicacionComunitaria()
                else permisoUbicacionComunitaria.launch(arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION
                ))
            }
            .setNegativeButton(R.string.cancelar, null)
            .show()
    }

    private fun buscarUbicacionComunitaria() {
        buscandoUbicacion = true
        actualizarAccionComunitaria(R.string.comunidad_buscando_ubicacion)
        ubicacionComunitaria.obtener { posicion ->
            buscandoUbicacion = false
            if (posicion == null) {
                actualizarAccionComunitaria()
                mostrarEstado(R.string.comunidad_ubicacion_no_disponible)
            } else {
                enviarAlertaComunitaria(posicion)
            }
        }
    }

    private fun enviarAlertaComunitaria(posicion: PosicionUbicacion) {
        emitiendoAlerta = true
        actualizarAccionComunitaria(R.string.comunidad_emitiendo)
        val instalacion = InstalacionComunitaria(applicationContext)
        val repositorio = RepositorioAlertasComunitarias.obtener(this)
        // Si falla la conexión, conservo el identificador para que reintentar no duplique la alerta.
        EjecutorTareas.enSegundoPlano({
            repositorio.emitir(posicion, instalacion.solicitudPendiente()).also {
                instalacion.cerrarSolicitud()
            }
        }) { resultado ->
            emitiendoAlerta = false
            if (isFinishing || isDestroyed) return@enSegundoPlano
            actualizarAccionComunitaria()
            if (quickEscape.estaVisible() || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@enSegundoPlano
            resultado.onSuccess { alerta ->
                startActivity(Intent(this, AlertaEmitidaActivity::class.java).putExtra(ExtrasAlerta.ID, alerta.id))
            }.onFailure { error ->
                val mensaje = (error as? ErrorComunitario)?.message ?: getString(R.string.comunidad_error_servidor)
                Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun actualizarAccionComunitaria(mensaje: Int = 0) {
        findViewById<View>(R.id.tarjetaAlertaComunitaria).isEnabled = !buscandoUbicacion && !emitiendoAlerta
        findViewById<TextView>(R.id.textoEstadoEnvioComunitario).apply {
            visibility = if (mensaje == 0) View.GONE else View.VISIBLE
            if (mensaje != 0) setText(mensaje)
        }
    }

    private fun mostrarEstado(mensaje: Int) = Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()

    private fun cancelarBusquedaComunitaria() {
        if (!buscandoUbicacion) return
        ubicacionComunitaria.cancelar()
        buscandoUbicacion = false
        actualizarAccionComunitaria()
    }

    override fun onStop() {
        super.onStop()
        cancelarBusquedaComunitaria()
    }

    private fun mostrarDialogoSinContactos() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sin_contactos_titulo)
            .setMessage(R.string.sin_contactos_mensaje)
            .setPositiveButton(R.string.agregar_contacto_btn) { _, _ ->
                startActivity(Intent(this, ContactosEmergenciaActivity::class.java))
            }
            .setNegativeButton(R.string.cancelar, null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        quickEscape.guardarEstado(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Se conserva este manejo de Atrás para seguir el ejemplo del curso.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }

    companion object {
        const val EXTRA_LLAMAR_EMERGENCIA = "llamar_emergencia"
    }
}
