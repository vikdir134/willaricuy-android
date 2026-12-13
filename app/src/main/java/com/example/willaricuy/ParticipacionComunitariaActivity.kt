package com.example.willaricuy

import android.Manifest
import android.content.Intent
import android.os.CancellationSignal
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.example.willaricuy.cuenta.CuentaActivity
import com.example.willaricuy.cuenta.CuentaRepository
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.alertas.ErrorComunitario
import com.example.willaricuy.alertas.InstalacionComunitaria
import com.example.willaricuy.alertas.NotificacionesComunitarias
import com.example.willaricuy.alertas.RepositorioAlertasComunitarias
import com.example.willaricuy.alertas.UbicacionComunitaria
import com.example.willaricuy.emergencia.PosicionUbicacion
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator
import com.example.willaricuy.emergencia.util.EjecutorTareas

class ParticipacionComunitariaActivity : AppCompatActivity() {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var instalacion: InstalacionComunitaria
    private lateinit var ubicacion: UbicacionComunitaria
    private var buscandoUbicacion = false
    private var enviando = false
    private var registrando = false
    private var intento = 0
    private var verificacion: CancellationSignal? = null
    private val reloj = Handler(Looper.getMainLooper())
    private val alVencerParticipacion = Runnable { actualizarPantalla() }

