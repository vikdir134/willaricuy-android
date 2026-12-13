package com.example.willaricuy

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.willaricuy.contactos.ContactoRepository
import com.example.willaricuy.emergencia.Alerta
import com.example.willaricuy.emergencia.AlertaRepository
import com.example.willaricuy.emergencia.AlertaRepositorySimulado
import com.example.willaricuy.emergencia.DestinatarioAdapter
import com.example.willaricuy.emergencia.DestinatarioAlerta
import com.example.willaricuy.emergencia.EstadoAlerta
import com.example.willaricuy.emergencia.FabricaEmergencia
import com.example.willaricuy.emergencia.NivelUbicacion
import com.example.willaricuy.emergencia.PosicionUbicacion
import com.example.willaricuy.emergencia.TipoAlerta
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.Cronometro
import com.example.willaricuy.emergencia.util.MotivoFalloUbicacion
import com.example.willaricuy.emergencia.util.UbicacionHelper
import com.example.willaricuy.emergencia.util.UbicacionListener

// Compartir ubicación en tiempo real hasta 24h, con estado por contacto y opción de detener.
class CompartirUbicacionActivity : AppCompatActivity(), UbicacionListener {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var contactoRepository: ContactoRepository
    private lateinit var alertaRepository: AlertaRepository
    private lateinit var ubicacionHelper: UbicacionHelper
    private lateinit var cronometro: Cronometro
    private lateinit var listaDestinatarios: RecyclerView
    private lateinit var adapter: DestinatarioAdapter
    private var alertaActual: Alerta? = null

    private var comparticionActiva = false

    // Solo es true mientras la usuaria fue a registrar su primer contacto: es el único caso
    // en que onResume() puede iniciar la compartición por sí solo.
    private var esperandoPrimerContacto = false

    // La usuaria pulsó "Detener compartición" (alerta CANCELADA). Se conserva al recrear la pantalla
    // (por ejemplo al rotar) para que no se vuelva a activar el envío sin que ella lo pida.
    private var detenidaManualmente = false

