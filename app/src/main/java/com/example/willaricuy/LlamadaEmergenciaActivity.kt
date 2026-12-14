package com.example.willaricuy

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.willaricuy.contactos.ContactoRepository
import com.example.willaricuy.alertas.ExtrasAlerta
import com.example.willaricuy.emergencia.Alerta
import com.example.willaricuy.emergencia.AlertaRepository
import com.example.willaricuy.emergencia.DestinatarioAlerta
import com.example.willaricuy.emergencia.EstadoAlerta
import com.example.willaricuy.emergencia.FabricaEmergencia
import com.example.willaricuy.emergencia.NivelUbicacion
import com.example.willaricuy.emergencia.TipoAlerta
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.Cronometro
import com.example.willaricuy.emergencia.util.LlamadaHelper
import com.example.willaricuy.emergencia.util.UbicacionHelper

// Panel de respaldo activo mientras la usuaria llama desde la app nativa de Teléfono.
// MODO_EMERGENCIA (105): acciones Ubicación + Contactos. MODO_CONTACTO: Ubicación + Mensaje (WhatsApp).
class LlamadaEmergenciaActivity : AppCompatActivity() {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var alertaRepository: AlertaRepository
    private lateinit var contactoRepository: ContactoRepository
    private lateinit var cronometro: Cronometro
    private lateinit var modo: String

    private lateinit var indicadorEstado: View
    private lateinit var puntoEstado: View
    private lateinit var textoEstadoEmergencia: TextView
    private lateinit var textoCronometro: TextView
    private lateinit var botonPrincipal: Button
    private lateinit var botonAccionSecundaria: ImageButton
    private lateinit var textoAccionSecundaria: TextView

    private var nombreDestino = ""
    private var numeroDestino = ""
    private var alertaActual: Alerta? = null
    private var pendienteAbrirMarcador = false
    private var esRecreacion = false

    private val tipoAlerta: TipoAlerta
        get() = if (modo == MODO_CONTACTO) TipoAlerta.CONTACTO else TipoAlerta.EMERGENCIA