    private val permisoUbicacion = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!quickEscape.estaVisible()) {
            if (ubicacion.tienePermiso()) activar() else mostrarMensaje(R.string.comunidad_ubicacion_permisos)
        }
    }

    private val permisoAvisos = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!quickEscape.estaVisible()) solicitarUbicacion()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_participacion_comunitaria)
        instalacion = InstalacionComunitaria(this)
        ubicacion = UbicacionComunitaria(this)
        quickEscape = QuickEscapeNavigator(this)
        quickEscape.restaurarEstado(savedInstanceState)

        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.comunidad_participacion_titulo)
        findViewById<View>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            setOnClickListener { finish() }
        }
        findViewById<View>(R.id.botonOcultar).setOnClickListener {
            cancelarBusqueda()
            quickEscape.mostrar()
        }
        findViewById<View>(R.id.botonActivarParticipacion).setOnClickListener { confirmarActivacion() }
        findViewById<View>(R.id.botonDesactivarParticipacion).setOnClickListener { cambiarParticipacion(null, null) }
    }

    override fun onResume() {
        super.onResume()
        actualizarPantalla()
        if (instalacion.participacionVigente() && !enviando && !registrando && !buscandoUbicacion) consultarEstado()
    }

    private fun confirmarActivacion() {
        if (BuildConfig.API_COMUNITARIA_URL.isBlank()) {
            mostrarMensaje(R.string.comunidad_sin_servidor)
            return
        }
        if (SesionManager.obtener(this).cuenta() == null) {
            startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", CuentaActivity.LOGIN))
            return
        }
        if (!NotificacionesComunitarias.configuradas(this)) {
            mostrarMensaje(R.string.comunidad_sin_firebase)
            return
        }
        val vinculada = instalacion.tokenReceptor() != null
        AlertDialog.Builder(this)
            .setTitle(R.string.comunidad_activar_participacion)
            .setMessage(R.string.comunidad_participacion_explicacion)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(if (vinculada) R.string.aceptar else R.string.comunidad_verificar) { _, _ ->
                if (vinculada) continuarActivacion() else verificarCuenta()
            }
            .show()
    }

    private fun continuarActivacion() {
        if (!NotificacionesComunitarias.configuradas(this)) mostrarMensaje(R.string.comunidad_sin_firebase)
        else consultarEstado(activarDespues = true)
    }

    private fun <T> tramitar(accion: () -> T, exito: (T) -> Unit) {
        enviando = true
        actualizarPantalla()
        EjecutorTareas.enSegundoPlano(accion) { resultado ->
            enviando = false
            if (isFinishing || isDestroyed) return@enSegundoPlano
            actualizarPantalla()
            if (quickEscape.estaVisible() || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@enSegundoPlano
            resultado.onSuccess(exito).onFailure {
                Toast.makeText(this, (it as? IllegalStateException)?.message
                    ?: getString(R.string.comunidad_error_servidor), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun verificarCuenta() {
        val cuentas = CuentaRepository(applicationContext)
        tramitar(cuentas::prepararReceptor) { estado ->
            if (estado.getBoolean("vinculada")) continuarActivacion()
            else elegirCuentaGoogle(estado.getString("clienteId"), estado.getString("nonce"), cuentas)
        }
    }

    private fun elegirCuentaGoogle(cliente: String, nonce: String, cuentas: CuentaRepository) {
        val opcion = GetSignInWithGoogleOption.Builder(cliente).setNonce(nonce).build()
        val solicitud = GetCredentialRequest.Builder().addCredentialOption(opcion).build()
        verificacion = CancellationSignal()
        CredentialManager.create(this).getCredentialAsync(this, solicitud, verificacion,
            ContextCompat.getMainExecutor(this), object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    if (isDestroyed || isFinishing || quickEscape.estaVisible()) return
                    val token = runCatching { GoogleIdTokenCredential.createFrom(result.credential.data).idToken }.getOrNull()
                    if (token == null) mostrarMensaje(R.string.comunidad_error_google)
                    else tramitar({ cuentas.vincularReceptor(token) }) { continuarActivacion() }
                }

                override fun onError(e: GetCredentialException) {
                    if (!isDestroyed && !isFinishing && !quickEscape.estaVisible()) mostrarMensaje(R.string.comunidad_error_google)
                }
            })
    }

    override fun onDestroy() {
        verificacion?.cancel()
        super.onDestroy()
    }

    // Comprueba la cuenta antes de solicitar permisos o enviar una posición.
    private fun consultarEstado(activarDespues: Boolean = false) {
        enviando = true
        actualizarPantalla()
        val repositorio = RepositorioAlertasComunitarias.obtener(this)
        EjecutorTareas.enSegundoPlano({ repositorio.consultarParticipacion() }) { resultado ->
            enviando = false
            if (isFinishing || isDestroyed) return@enSegundoPlano
            actualizarPantalla()
            if (quickEscape.estaVisible() || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@enSegundoPlano
            resultado.onFailure(::mostrarError).onSuccess {
                if (activarDespues) pedirPermisoAvisos()
                else NotificacionesComunitarias.sincronizarPermiso(this)
            }
        }
    }

    private fun solicitarUbicacion() {
        if (!NotificacionesComunitarias.permitidas(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.notificaciones)
                .setMessage(R.string.comunidad_avisos_ajustes)
                .setNegativeButton(R.string.cancelar, null)
                .setPositiveButton("Ajustes de Android") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")))
                }.show()
        } else if (ubicacion.tienePermiso()) {
            activar()
        } else {
            permisoUbicacion.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    private fun activar() {
        if (registrando || buscandoUbicacion || enviando) return
        val actual = ++intento
        registrando = true
        actualizarPantalla()
        NotificacionesComunitarias.obtenerToken(this) { token ->
            if (actual != intento || isFinishing || isDestroyed) return@obtenerToken
            registrando = false
            actualizarPantalla()
            if (quickEscape.estaVisible() || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@obtenerToken
            if (token.isNullOrBlank()) {
                val disponible = com.google.android.gms.common.GoogleApiAvailabilityLight.getInstance()
                    .isGooglePlayServicesAvailable(this) == com.google.android.gms.common.ConnectionResult.SUCCESS
                val mensaje = when {
                    !NotificacionesComunitarias.permitidas(this) -> getString(R.string.comunidad_avisos_ajustes)
                    !disponible -> "Instala o actualiza los Servicios de Google Play para recibir avisos."
                    else -> getString(R.string.comunidad_sin_token)
                }
                AlertDialog.Builder(this).setTitle("Recepción sin activar").setMessage(mensaje)
                    .setNegativeButton(R.string.cancelar, null)
                    .setPositiveButton("Reintentar") { _, _ -> pedirPermisoAvisos() }.show()
                return@obtenerToken
            }
            // El GPS se obtiene al final para que no caduque mientras se registra Firebase.
            buscandoUbicacion = true
            actualizarPantalla()
            ubicacion.obtener { posicion ->
                if (actual != intento || isFinishing || isDestroyed) return@obtener
                buscandoUbicacion = false
                actualizarPantalla()
                if (quickEscape.estaVisible()) return@obtener
                if (posicion == null) mostrarMensaje(R.string.comunidad_ubicacion_no_disponible)
                else cambiarParticipacion(posicion, token)
            }
        }
    }

    private fun cambiarParticipacion(posicion: PosicionUbicacion?, token: String?) {
        enviando = true
        actualizarPantalla()
        val repositorio = RepositorioAlertasComunitarias.obtener(this)
        EjecutorTareas.enSegundoPlano({ repositorio.cambiarParticipacion(posicion, token) }) { resultado ->
            enviando = false
            if (isFinishing || isDestroyed) return@enSegundoPlano
            actualizarPantalla()
            if (quickEscape.estaVisible()) return@enSegundoPlano
            resultado.onSuccess { (application as? com.example.willaricuy.alertas.AvisosEnApp)?.comprobar() }
                .onFailure(::mostrarError)
        }
    }

    private fun pedirPermisoAvisos() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permisoAvisos.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            solicitarUbicacion()
        }
    }

    private fun mostrarError(error: Throwable) {
        val mensaje = (error as? ErrorComunitario)?.message ?: getString(R.string.comunidad_error_servidor)
        Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
    }

    private fun actualizarPantalla() {
        val cuenta = SesionManager.obtener(this).cuenta()
        val restante = if (cuenta?.receptora == true) instalacion.tiempoRestanteParticipacionMs() else 0L
        val vigente = restante > 0L
        // Si se renueva la participación, solo cuenta el último vencimiento del servidor.
        reloj.removeCallbacks(alVencerParticipacion)
        if (vigente && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            reloj.postDelayed(alVencerParticipacion, minOf(restante, 30_000L))
        }

        val ocupado = buscandoUbicacion || enviando || registrando
        findViewById<TextView>(R.id.textoEstadoParticipacion).text = when {
            registrando -> "Conectando con Firebase… Puede demorar hasta 70 segundos."
            buscandoUbicacion -> getString(R.string.comunidad_buscando_ubicacion)
            enviando -> getString(R.string.comunidad_guardando_participacion)
            vigente && !NotificacionesComunitarias.permitidas(this) -> getString(R.string.comunidad_avisos_no_disponibles)
            vigente -> getString(R.string.comunidad_participacion_activa, (restante + 59999L) / 60000L)
            else -> getString(R.string.comunidad_participacion_inactiva)
        }
        findViewById<Button>(R.id.botonActivarParticipacion).apply {
            isEnabled = !ocupado
            setText(when {
                cuenta == null -> R.string.comunidad_iniciar_sesion
                vigente -> R.string.comunidad_actualizar_participacion
                else -> R.string.comunidad_activar_participacion
            })
        }
        findViewById<View>(R.id.botonDesactivarParticipacion).apply {
            visibility = if (vigente) View.VISIBLE else View.GONE
            isEnabled = !ocupado
        }
    }

    private fun mostrarMensaje(recurso: Int) = Toast.makeText(this, recurso, Toast.LENGTH_LONG).show()

    private fun cancelarBusqueda() {
        intento++
        registrando = false
        ubicacion.cancelar()
        buscandoUbicacion = false
        actualizarPantalla()
    }

    override fun onStop() {
        super.onStop()
        reloj.removeCallbacks(alVencerParticipacion)
        if (buscandoUbicacion || registrando) cancelarBusqueda()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        quickEscape.guardarEstado(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Se conserva para cerrar primero la vista discreta.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }
}
