package com.example.willaricuy.cuenta

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.content.Intent
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import com.example.willaricuy.emergencia.util.EjecutorTareas

class CuentaActivity : AppCompatActivity() {
    private lateinit var vista: VistaDiscreta
    private lateinit var repo: CuentaRepository
    private var ocupado = false
    private var modo = REGISTRO

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_cuenta)
        vista = VistaDiscreta(this)
        repo = CuentaRepository(applicationContext)
        modo = intent.getStringExtra("modo") ?: REGISTRO
        val usuario = SesionManager.obtener(this).cuenta()?.usuario
        if (modo == PERFIL && usuario == null) { finish(); return }
        findViewById<TextView>(R.id.tituloEncabezado).text = when(modo) {
            REGISTRO -> "Crear cuenta"
            PERFIL -> when (usuario?.rol) {
                "PROFESIONAL" -> "Perfil profesional"
                "APROBADOR" -> "Perfil de aprobador"
                else -> "Editar perfil"
            }
            else -> "Iniciar sesión"
        }
        findViewById<ImageButton>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            setOnClickListener { if (!ocupado) finish() }
        }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vista.mostrar() }
        findViewById<View>(R.id.cuentaAlias).visibility = if (modo == LOGIN) View.GONE else View.VISIBLE
        findViewById<View>(R.id.cuentaClave).visibility = if (modo == PERFIL) View.GONE else View.VISIBLE
        findViewById<View>(R.id.cuentaRequisito).visibility = if (modo == PERFIL) View.GONE else View.VISIBLE
        findViewById<View>(R.id.cuentaConfirmar).visibility = if (modo == REGISTRO) View.VISIBLE else View.GONE
        findViewById<View>(R.id.cuentaRespaldo).visibility = if (modo == REGISTRO) View.VISIBLE else View.GONE
        val correo = findViewById<EditText>(R.id.cuentaCorreo)
        if (modo == PERFIL) {
            findViewById<EditText>(R.id.cuentaAlias).setText(usuario!!.alias)
            correo.setText(usuario!!.correo)
            correo.isEnabled = false
        }
        val alternar = findViewById<Button>(R.id.cuentaAlternar)
        alternar.visibility = if (modo == PERFIL) View.GONE else View.VISIBLE
        alternar.text = if (modo == LOGIN) "Crear una cuenta" else "Ya tengo una cuenta"
        alternar.setOnClickListener {
            if (!ocupado) {
                startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", if (modo == LOGIN) REGISTRO else LOGIN)
                    .putExtra(EXTRA_CONFIGURACION_INICIAL, intent.getBooleanExtra(EXTRA_CONFIGURACION_INICIAL, false)))
                finish()
            }
        }
        findViewById<Button>(R.id.cuentaAceptar).apply {
            text = when(modo) { REGISTRO -> "Registrarme"; PERFIL -> "Guardar"; else -> "Ingresar" }
            setOnClickListener { enviar() }
        }
        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vista.mostrar()
    }

    private fun enviar() {
        if (ocupado) return
        fun texto(id: Int) = findViewById<EditText>(id).text.toString()
        val alias = texto(R.id.cuentaAlias).trim()
        val correo = texto(R.id.cuentaCorreo).trim()
        val clave = texto(R.id.cuentaClave)
        val respaldo = findViewById<CheckBox>(R.id.cuentaRespaldo).isChecked
        if (modo != LOGIN && alias.length !in 2..40) { mensaje("El alias debe tener entre 2 y 40 caracteres."); return }
        if (modo != PERFIL && (!android.util.Patterns.EMAIL_ADDRESS.matcher(correo).matches() || clave.length !in 10..128)) {
            mensaje("Revisa el correo y usa una contraseña de al menos 10 caracteres."); return
        }
        if (modo == REGISTRO && clave != texto(R.id.cuentaConfirmar)) { mensaje("Las contraseñas no coinciden."); return }
        ocupado = true
        val boton = findViewById<Button>(R.id.cuentaAceptar)
        val etiqueta = boton.text
        val controles = listOf(R.id.cuentaAceptar, R.id.cuentaAlternar, R.id.cuentaAlias,
            R.id.cuentaCorreo, R.id.cuentaClave, R.id.cuentaConfirmar, R.id.cuentaRespaldo)
            .map { findViewById<View>(it) }.filter { it.isEnabled }
        controles.forEach { it.isEnabled = false }
        boton.text = if (modo == REGISTRO) "Creando cuenta…" else "Procesando…"
        findViewById<View>(R.id.cuentaProgreso).visibility = View.VISIBLE
        EjecutorTareas.enSegundoPlano({
            when(modo) {
                REGISTRO -> { repo.registrar(alias, correo, clave, respaldo); if (respaldo && !intent.getBooleanExtra(EXTRA_CONFIGURACION_INICIAL, false)) runCatching { repo.respaldar() }.isSuccess else true }
                LOGIN -> { repo.ingresar(correo, clave); true }
                else -> { repo.editar(alias); true }
            }
        }) { resultado ->
            if (isFinishing || isDestroyed) return@enSegundoPlano
            ocupado = false
            findViewById<View>(R.id.cuentaProgreso).visibility = View.GONE
            boton.text = etiqueta
            resultado.onSuccess { completo ->
                findViewById<EditText>(R.id.cuentaClave).text.clear()
                findViewById<EditText>(R.id.cuentaConfirmar).text.clear()
                if (!completo) mensaje("Cuenta creada. El respaldo falló; puedes reintentarlo desde Perfil.")
                // Si se activó Ocultar durante la petición, no revelar otra pantalla.
                if (vista.estaVisible()) {
                    findViewById<Button>(R.id.cuentaAceptar).isEnabled = false
                    findViewById<Button>(R.id.cuentaAlternar).isEnabled = false
                } else finish()
            }.onFailure { error ->
                controles.forEach { it.isEnabled = true }
                mensaje(error.message ?: "No se pudo completar la operación.")
            }
        }
    }

    private fun mensaje(texto: String) { if (!vista.estaVisible()) Toast.makeText(this, texto, Toast.LENGTH_LONG).show() }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("pantallaOculta", vista.estaVisible())
        super.onSaveInstanceState(outState)
    }
    @Deprecated("Compatibilidad con el proyecto")
    override fun onBackPressed() { if (!vista.volverSiEstaVisible() && !ocupado) super.onBackPressed() }

    companion object {
        const val EXTRA_CONFIGURACION_INICIAL = "configuracionInicial"
        const val REGISTRO = "registro"
        const val LOGIN = "login"
        const val PERFIL = "perfil"
    }
}