    private val solicitudPermisoUbicacion = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (ubicacionHelper.tienePermiso() && comparticionActiva) iniciarUbicacion()
        else mostrarEstadoGps(R.string.sin_permiso_ubicacion)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_compartir_ubicacion)
        detenidaManualmente = savedInstanceState?.getBoolean(CLAVE_DETENIDA_MANUALMENTE) == true
        initUi()
        quickEscape.restaurarEstado(savedInstanceState)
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
        quickEscape = QuickEscapeNavigator(this)
        listaDestinatarios = findViewById(R.id.listaDestinatarios)
        val textoCronometro = findViewById<TextView>(R.id.textoCronometroUbicacion)
        textoCronometro.text = Cronometro.formatear(0L)
        cronometro = Cronometro { textoCronometro.text = it }
        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.titulo_compartir_ubicacion)
        findViewById<View>(R.id.botonVolver).visibility = View.VISIBLE
    }

    private fun initListeners() {
        findViewById<View>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<Button>(R.id.botonDetenerComparticion).setOnClickListener { detenerComparticion() }
    }

    private fun initRecyclerView() {
        adapter = DestinatarioAdapter()
        listaDestinatarios.layoutManager = LinearLayoutManager(this)
        listaDestinatarios.adapter = adapter
        if (detenidaManualmente && contactoRepository.obtenerTodos().isNotEmpty()) {
            restaurarEstadoDetenido()
        } else {
            iniciarComparticion()
        }
    }

    override fun onResume() {
        super.onResume()
        if (esperandoPrimerContacto && contactoRepository.obtenerTodos().isNotEmpty()) {
            iniciarComparticion()
        }
    }

    private fun iniciarComparticion() {
        if (!FabricaEmergencia.obtener(this).privacidadProvider.compartirUbicacionContactos()) {
            comparticionActiva = false
            findViewById<TextView>(R.id.textoEstadoVivo).setText(R.string.ubicacion_privada)
            findViewById<TextView>(R.id.textoVigenciaUbicacion).setText(R.string.habilitar_ubicacion_perfil)
            findViewById<Button>(R.id.botonDetenerComparticion).isEnabled = false
            return
        }
        findViewById<Button>(R.id.botonDetenerComparticion).isEnabled = true
        val contactos = contactoRepository.obtenerTodos()
        if (contactos.isEmpty()) {
            mostrarSinContactos()
            return
        }
        esperandoPrimerContacto = false
        detenidaManualmente = false
        comparticionActiva = true
        findViewById<View>(R.id.textoSinContactos).visibility = View.GONE
        listaDestinatarios.visibility = View.VISIBLE
        if (alertaRepository is AlertaRepositorySimulado) {
            // La vista previa no necesita GPS ni debe desplazar una emergencia activa.
            findViewById<TextView>(R.id.textoEstadoVivo).setText(R.string.ubicacion_local)
            findViewById<TextView>(R.id.textoVigenciaUbicacion).setText(R.string.aviso_ubicacion_local)
            findViewById<Button>(R.id.botonDetenerComparticion).setText(R.string.detener_vista_previa)
            adapter.marcarDetenida(false)
            adapter.actualizar(contactos.map { DestinatarioAlerta(it, NivelUbicacion.APROXIMADA) })
            return
        }
        crearOReusarAlerta()
        adapter.marcarDetenida(false)
        adapter.actualizar(alertaActual?.destinatarios.orEmpty())

        val textoVivo = findViewById<TextView>(R.id.textoEstadoVivo)
        textoVivo.setText(R.string.esperando_ubicacion)
        textoVivo.setTextColor(ContextCompat.getColor(this, R.color.coral_oscuro))
        findViewById<TextView>(R.id.textoVigenciaUbicacion).setText(R.string.vigencia_ubicacion)
        findViewById<Button>(R.id.botonDetenerComparticion).setText(R.string.detener_comparticion)
        alertaActual?.let { cronometro.iniciarDesde(it.creadaEn) }
        solicitarUbicacion()
    }

    private fun mostrarSinContactos() {
        esperandoPrimerContacto = true
        comparticionActiva = false
        alertaActual = null
        cronometro.detener()
        findViewById<View>(R.id.textoSinContactos).visibility = View.VISIBLE
        listaDestinatarios.visibility = View.GONE
        findViewById<View>(R.id.textoEstadoGps).visibility = View.GONE
        mostrarTextosDetenida(R.string.sin_contactos_para_compartir, R.string.agregar_contacto_btn)
        adapter.marcarDetenida(false)
        adapter.actualizar(emptyList())
    }

    private fun crearOReusarAlerta() {
        val activa = alertaRepository.obtenerActiva()
        alertaActual = if (activa != null && activa.tipo == TipoAlerta.UBICACION) {
            activa
        } else {
            val nivel = ubicacionHelper.nivelDisponible()
            val destinatarios = contactoRepository.obtenerTodos().map { DestinatarioAlerta(it, nivel) }
            alertaRepository.crear(Alerta.nueva(TipoAlerta.UBICACION, destinatarios), null)
        }
    }

    private fun solicitarUbicacion() {
        if (ubicacionHelper.tienePermiso()) iniciarUbicacion()
        else solicitudPermisoUbicacion.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    private fun iniciarUbicacion() {
        findViewById<View>(R.id.textoEstadoGps).visibility = View.VISIBLE
        ubicacionHelper.iniciar(this)
    }

    override fun alRecibirPosicion(posicion: PosicionUbicacion) {
        if (!comparticionActiva) return
        if (!FabricaEmergencia.obtener(this).privacidadProvider.compartirUbicacionContactos()) {
            detenerPorUsuaria()
            findViewById<Button>(R.id.botonDetenerComparticion).isEnabled = false
            return
        }
        val alerta = alertaActual ?: return
        findViewById<TextView>(R.id.textoEstadoVivo).setText(R.string.ubicacion_obtenida)
        findViewById<View>(R.id.textoEstadoGps).visibility = View.GONE
        alertaRepository.enviarPosicion(alerta, posicion)
        adapter.actualizar(alertaRepository.actualizarEstadosEnvio(alerta))
    }

    override fun alFallar(motivo: MotivoFalloUbicacion) {
        when (motivo) {
            MotivoFalloUbicacion.SIN_PERMISO -> mostrarEstadoGps(R.string.sin_permiso_ubicacion)
            MotivoFalloUbicacion.SIN_PROVEEDOR -> mostrarEstadoGps(R.string.sin_proveedor_ubicacion)
            MotivoFalloUbicacion.ERROR -> mostrarEstadoGps(R.string.error_ubicacion)
        }
    }

    private fun mostrarEstadoGps(@StringRes mensaje: Int) {
        findViewById<TextView>(R.id.textoEstadoGps).apply {
            visibility = View.VISIBLE
            setText(mensaje)
        }
    }

    private fun detenerComparticion() {
        if (contactoRepository.obtenerTodos().isEmpty()) {
            esperandoPrimerContacto = true
            startActivity(Intent(this, ContactosEmergenciaActivity::class.java))
            return
        }
        if (comparticionActiva) detenerPorUsuaria() else iniciarComparticion()
    }

    private fun detenerPorUsuaria() {
        comparticionActiva = false
        detenidaManualmente = true
        alertaActual?.let { alertaRepository.terminar(it, EstadoAlerta.CANCELADA) }
        ubicacionHelper.detener()
        cronometro.detener()
        adapter.marcarDetenida(true)
        mostrarTextosDetenida(R.string.ubicacion_detenida_aviso, R.string.compartir_nuevamente)
    }

    // Pantalla recreada después de una detención manual: se muestra detenida, sin reiniciar el envío.
    private fun restaurarEstadoDetenido() {
        comparticionActiva = false
        val destinatarios = contactoRepository.obtenerTodos()
            .map { DestinatarioAlerta(it, NivelUbicacion.APROXIMADA) }
        adapter.marcarDetenida(true)
        adapter.actualizar(destinatarios)
        mostrarTextosDetenida(R.string.ubicacion_detenida_aviso, R.string.compartir_nuevamente)
    }

    private fun mostrarTextosDetenida(@StringRes aviso: Int, @StringRes textoBoton: Int) {
        val textoVivo = findViewById<TextView>(R.id.textoEstadoVivo)
        textoVivo.setText(R.string.ubicacion_detenida_titulo)
        textoVivo.setTextColor(ContextCompat.getColor(this, R.color.texto_secundario))
        findViewById<TextView>(R.id.textoVigenciaUbicacion).setText(aviso)
        findViewById<Button>(R.id.botonDetenerComparticion).setText(textoBoton)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        quickEscape.guardarEstado(outState)
        outState.putBoolean(CLAVE_DETENIDA_MANUALMENTE, detenidaManualmente)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        ubicacionHelper.detener()
        cronometro.detener()
        super.onDestroy()
    }

    @Deprecated("Se conserva este manejo de Atrás para seguir el ejemplo del curso.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }

    companion object {
        private const val CLAVE_DETENIDA_MANUALMENTE = "detenidaManualmente"
    }
}
