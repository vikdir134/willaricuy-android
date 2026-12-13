package com.example.willaricuy

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.emergencia.red.ApiClient
import com.example.willaricuy.emergencia.red.RespuestaApi
import com.example.willaricuy.foro.TareasForo
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

// La misma sesión debe seguir vigente tanto al enviar una petición como al dibujar su resultado.
abstract class PantallaPrivada : AppCompatActivity() {
    protected val sesiones by lazy { SesionManager.obtener(this) }
    protected val discreta by lazy { VistaDiscreta(this) }
    protected val estado by lazy { findViewById<TextView>(R.id.estadoPrivado) }
    private val tareas = TareasForo(this)
    private val api by lazy {
        require(BuildConfig.API_COMUNITARIA_URL.isNotBlank()) { getString(R.string.cuenta_sin_api) }
        ApiClient(BuildConfig.API_COMUNITARIA_URL, permitirHttpLocal = BuildConfig.DEBUG)
    }

    protected fun preparar(layout: Int, titulo: Int, guardado: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(layout)
        findViewById<TextView>(R.id.tituloEncabezado).setText(titulo)
        findViewById<View>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            setOnClickListener { finish() }
        }
        findViewById<View>(R.id.botonOcultar).setOnClickListener {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(it.windowToken, 0)
            currentFocus?.clearFocus()
            discreta.mostrar()
        }
        if (guardado?.getBoolean("oculta") == true) discreta.mostrar()
    }

    protected fun <T> solicitar(operacion: (String) -> T, fallo: () -> Unit = {}, mostrar: (T) -> Unit) {
        val token = sesiones.cuenta()?.token ?: return finish()
        tareas.ejecutar({ operacion(token) }) { resultado ->
            if (sesiones.cuenta()?.token != token) {
                if (!discreta.estaVisible()) finish()
                return@ejecutar
            }
            resultado.onSuccess(mostrar).onFailure {
                estado.text = it.message ?: getString(R.string.error_privado)
                fallo()
            }
        }
    }

    protected fun pedir(token: String, ruta: String, cuerpo: JSONObject? = null, editar: Boolean = false): RespuestaApi {
        check(sesiones.cuenta()?.token == token)
        val respuesta = when {
            cuerpo == null -> api.get(ruta, token)
            editar -> api.put(ruta, cuerpo, token)
            else -> api.post(ruta, cuerpo, token)
        }
        if (respuesta.codigo == 401) sesiones.cerrar(token)
        if (!respuesta.exitosa) throw IllegalStateException(
            respuesta.comoJson()?.optString("mensaje").orEmpty().ifBlank { getString(R.string.error_privado) }
        )
        return respuesta
    }

    protected fun fecha(ms: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("oculta", discreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Mantiene la vista discreta al volver.")
    override fun onBackPressed() {
        if (!discreta.volverSiEstaVisible()) super.onBackPressed()
    }

    override fun onDestroy() {
        tareas.cerrar()
        super.onDestroy()
    }
}