    private val emergenciaActiva: Boolean
        get() = alertaActual?.estaVigente() == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_llamada_emergencia)
        esRecreacion = savedInstanceState != null
        initUi()
        quickEscape.restaurarEstado(savedInstanceState)
    }

    override fun onStart() {
        super.onStart()
        if (modo == MODO_EMERGENCIA && alertaActual != null) {
            // El detalle queda debajo del marcador para mostrar el mapa al volver.
            startActivity(Intent(this, AlertaEmitidaActivity::class.java).apply {
                putExtra(ExtrasAlerta.ID, alertaActual!!.id)
                putExtra(AlertaEmitidaActivity.DESDE_EMERGENCIA, true)
            })
            finish()
            return
        }
        renderEstado()
        if (pendienteAbrirMarcador) {
            pendienteAbrirMarcador = false
            abrirMarcador()
        }
    }

    override fun onStop() {
        cronometro.detener()
        super.onStop()
    }

    private fun initUi() {
        initVariables()
        initListeners()
        initRecyclerView()
    }

    private fun initVariables() {
        val fabrica = FabricaEmergencia.obtener(this)
        alertaRepository = fabrica.alertas()
        contactoRepository = fabrica.contactos()
        quickEscape = QuickEscapeNavigator(this)

        indicadorEstado = findViewById(R.id.indicadorEstado)
        puntoEstado = findViewById(R.id.puntoEstado)
        textoEstadoEmergencia = findViewById(R.id.textoEstadoEmergencia)
        textoCronometro = findViewById(R.id.textoCronometro)
        botonPrincipal = findViewById(R.id.botonPrincipal)
        botonAccionSecundaria = findViewById(R.id.botonAccionSecundaria)
        textoAccionSecundaria = findViewById(R.id.textoAccionSecundaria)
        textoCronometro.text = Cronometro.formatear(0L)
        cronometro = Cronometro { textoCronometro.text = it }

        modo = intent.getStringExtra(EXTRA_MODO) ?: MODO_EMERGENCIA
        require(modo == MODO_EMERGENCIA || modo == MODO_CONTACTO) { "Modo de llamada desconocido: $modo" }
        configurarSegunModo()

        // Si ya hay una alerta vigente se reutiliza: el cronómetro sigue calculándose desde su creadaEn.
        val esNueva = intent.getBooleanExtra(EXTRA_ES_NUEVA, false)
        val existente = alertasVigentes().firstOrNull {
            modo != MODO_EMERGENCIA || System.currentTimeMillis() - it.creadaEn < 3_600_000L
        }
        alertaActual = existente ?: if (esNueva && !esRecreacion) crearAlerta() else null
        pendienteAbrirMarcador = esNueva && !esRecreacion && alertaActual != null
    }

    private fun initListeners() {
        findViewById<Button>(R.id.botonAbrirMarcador).setOnClickListener { abrirMarcador() }
        findViewById<ImageButton>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.botonUbicacion).setOnClickListener { abrirUbicacionCompartida() }
        botonAccionSecundaria.setOnClickListener { accionSecundaria() }
        botonPrincipal.setOnClickListener { accionBotonPrincipal() }
    }

    // Esta pantalla no usa listas; se conserva el método por el patrón initUi() del curso.
    private fun initRecyclerView() = Unit

    private fun configurarSegunModo() {
        when (modo) {
            MODO_EMERGENCIA -> configurarModoEmergencia()
            MODO_CONTACTO -> configurarModoContacto()
        }
    }

    private fun configurarModoEmergencia() {
        nombreDestino = getString(R.string.servicios_emergencia_titulo)
        numeroDestino = getString(R.string.numero_emergencia)
        findViewById<TextView>(R.id.textoNombreLlamada).text = nombreDestino
        findViewById<TextView>(R.id.textoSubtituloLlamada).setText(R.string.servicios_emergencia_subtitulo)
        botonAccionSecundaria.setImageResource(R.drawable.ic_contactos)
        botonAccionSecundaria.contentDescription = getString(R.string.accion_ver_contactos)
        textoAccionSecundaria.setText(R.string.accion_ver_contactos)
    }

    private fun configurarModoContacto() {
        nombreDestino = intent.getStringExtra(EXTRA_CONTACTO_NOMBRE) ?: getString(R.string.opcion_contactar_confianza)
        numeroDestino = intent.getStringExtra(EXTRA_CONTACTO_TELEFONO) ?: ""
        findViewById<TextView>(R.id.textoNombreLlamada).text = nombreDestino
        findViewById<TextView>(R.id.textoSubtituloLlamada).text = numeroDestino
        findViewById<View>(R.id.anilloAvatar).setBackgroundResource(R.drawable.anillo_avatar_azul)
        findViewById<View>(R.id.circuloAvatar).setBackgroundResource(R.drawable.fondo_circulo_azul)
        findViewById<ImageView>(R.id.iconoAvatar).visibility = View.GONE
        findViewById<TextView>(R.id.textoInicialAvatar).apply {
            visibility = View.VISIBLE
            text = nombreDestino.take(1).uppercase()
        }
        botonAccionSecundaria.setImageResource(R.drawable.ic_mensaje)
        botonAccionSecundaria.contentDescription = getString(R.string.mensaje_boton)
        textoAccionSecundaria.setText(R.string.mensaje_boton)
    }

    // ---- Alertas ----

    // El almacén local solo guarda una alerta "activa" (otra pantalla puede desplazarla),
    // por eso también se buscan en el historial local las que sigan vigentes.
    // Primero la más reciente: es la alerta en curso; las más viejas serían restos de intentos anteriores.
    private fun alertasVigentes(): List<Alerta> =
        (listOfNotNull(alertaRepository.obtenerActiva()) + alertaRepository.obtenerHistorial())
            .filter { it.tipo == tipoAlerta && it.estaVigente() && esDeEsteDestino(it) }
            .distinctBy { it.id }
            .sortedByDescending { it.creadaEn }

    private fun esDeEsteDestino(alerta: Alerta): Boolean =
        modo == MODO_EMERGENCIA || alerta.destinatarios.any { it.telefono == numeroDestino }

    private fun crearAlerta(): Alerta {
        val nivel = UbicacionHelper(this).nivelDisponible()
        val destinatarios = when (modo) {
            MODO_CONTACTO -> destinatarioDelContacto(nivel)
            else -> contactoRepository.obtenerTodos().map { DestinatarioAlerta(it, nivel) }
        }
        return alertaRepository.crear(Alerta.nueva(tipoAlerta, destinatarios), null)
    }

    private fun destinatarioDelContacto(nivel: NivelUbicacion): List<DestinatarioAlerta> {
        if (numeroDestino.isBlank()) return emptyList()
        val idContacto = intent.getStringExtra(EXTRA_CONTACTO_ID)?.takeIf { it.isNotBlank() } ?: numeroDestino
        return listOf(
            DestinatarioAlerta(idContacto, nombreDestino.ifBlank { numeroDestino }, numeroDestino, nivelUbicacion = nivel)
        )
    }

    // ---- Acciones ----

    private fun abrirUbicacionCompartida() {
        startActivity(Intent(this, CompartirUbicacionActivity::class.java))
    }

    private fun accionSecundaria() {
        when (modo) {
            MODO_EMERGENCIA -> startActivity(Intent(this, ContactosEmergenciaActivity::class.java))
            MODO_CONTACTO -> abrirWhatsApp()
        }
    }

    private fun abrirWhatsApp() {
        val abierto = LlamadaHelper.abrirWhatsApp(this, numeroDestino, getString(R.string.mensaje_pedir_ayuda))
        if (!abierto) Toast.makeText(this, R.string.error_sin_mensajeria, Toast.LENGTH_LONG).show()
    }

    private fun abrirMarcador() {
        val abierto = LlamadaHelper.abrirMarcador(this, numeroDestino)
        if (!abierto) Toast.makeText(this, R.string.error_sin_marcador, Toast.LENGTH_LONG).show()
    }

    private fun accionBotonPrincipal() {
        if (emergenciaActiva) confirmarDetencion() else iniciarNuevaEmergencia()
    }

    private fun confirmarDetencion() {
        AlertDialog.Builder(this)
            .setTitle(R.string.confirmar_detener_titulo)
            .setMessage(R.string.confirmar_detener_mensaje)
            .setPositiveButton(R.string.si_detener) { _, _ -> detenerEmergencia() }
            .setNegativeButton(R.string.seguir_aqui, null)
            .show()
    }

    // Finaliza la alerta en curso y cualquier otra vigente del mismo tipo, para que no "reviva" al volver.
    private fun detenerEmergencia() {
        (listOfNotNull(alertaActual) + alertasVigentes())
            .distinctBy { it.id }
            .forEach { alertaRepository.terminar(it, EstadoAlerta.FINALIZADA) }
        renderEstado()
    }

    // Crea una alerta nueva (cronómetro en 00:00) y relanza el marcador nativo.
    private fun iniciarNuevaEmergencia() {
        alertaActual = crearAlerta()
        renderEstado()
        abrirMarcador()
    }

    // ---- Presentación del estado ----

    private fun renderEstado() {
        if (emergenciaActiva) renderEmergenciaActiva() else renderEmergenciaDetenida()
    }

    private fun renderEmergenciaActiva() {
        alertaActual?.let { cronometro.iniciarDesde(it.creadaEn) }
        textoEstadoEmergencia.setText(R.string.estado_emergencia_activa)
        textoEstadoEmergencia.setTextColor(ContextCompat.getColor(this, R.color.coral_oscuro))
        indicadorEstado.setBackgroundResource(R.drawable.fondo_aviso_coral)
        puntoEstado.setBackgroundResource(R.drawable.fondo_circulo_coral)
        botonPrincipal.setText(R.string.detener_emergencia)
        botonPrincipal.setTextColor(ContextCompat.getColor(this, R.color.blanco))
        botonPrincipal.setBackgroundResource(R.drawable.fondo_boton_coral)
    }

    private fun renderEmergenciaDetenida() {
        cronometro.detener()
        textoEstadoEmergencia.setText(R.string.estado_emergencia_detenida)
        textoEstadoEmergencia.setTextColor(ContextCompat.getColor(this, R.color.turquesa_oscuro))
        indicadorEstado.setBackgroundResource(R.drawable.fondo_pill_segura)
        puntoEstado.setBackgroundResource(R.drawable.ic_punto_verde)
        botonPrincipal.setText(textoBotonDetenido())
        botonPrincipal.setTextColor(ContextCompat.getColor(this, R.color.turquesa_oscuro))
        botonPrincipal.setBackgroundResource(R.drawable.fondo_boton_detener)
    }

    private fun textoBotonDetenido(): Int = when (modo) {
        MODO_CONTACTO -> R.string.contactar_nuevamente
        else -> R.string.llamar_a_emergencias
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
        const val EXTRA_MODO = "extraModoLlamada"
        const val EXTRA_CONTACTO_ID = "extraContactoId"
        const val EXTRA_CONTACTO_NOMBRE = "extraContactoNombre"
        const val EXTRA_CONTACTO_TELEFONO = "extraContactoTelefono"
        const val EXTRA_ES_NUEVA = "extraEsAlertaNueva"
        const val MODO_EMERGENCIA = "EMERGENCIA"
        const val MODO_CONTACTO = "CONTACTO"
    }
}
