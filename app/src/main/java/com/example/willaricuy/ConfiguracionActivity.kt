package com.example.willaricuy

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.example.willaricuy.cuenta.CuentaActivity
import com.example.willaricuy.cuenta.CuentaRepository
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.privacidad.PinManager
import com.example.willaricuy.emergencia.util.EjecutorTareas
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.alertas.NotificacionesComunitarias

// Reúne los ajustes del perfil y guarda las preferencias en el teléfono.
class ConfiguracionActivity : AppCompatActivity() {
    private lateinit var preferencias: SharedPreferences
    private lateinit var vistaDiscreta: VistaDiscreta

    private lateinit var sesiones: SesionManager
    private lateinit var repo: CuentaRepository
    private lateinit var pin: PinManager
    private var ocupado = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_configuracion)
        sesiones = SesionManager.obtener(this)
        repo = CuentaRepository(applicationContext)
        pin = PinManager(this)
        // Estas preferencias solo viven en el teléfono. No hay conexión con la BBDD.
        preferencias = getSharedPreferences("preferenciasWillaricuy", MODE_PRIVATE)
        vistaDiscreta = VistaDiscreta(this)
        findViewById<ImageButton>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            setOnClickListener { finish() }
        }
        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.perfil)
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }
        configurarNavegacionPrincipal(PestanaPrincipal.PERFIL)
        findViewById<View>(R.id.filaContactos).setOnClickListener {
            startActivity(Intent(this, ContactosEmergenciaActivity::class.java))
        }
        findViewById<Button>(R.id.botonRegistro).setOnClickListener { abrirCuenta(CuentaActivity.REGISTRO) }
        findViewById<Button>(R.id.botonLogin).setOnClickListener { abrirCuenta(CuentaActivity.LOGIN) }
        findViewById<Button>(R.id.botonEditarCuenta).setOnClickListener { abrirCuenta(CuentaActivity.PERFIL) }
        findViewById<Button>(R.id.botonRespaldoCuenta).setOnClickListener { mostrarRespaldo() }
        findViewById<Button>(R.id.botonCerrarSesion).setOnClickListener { confirmarSalida() }
        findViewById<View>(R.id.filaPin).setOnClickListener { pin.editar(this) { actualizarCuenta() } }
        findViewById<View>(R.id.filaPrivacidad).setOnClickListener { mostrarPrivacidad() }
        findViewById<View>(R.id.filaNotificaciones).setOnClickListener { mostrarNotificaciones() }
        findViewById<View>(R.id.filaIdioma).setOnClickListener { mostrarIdiomas() }
        findViewById<View>(R.id.filaQuickEscape).setOnClickListener { vistaDiscreta.mostrar() }
        findViewById<View>(R.id.filaAcerca).setOnClickListener { mostrarAcerca() }
        findViewById<View>(R.id.filaAyuda).setOnClickListener { startActivity(Intent(this, OrientacionActivity::class.java).putExtra("MODO_ORIENTACION", "CENTROS")) }
        actualizarIdioma()
        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
        else if (pin.activo()) {
            findViewById<View>(R.id.contenidoPantalla).visibility = View.INVISIBLE
            pin.solicitar(this, { findViewById<View>(R.id.contenidoPantalla).visibility = View.VISIBLE }, { finish() })
        }
    }

    override fun onResume() {
        super.onResume()
        actualizarCuenta()
        if (sesiones.cuenta() != null && !ocupado) {
            EjecutorTareas.enSegundoPlano({ repo.consultar() }) {
                if (!isFinishing && !isDestroyed) actualizarCuenta()
            }
        }
    }

    private fun abrirCuenta(modo: String) {
        if (!ocupado) startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", modo))
    }

    private fun actualizarCuenta() {
        val usuario = sesiones.cuenta()?.usuario
        findViewById<TextView>(R.id.textoCuentaAlias).text = usuario?.alias ?: getString(R.string.usuario_anonimo)
        findViewById<TextView>(R.id.textoCuentaCorreo).text = usuario?.correo ?: getString(R.string.cuenta_protegida)
        findViewById<View>(R.id.tarjetaCuenta).visibility = if (usuario == null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.accionesCuenta).visibility = if (usuario == null) View.GONE else View.VISIBLE
        findViewById<Button>(R.id.botonRespaldoCuenta).text = if (usuario?.respaldoContactos == true) "Respaldo de contactos: autorizado" else "Respaldo de contactos: desactivado"
        findViewById<TextView>(R.id.textoPin).text = if (pin.activo()) "PIN de privacidad: activo" else "PIN de privacidad: desactivado"
    }

    private fun <T> ejecutar(tarea: () -> T, exito: (T) -> Unit) {
        if (ocupado) return
        ocupado = true
        EjecutorTareas.enSegundoPlano(tarea) { resultado ->
            ocupado = false
            if (isFinishing || isDestroyed) return@enSegundoPlano
            actualizarCuenta()
            resultado.onSuccess(exito).onFailure { mensaje(it.message ?: "No se pudo completar la operación.") }
        }
    }

    private fun mostrarRespaldo() {
        val usuario = sesiones.cuenta()?.usuario ?: return
        val opciones = if (usuario.respaldoContactos) arrayOf("Respaldar contactos actuales", "Recuperar y combinar contactos", "Revocar consentimiento y eliminar copia remota")
            else arrayOf("Autorizar respaldo de contactos")
        AlertDialog.Builder(this).setTitle("Respaldo de datos").setItems(opciones) { _, i ->
            if (!usuario.respaldoContactos) {
                AlertDialog.Builder(this).setMessage("¿Autorizas guardar tus contactos de emergencia en el servidor? No se envían otros datos de emergencia.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Autorizar") { _, _ ->
                        ejecutar({ repo.consentimiento(true) }) { mensaje("Autorizado. Puedes respaldar desde esta sección.") }
                    }.show()
            } else when(i) {
                0 -> AlertDialog.Builder(this).setMessage("¿Reemplazar la copia remota por los contactos locales actuales?")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Respaldar") { _, _ -> ejecutar({ repo.respaldar() }) { mensaje("Respaldo completado.") } }.show()
                1 -> AlertDialog.Builder(this).setMessage("¿Añadir a este teléfono los contactos respaldados? No se eliminarán tus contactos actuales.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Recuperar") { _, _ ->
                        ejecutar({ repo.recuperar() }) { remotos ->
                            val nuevos = repo.combinarContactosRecuperados(remotos)
                            mensaje("Contactos recuperados: $nuevos")
                        }
                    }.show()
                2 -> AlertDialog.Builder(this).setMessage("Se eliminará la copia del servidor. Tus contactos locales se conservarán.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Revocar") { _, _ -> ejecutar({ repo.consentimiento(false) }) { mensaje("Respaldo desactivado.") } }.show()
            }
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun confirmarSalida() {
        AlertDialog.Builder(this).setMessage("¿Cerrar sesión y continuar como invitado? Los contactos locales se conservan.")
            .setNegativeButton("Cancelar", null).setPositiveButton("Cerrar sesión") { _, _ ->
                ejecutar({ repo.salir() }) { remoto ->
                    mensaje(if (remoto) "Sesión cerrada." else "Sesión local cerrada. No se pudo revocar la sesión en el servidor.")
                    if (!vistaDiscreta.estaVisible()) {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                        finish()
                    }
                }
            }.show()
    }

    private fun mensaje(texto: String) { if (!vistaDiscreta.estaVisible()) Toast.makeText(this, texto, Toast.LENGTH_LONG).show() }

    private fun mostrarPrivacidad() {
        // Trabajamos con una copia de la selección; Cancelar no guarda cambios.
        val seleccion = booleanArrayOf(preferencias.getBoolean("compartirUbicacion", true), preferencias.getBoolean("guardarHistorial", true))
        AlertDialog.Builder(this).setTitle(R.string.privacidad)
            .setMultiChoiceItems(R.array.opciones_privacidad, seleccion) { _, posicion, marcada -> seleccion[posicion] = marcada }
            .setPositiveButton(R.string.guardar) { _, _ ->
                preferencias.edit().putBoolean("compartirUbicacion", seleccion[0]).putBoolean("guardarHistorial", seleccion[1]).apply()
            }.setNegativeButton(R.string.cancelar, null).show()
    }

    private fun mostrarNotificaciones() {
        val claves = arrayOf("notificarAlertas", "notificarForo", "notificarBienestar")

        val seleccion = booleanArrayOf(preferencias.getBoolean(claves[0], true), preferencias.getBoolean(claves[1], true), preferencias.getBoolean(claves[2], false))
        fun guardarSeleccion() {
            val cambioAlertas = preferencias.getBoolean(claves[0], true) != seleccion[0]
            val editor = preferencias.edit()
            for (posicion in claves.indices) editor.putBoolean(claves[posicion], seleccion[posicion])
            editor.apply()
            if (cambioAlertas) NotificacionesComunitarias.sincronizarPermiso(this)
        }
        AlertDialog.Builder(this).setTitle(R.string.notificaciones)
            .setNeutralButton("Recepción cercana") { _, _ ->
                guardarSeleccion()
                startActivity(Intent(this, ParticipacionComunitariaActivity::class.java))
            }
            .setMultiChoiceItems(R.array.opciones_notificaciones, seleccion) { _, posicion, marcada -> seleccion[posicion] = marcada }
            .setPositiveButton(R.string.guardar) { _, _ -> guardarSeleccion() }
            .setNegativeButton(R.string.cancelar, null).show()
    }

    private fun mostrarIdiomas() {
        val idiomas = resources.getStringArray(R.array.opciones_idioma)
        var elegido = idiomas.indexOf(preferencias.getString("idioma", idiomas[0])).coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle(R.string.idioma)
            .setSingleChoiceItems(idiomas, elegido) { _, posicion -> elegido = posicion }
            .setPositiveButton(R.string.guardar) { _, _ ->
                preferencias.edit().putString("idioma", idiomas[elegido]).apply()
                actualizarIdioma()
            }.setNegativeButton(R.string.cancelar, null).show()
    }

    private fun actualizarIdioma() {
        val idioma = preferencias.getString("idioma", resources.getStringArray(R.array.opciones_idioma)[0])
        findViewById<TextView>(R.id.textoIdioma).text = getString(R.string.idioma_elegido, idioma)
    }

    private fun mostrarAcerca() {
        AlertDialog.Builder(this).setMessage(getString(R.string.acerca_descripcion, BuildConfig.VERSION_NAME))
            .setPositiveButton(R.string.aceptar, null).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Se conserva este manejo de Atrás para seguir el ejemplo del curso.")
    override fun onBackPressed() { if (!vistaDiscreta.volverSiEstaVisible()) super.onBackPressed() }
}
