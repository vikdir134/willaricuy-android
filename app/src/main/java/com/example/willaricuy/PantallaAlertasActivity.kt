package com.example.willaricuy

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.alertas.AlertaComunitaria
import com.example.willaricuy.alertas.ErrorComunitario
import com.example.willaricuy.alertas.ExtrasAlerta
import com.example.willaricuy.alertas.RepositorioAlertasComunitarias
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.EjecutorTareas
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// Comparto el diseño y la recarga entre las alertas que envío y las que recibo.
abstract class PantallaAlertasActivity : AppCompatActivity() {
    protected lateinit var repositorio: RepositorioAlertasComunitarias
    protected lateinit var accionPrincipal: Button
    protected lateinit var accionSecundaria: Button
    protected lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var detalle: View
    private lateinit var mensaje: TextView
    private lateinit var lista: LinearLayout
    private lateinit var actualizar: Button

    protected val idAlerta: String?
        get() = intent.getStringExtra(ExtrasAlerta.ID)?.takeIf { it.isNotBlank() }

    protected abstract val tituloBandeja: Int
    protected abstract val tituloDetalle: Int
    protected abstract val mensajeVacio: Int

    private var consultando = false
    private var guardando = false
    private var numeroConsulta = 0
    private val reloj = Handler(Looper.getMainLooper())
    private val recarga = object : Runnable {
        override fun run() {
            consultar()
            reloj.postDelayed(this, INTERVALO_REVISAR)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_alertas_comunitarias)
        initUi()
        quickEscape.restaurarEstado(savedInstanceState)
    }

