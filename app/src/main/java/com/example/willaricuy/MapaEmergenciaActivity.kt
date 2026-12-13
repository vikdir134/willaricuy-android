package com.example.willaricuy

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.alertas.ExtrasAlerta
import com.example.willaricuy.alertas.PanelSeguridad
import com.example.willaricuy.alertas.AlertaComunitaria
import com.example.willaricuy.alertas.UbicacionComunitaria
import com.example.willaricuy.alertas.PuntoMapa
import com.example.willaricuy.alertas.RepositorioAlertasComunitarias
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.EjecutorTareas
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone


class MapaEmergenciaActivity : AppCompatActivity() {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var repositorio: RepositorioAlertasComunitarias
    private lateinit var panel: PanelSeguridad
    private lateinit var retirar: Button
    private val gps by lazy { UbicacionComunitaria(this) }
    private var propio: PuntoMapa? = null
    private var buscando = false
    private var siguienteGps = 0L
    private var ultima: AlertaComunitaria? = null
    private var ciclo = 0
    private lateinit var mensaje: TextView
    private lateinit var titulo: TextView
    private lateinit var botonExterno: Button
    private lateinit var botonReintentar: Button
    private var puntoActual: PuntoMapa? = null
    private var consultando = false
    private var esperandoMapaExterno = false
    private var numeroConsulta = 0
    private var venceUbicacionEn = 0L

    private val reloj = Handler(Looper.getMainLooper())
    private val ocultarUbicacion = Runnable {
        val vencida = System.currentTimeMillis() >= venceUbicacionEn
        borrarUbicacion()
        if (vencida) mostrarMensaje(R.string.mapa_emergencia_bloqueado)
        else mostrarMensaje(R.string.mapa_emergencia_revalidar, conReintento = true)
    }
    private val recarga = object : Runnable {
        override fun run() {
            consultarUbicacion()
            reloj.postDelayed(this, INTERVALO_REVISAR)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_mapa_emergencia)
        initUi()
        quickEscape.restaurarEstado(savedInstanceState)
    }

