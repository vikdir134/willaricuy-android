package com.example.willaricuy.cuenta

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.ContactosEmergenciaActivity
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import com.example.willaricuy.emergencia.EmergenciaPreferences
import com.example.willaricuy.emergencia.util.EjecutorTareas
import com.example.willaricuy.privacidad.PinManager

// Asistente local y opcional: nunca condiciona el acceso al inicio a una cuenta o a Internet.
class ConfiguracionInicialActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta
    private lateinit var sesiones: SesionManager
    private lateinit var cuenta: CuentaRepository
    private lateinit var pin: PinManager
    private var paso = BIENVENIDA
    private var ocupado = false

    private val progreso by lazy { getSharedPreferences(ARCHIVO, MODE_PRIVATE) }
    private val preferencias by lazy { getSharedPreferences("preferenciasWillaricuy", MODE_PRIVATE) }
    private val paneles = intArrayOf(R.id.inicialBienvenida, R.id.inicialCuenta, R.id.inicialContactos, R.id.inicialPrivacidad)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (completada(this)) { finish(); return }
        setContentView(R.layout.activity_configuracion_inicial)
        vistaDiscreta = VistaDiscreta(this)
        sesiones = SesionManager.obtener(this)
        cuenta = CuentaRepository(applicationContext)
        pin = PinManager(this)
        paso = progreso.getInt("paso", BIENVENIDA).coerceIn(BIENVENIDA, PRIVACIDAD)

        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.inicial_encabezado)
        findViewById<View>(R.id.botonVolver).setOnClickListener { retroceder() }
        findViewById<View>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }
        findViewById<View>(R.id.inicialSaltar).setOnClickListener { finalizar(false) }
        findViewById<View>(R.id.inicialComenzar).setOnClickListener {
            irA(if (sesiones.cuenta() == null) CUENTA else CONTACTOS)
        }
        findViewById<View>(R.id.inicialRegistro).setOnClickListener { abrirCuenta(CuentaActivity.REGISTRO) }
        findViewById<View>(R.id.inicialLogin).setOnClickListener { abrirCuenta(CuentaActivity.LOGIN) }
        findViewById<View>(R.id.inicialInvitado).setOnClickListener { irA(CONTACTOS) }
        findViewById<View>(R.id.inicialGestionarContactos).setOnClickListener {
            if (!ocupado) startActivity(Intent(this, ContactosEmergenciaActivity::class.java))
        }
        findViewById<View>(R.id.inicialRespaldar).setOnClickListener { confirmarRespaldo() }
        findViewById<View>(R.id.inicialRecuperar).setOnClickListener { confirmarRecuperacion() }
        findViewById<View>(R.id.inicialContinuarContactos).setOnClickListener { irA(PRIVACIDAD) }
        findViewById<View>(R.id.inicialPin).setOnClickListener { if (!ocupado) pin.editar(this) { actualizarEstado() } }
        findViewById<View>(R.id.inicialProbarDiscreta).setOnClickListener { vistaDiscreta.mostrar() }
        findViewById<View>(R.id.inicialFinalizar).setOnClickListener { finalizar(true) }

        findViewById<CheckBox>(R.id.inicialUbicacion).isChecked = preferencias.getBoolean("compartirUbicacion", true)
        findViewById<CheckBox>(R.id.inicialHistorial).isChecked = preferencias.getBoolean("guardarHistorial", true)
        renderizar()
        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    override fun onResume() {
        super.onResume()
        if (!::sesiones.isInitialized) return
        // Tanto registro como login reutilizan CuentaActivity. Al volver, una sesión válida
        // confirma el éxito; cancelar el formulario no hace avanzar al siguiente paso.
        if (paso == CUENTA && sesiones.cuenta() != null && !vistaDiscreta.estaVisible()) {
            irA(CONTACTOS)
        } else actualizarEstado()
    }

    private fun abrirCuenta(modo: String) {
        if (!ocupado) startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", modo)
            .putExtra(CuentaActivity.EXTRA_CONFIGURACION_INICIAL, true))
    }

    private fun irA(nuevoPaso: Int) {
        if (ocupado) return
        paso = nuevoPaso
        progreso.edit().putInt("paso", paso).apply()
        renderizar()
        findViewById<ScrollView>(R.id.inicialScroll).scrollTo(0, 0)
    }

    private fun renderizar() {
        paneles.forEachIndexed { i, id -> findViewById<View>(id).visibility = if (i == paso) View.VISIBLE else View.GONE }
        findViewById<TextView>(R.id.inicialPaso).text = getString(R.string.inicial_paso, paso + 1, paneles.size)
        findViewById<ProgressBar>(R.id.inicialProgreso).progress = paso + 1
        findViewById<View>(R.id.botonVolver).visibility = if (paso == BIENVENIDA) View.GONE else View.VISIBLE
        actualizarEstado()
    }

    private fun actualizarEstado() {
        val usuario = sesiones.cuenta()?.usuario
        val cantidad = EmergenciaPreferences(this).obtenerContactos().size
        findViewById<TextView>(R.id.inicialCantidad).text = resources.getQuantityString(R.plurals.inicial_cantidad, cantidad, cantidad)
        val autorizado = usuario?.respaldoContactos == true
        findViewById<View>(R.id.inicialCopia).visibility = if (autorizado) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.inicialEstadoCopia).setText(
            if (usuario == null) R.string.inicial_copia_invitado
            else if (autorizado) R.string.inicial_copia_autorizada else R.string.inicial_copia_local
        )
        findViewById<View>(R.id.inicialRegistro).visibility = if (usuario == null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.inicialLogin).visibility = if (usuario == null) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.inicialCuentaDescripcion).setText(if (usuario == null) R.string.inicial_cuenta_desc else R.string.inicial_cuenta_activa)
        findViewById<Button>(R.id.inicialInvitado).setText(if (usuario == null) R.string.inicial_invitado else R.string.inicial_continuar)
        findViewById<Button>(R.id.inicialPin).setText(
            if (pin.activo()) R.string.inicial_pin_activo else if (pin.disponible) R.string.inicial_pin_configurar else R.string.inicial_pin_no_disponible
        )
        findViewById<View>(R.id.inicialPin).isEnabled = pin.disponible && !ocupado
        findViewById<View>(R.id.inicialRespaldar).isEnabled = autorizado && cantidad > 0 && !ocupado
        findViewById<View>(R.id.inicialRecuperar).isEnabled = autorizado && !ocupado
        findViewById<View>(R.id.inicialGestionarContactos).isEnabled = !ocupado
        findViewById<Button>(R.id.inicialContinuarContactos).apply {
            isEnabled = !ocupado
            setText(if (cantidad > 0) R.string.inicial_continuar else R.string.inicial_omitir_contactos)
        }
        findViewById<View>(R.id.inicialEspera).visibility = if (ocupado) View.VISIBLE else View.GONE
    }

    private fun confirmarRespaldo() {
        if (ocupado || sesiones.cuenta()?.usuario?.respaldoContactos != true) return
        AlertDialog.Builder(this).setTitle(R.string.inicial_respaldar)
            .setMessage(R.string.inicial_confirmar_copia)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.inicial_respaldar) { _, _ ->
                ejecutar({ cuenta.respaldar() }) { getString(R.string.inicial_copia_exitosa) }
            }.show()
    }

    private fun confirmarRecuperacion() {
        if (ocupado || sesiones.cuenta()?.usuario?.respaldoContactos != true) return
        AlertDialog.Builder(this).setTitle(R.string.inicial_recuperar)
            .setMessage(R.string.inicial_confirmar_recuperar)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(R.string.inicial_recuperar) { _, _ ->
                ejecutar({ cuenta.recuperar() }) { remotos ->
                    getString(R.string.inicial_recuperados, cuenta.combinarContactosRecuperados(remotos))
                }
            }.show()
    }

    private fun <T> ejecutar(tarea: () -> T, mensajeExito: (T) -> String) {
        if (ocupado) return
        ocupado = true
        actualizarEstado()
        EjecutorTareas.enSegundoPlano(tarea) { resultado ->
            ocupado = false
            if (isFinishing || isDestroyed) return@enSegundoPlano
            val mensaje = resultado.fold(mensajeExito) { it.message ?: getString(R.string.inicial_error) }
            actualizarEstado()
            if (!vistaDiscreta.estaVisible()) Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
        }
    }

    private fun retroceder() {
        if (ocupado) return
        when (paso) {
            BIENVENIDA -> finalizar(false)
            CUENTA -> irA(BIENVENIDA)
            CONTACTOS -> irA(CUENTA)
            PRIVACIDAD -> irA(CONTACTOS)
        }
    }

    private fun finalizar(guardarPrivacidad: Boolean) {
        if (guardarPrivacidad && paso == PRIVACIDAD) {
            preferencias.edit()
                .putBoolean("compartirUbicacion", findViewById<CheckBox>(R.id.inicialUbicacion).isChecked)
                .putBoolean("guardarHistorial", findViewById<CheckBox>(R.id.inicialHistorial).isChecked)
                .apply()
        }
        progreso.edit().putBoolean("completado", true).remove("paso").apply()
        // MainActivity permanece debajo del asistente; salir también es posible sin conexión.
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::vistaDiscreta.isInitialized) outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Compatibilidad con el proyecto")
    override fun onBackPressed() {
        if (!vistaDiscreta.volverSiEstaVisible()) retroceder()
    }

    companion object {
        private const val ARCHIVO = "configuracionInicialWillaricuy"
        private const val BIENVENIDA = 0
        private const val CUENTA = 1
        private const val CONTACTOS = 2
        private const val PRIVACIDAD = 3
        fun completada(contexto: Context): Boolean =
            contexto.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE).getBoolean("completado", false)
    }
}