    protected open fun initUi() {
        repositorio = RepositorioAlertasComunitarias.obtener(this)
        quickEscape = QuickEscapeNavigator(this)
        detalle = findViewById(R.id.contenidoAlertaComunitaria)
        mensaje = findViewById(R.id.mensajeAlertaComunitaria)
        lista = findViewById(R.id.listaAlertasComunitarias)
        actualizar = findViewById(R.id.botonActualizarAlertaComunitaria)
        accionPrincipal = findViewById(R.id.botonAccionAlertaComunitaria)
        accionSecundaria = findViewById(R.id.botonCerrarAlertaComunitaria)

        findViewById<View>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            contentDescription = getString(R.string.alerta_volver)
            setOnClickListener { finish() }
        }
        actualizar.setOnClickListener { consultar(conIndicador = true) }
        mostrarEncabezado()
    }

    override fun onResume() {
        super.onResume()
        consultar(conIndicador = true)
        reloj.postDelayed(recarga, INTERVALO_REVISAR)
    }

    override fun onPause() {
        reloj.removeCallbacks(recarga)
        ++numeroConsulta
        consultando = false
        guardando = false
        limpiarContenido()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ++numeroConsulta
        consultando = false
        guardando = false
        limpiarContenido()
        mostrarEncabezado()
        consultar(conIndicador = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        quickEscape.guardarEstado(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Permite usar Atrás para regresar de la vista discreta.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }

    private fun mostrarEncabezado() {
        findViewById<TextView>(R.id.tituloEncabezado)
            .setText(if (idAlerta == null) tituloBandeja else tituloDetalle)
        actualizarAccesosBandeja(idAlerta == null)
    }

    protected open fun actualizarAccesosBandeja(esBandeja: Boolean) = Unit

    protected abstract fun buscarLista(): List<AlertaComunitaria>

    protected abstract fun mostrarDetalle(alerta: AlertaComunitaria)

    protected open fun consultar(conIndicador: Boolean = false) {
        val indicador = if (conIndicador) R.string.alerta_abriendo else null
        val id = idAlerta
        if (id == null) {
            ejecutar(indicador, R.string.alerta_error_consulta, ::buscarLista, ::mostrarLista)
        } else {
            ejecutar(indicador, R.string.alerta_error_consulta, { repositorio.detalle(id) }, ::mostrarDetalle)
        }
    }

    protected fun guardarCambio(abrirAlAceptar: Boolean = false, tarea: () -> AlertaComunitaria) {
        ejecutar(
            R.string.alerta_guardando,
            R.string.alerta_error_cambio,
            tarea,
            { alerta ->
                mostrarDetalle(alerta)
                if (abrirAlAceptar && !quickEscape.estaVisible() && alerta.estado == "ACTIVA" &&
                    alerta.respuesta == "ACEPTADA" && alerta.latitud != null && alerta.longitud != null) {
                    abrirMapa(alerta.id)
                }
            },
            esCambio = true
        )
    }

    // Ejecuto las consultas fuera de la pantalla y bloqueo los botones mientras guardo.
    private fun <T> ejecutar(
        indicador: Int?,
        error: Int,
        tarea: () -> T,
        alCargar: (T) -> Unit,
        esCambio: Boolean = false
    ) {
        if (guardando || (consultando && !esCambio)) return
        consultando = true
        guardando = esCambio
        val numero = ++numeroConsulta
        actualizar.isEnabled = false
        accionPrincipal.isEnabled = false
        accionSecundaria.isEnabled = false
        if (indicador != null) mostrarMensaje(indicador)

        EjecutorTareas.enSegundoPlano(tarea) { resultado ->
            if (isDestroyed || isFinishing || numero != numeroConsulta) return@enSegundoPlano
            consultando = false
            guardando = false
            actualizar.isEnabled = true
            accionPrincipal.isEnabled = true
            accionSecundaria.isEnabled = true
            resultado.onSuccess(alCargar).onFailure {
                limpiarContenido()
                val codigo = (it as? ErrorComunitario)?.codigo
                mostrarMensaje(
                    when {
                        BuildConfig.API_COMUNITARIA_URL.isBlank() -> R.string.comunidad_sin_servidor
                        codigo == 403 || codigo == 404 || codigo == 410 -> R.string.alerta_no_disponible
                        codigo == 409 -> R.string.alerta_cambio_estado
                        else -> error
                    }
                )
            }
        }
    }

    private fun mostrarLista(alertas: List<AlertaComunitaria>) {
        limpiarContenido()
        if (alertas.isEmpty()) mostrarMensaje(mensajeVacio)

        alertas.forEach { alerta ->
            val fila = layoutInflater.inflate(R.layout.item_alerta_comunitaria, lista, false)
            fila.findViewById<TextView>(R.id.resumenFilaAlerta).text = getString(
                R.string.alerta_fila_resumen,
                getString(estadoVisible(alerta)),
                fechaVisible(alerta.creadaEn)
            )
            fila.setOnClickListener {
                startActivity(Intent(this, javaClass).putExtra(ExtrasAlerta.ID, alerta.id))
            }
            lista.addView(fila)
        }
    }

    protected fun pintarDetalle(alerta: AlertaComunitaria, resumen: String) {
        mensaje.visibility = View.GONE
        accionPrincipal.visibility = View.GONE
        accionSecundaria.visibility = View.GONE
        lista.removeAllViews()
        detalle.visibility = View.VISIBLE
        findViewById<TextView>(R.id.estadoAlertaComunitaria).setText(estadoVisible(alerta))
        findViewById<TextView>(R.id.resumenAlertaComunitaria).text = resumen
        val vencimiento = findViewById<TextView>(R.id.vencimientoAlertaComunitaria)
        vencimiento.text = getString(R.string.alerta_fecha_vencimiento, fechaVisible(alerta.expiraEn))
        vencimiento.visibility = if (alerta.estado == "ACTIVA") View.VISIBLE else View.GONE
    }

    protected fun mostrarAccion(boton: Button, texto: Int, accion: () -> Unit) {
        boton.setText(texto)
        boton.visibility = View.VISIBLE
        boton.setOnClickListener { accion() }
    }

    protected fun abrirMapa(id: String, actualizarGps: Boolean = false) {
        startActivity(Intent(this, MapaEmergenciaActivity::class.java).putExtra(ExtrasAlerta.ID, id).putExtra("actualizarGps", actualizarGps))
    }

    protected fun mostrarMensaje(recurso: Int) {
        mensaje.setText(recurso)
        mensaje.visibility = View.VISIBLE
    }

    protected open fun limpiarContenido() {
        detalle.visibility = View.GONE
        mensaje.visibility = View.GONE
        accionPrincipal.visibility = View.GONE
        accionSecundaria.visibility = View.GONE
        lista.removeAllViews()
    }

    private fun estadoVisible(alerta: AlertaComunitaria): Int = when (alerta.estado) {
        "CANCELADA" -> R.string.alerta_estado_cancelada
        "FINALIZADA" -> R.string.alerta_estado_finalizada
        "EXPIRADA" -> R.string.alerta_estado_expirada
        else -> when (alerta.respuesta) {
            "ACEPTADA" -> R.string.alerta_estado_aceptada
            "RECHAZADA" -> R.string.alerta_estado_rechazada
            "PENDIENTE" -> R.string.alerta_estado_pendiente
            else -> R.string.alerta_estado_activa
        }
    }

    // El servidor devuelve UTC y la pantalla presenta la hora del teléfono.
    private fun fechaVisible(fecha: String): String {
        val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        formato.timeZone = TimeZone.getTimeZone("UTC")
        val instante = runCatching { formato.parse(fecha.take(19)) }.getOrNull() ?: return fecha
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale("es", "PE")).format(instante)
    }

    private companion object {
        const val INTERVALO_REVISAR = 5_000L
    }
}