    private fun initUi() {
        quickEscape = QuickEscapeNavigator(this)
        repositorio = RepositorioAlertasComunitarias.obtener(this)
        panel = findViewById(R.id.mapaSeguridad)
        retirar = findViewById(R.id.botonRetirarGps)
        retirar.setOnClickListener {
            val id = ultima?.id ?: return@setOnClickListener
            detenerGps()
            val secuencia = ++numeroConsulta
            consultando = true
            retirar.isEnabled = false
            EjecutorTareas.enSegundoPlano({ repositorio.compartirZona(id, false) }) { resultado ->
                if (secuencia != numeroConsulta || isDestroyed || isFinishing) return@enSegundoPlano
                consultando = false
                retirar.isEnabled = true
                if (resultado.isSuccess) finish()
                else Toast.makeText(this, "No se pudo confirmar el retiro. Vuelve a intentarlo.", Toast.LENGTH_LONG).show()
            }
        }
        findViewById<View>(R.id.botonOcultar).setOnClickListener {
            ++numeroConsulta
            consultando = false
            borrarUbicacion()
            quickEscape.mostrar()
        }
        mensaje = findViewById(R.id.mensajeMapaEmergencia)
        titulo = findViewById(R.id.tituloUbicacionMapa)
        botonExterno = findViewById(R.id.botonMapaExterno)
        botonReintentar = findViewById(R.id.botonReintentarMapa)

        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.mapa_emergencia_titulo)
        findViewById<View>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            contentDescription = getString(R.string.alerta_volver)
            setOnClickListener { finish() }
        }
        botonExterno.setOnClickListener {
            esperandoMapaExterno = true
            consultarUbicacion()
        }
        botonReintentar.setOnClickListener { consultarUbicacion(reintentar = true) }
    }

    override fun onResume() {
        super.onResume()
        mostrarMensaje(R.string.alerta_abriendo)
        consultarUbicacion()
        reloj.postDelayed(recarga, INTERVALO_REVISAR)
    }

    override fun onPause() {
        reloj.removeCallbacks(recarga)
        ++numeroConsulta
        consultando = false
        borrarUbicacion()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        quickEscape.guardarEstado(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Permite usar Atrás para regresar de la vista discreta.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }

    // Consulto el permiso cada vez que abro el mapa y mientras permanece visible.
    private fun consultarUbicacion(reintentar: Boolean = false) {
        if (quickEscape.estaVisible()) return
        val id = intent.getStringExtra(ExtrasAlerta.ID)
        if (id.isNullOrBlank()) {
            mostrarMensaje(R.string.mapa_emergencia_bloqueado)
            return
        }
        if (consultando) return
        consultando = true
        botonReintentar.isEnabled = false
        val numero = ++numeroConsulta

        EjecutorTareas.enSegundoPlano({ repositorio.detalle(id) }) { resultado ->
            if (isDestroyed || isFinishing || numero != numeroConsulta) return@enSegundoPlano
            consultando = false
            botonReintentar.isEnabled = true
            resultado.onSuccess { alerta ->
                val latitud = alerta.latitud
                val longitud = alerta.longitud
                val permitido = alerta.respuesta == null || alerta.respuesta == "ACEPTADA"
                val vencimiento = leerVencimiento(alerta.expiraEn)
                if (alerta.estado != "ACTIVA" || !permitido || latitud == null ||
                    longitud == null || vencimiento <= System.currentTimeMillis()
                ) {
                    borrarUbicacion()
                    mostrarMensaje(R.string.mapa_emergencia_bloqueado)
                } else {
                    val abrirExterno = esperandoMapaExterno
                    esperandoMapaExterno = false
                    val punto = PuntoMapa(latitud, longitud, alerta.respuesta == "ACEPTADA" && !alerta.gpsMutuo)
                    if (reintentar) panel.limpiar()
                    mostrarMapa(alerta, punto)
                    programarOcultamiento(vencimiento)
                    if (abrirExterno) abrirMapaExterno()
                }
            }.onFailure {
                borrarUbicacion()
                mostrarMensaje(R.string.alerta_error_consulta, conReintento = true)
            }
        }
    }

    // Oculto el punto al vencer la alerta o si paso demasiado tiempo sin validar el acceso.
    private fun programarOcultamiento(vencimiento: Long) {
        venceUbicacionEn = vencimiento
        reloj.removeCallbacks(ocultarUbicacion)
        val restante = (vencimiento - System.currentTimeMillis()).coerceIn(0L, VIGENCIA_CONSULTA)
        reloj.postDelayed(ocultarUbicacion, restante)
    }

    private fun leerVencimiento(fecha: String): Long {
        val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        formato.timeZone = TimeZone.getTimeZone("UTC")
        formato.isLenient = false
        return runCatching { formato.parse(fecha)?.time }.getOrNull() ?: 0L
    }

    private fun mostrarMapa(alerta: AlertaComunitaria, punto: PuntoMapa) {
        ultima = alerta
        puntoActual = punto
        val receptor = alerta.respuesta != null
        titulo.text = when {
            alerta.gpsMutuo -> "Ubicación de quien pidió ayuda"
            receptor -> getString(R.string.mapa_emergencia_zona)
            else -> getString(R.string.mapa_emergencia_propia)
        }
        titulo.visibility = View.VISIBLE
        mensaje.visibility = View.GONE
        botonReintentar.visibility = View.GONE
        botonExterno.visibility = View.VISIBLE
        retirar.visibility = if (alerta.gpsMutuo) View.VISIBLE else View.GONE
        retirar.isEnabled = true
        panel.mostrar(punto, if (receptor) null else alerta.ayudantes,
            precisa = !punto.aproximado, hora = alerta.actualizadaEn, receptor = receptor,
            miPunto = if (alerta.gpsMutuo) propio else null)
        if (alerta.gpsMutuo || (!receptor && alerta.encuentro && intent.getBooleanExtra("actualizarGps", false))) {
            actualizarGps(alerta.id)
        } else detenerGps()
    }

    private fun actualizarGps(id: String) {
        if (buscando || android.os.SystemClock.elapsedRealtime() < siguienteGps) return
        siguienteGps = android.os.SystemClock.elapsedRealtime() + 15000L
        if (!gps.tienePermiso()) {
            mostrarMensaje(R.string.mapa_actualizacion_error)
            return
        }
        val turno = ciclo
        buscando = true
        gps.obtener { posicion ->
            if (turno != ciclo || quickEscape.estaVisible()) return@obtener
            if (posicion == null) {
                buscando = false
                mostrarMensaje(R.string.mapa_actualizacion_error)
                return@obtener
            }
            propio = PuntoMapa(posicion.latitud, posicion.longitud, false)
            val punto = puntoActual
            val alerta = ultima
            if (punto != null && alerta?.gpsMutuo == true) {
                panel.mostrar(punto, precisa = true, hora = alerta.actualizadaEn, receptor = true, miPunto = propio)
            }
            EjecutorTareas.enSegundoPlano({ repositorio.actualizarPosicion(id, posicion) }) { resultado ->
                if (turno != ciclo || isDestroyed || isFinishing) return@enSegundoPlano
                buscando = false
                if (resultado.isFailure) mostrarMensaje(R.string.mapa_actualizacion_error)
            }
        }
    }

    private fun detenerGps() {
        ciclo++
        gps.cancelar()
        buscando = false
        propio = null
        siguienteGps = 0L
    }

    private fun borrarUbicacion() {
        reloj.removeCallbacks(ocultarUbicacion)
        detenerGps()
        esperandoMapaExterno = false
        ultima = null
        puntoActual = null
        titulo.visibility = View.GONE
        panel.limpiar()
        retirar.visibility = View.GONE
        botonExterno.visibility = View.GONE
        botonReintentar.visibility = View.GONE
    }

    private fun mostrarMensaje(recurso: Int, conReintento: Boolean = false) {
        mensaje.setText(recurso)
        mensaje.visibility = View.VISIBLE
        botonReintentar.visibility = if (conReintento) View.VISIBLE else View.GONE
    }

    private fun abrirMapaExterno() {
        val punto = puntoActual ?: return
        val alerta = ultima ?: return
        val destinos = if (alerta.encuentro && alerta.respuesta == null) alerta.ayudantes else emptyList()
        fun abrir(p: PuntoMapa) {
            if (ultima?.id != alerta.id || System.currentTimeMillis() >= venceUbicacionEn) return
            val posicion = "${p.latitud},${p.longitud}"
            abrirEnOtraApp(Uri.parse("geo:$posicion?q=$posicion"))
        }
        if (destinos.isEmpty()) abrir(punto)
        else AlertDialog.Builder(this).setTitle("Abrir en mapas")
            .setItems((listOf("Mi ubicación") + destinos.indices.map { "Ayudante ${it + 1}" }).toTypedArray()) { _, i ->
                if (i == 0) abrir(punto)
                else if (ultima === alerta) destinos[i-1].let { abrir(PuntoMapa(it.latitud, it.longitud, false)) }
                else Toast.makeText(this, "El mapa ha cambiado. Vuelve a seleccionar el punto.", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun abrirEnOtraApp(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.mapa_emergencia_sin_app, Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val INTERVALO_REVISAR = 5_000L
        const val VIGENCIA_CONSULTA = 15_000L
    }
}
