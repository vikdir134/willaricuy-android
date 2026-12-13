package com.example.willaricuy

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import com.example.willaricuy.cuenta.ConfiguracionInicialActivity

// Inicio reúne las dos formas de pedir ayuda y el acceso a los avisos.
class MainActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        vistaDiscreta = VistaDiscreta(this)
        ViewCompat.setAccessibilityHeading(findViewById(R.id.tituloInicio), true)
        findViewById<View>(R.id.logoInicio).clipToOutline = true
        configurarNavegacionPrincipal(PestanaPrincipal.INICIO)
        initListeners()

        if (savedInstanceState?.getBoolean("pantallaOculta") == true) {
            vistaDiscreta.mostrar()
        } else if (savedInstanceState == null && intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !ConfiguracionInicialActivity.completada(this)) {
            startActivity(Intent(this, ConfiguracionInicialActivity::class.java))
        }
    }

    private fun initListeners() {
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }

        val tarjetaEmergencia = findViewById<View>(R.id.tarjetaEmergencia)
        val tarjetaPedirAyuda = findViewById<View>(R.id.tarjetaPedirAyuda)
        for (tarjeta in listOf(tarjetaEmergencia, tarjetaPedirAyuda)) {
            tarjeta.clipToOutline = true
            ViewCompat.setScreenReaderFocusable(tarjeta, true)
        }

        // El botón de emergencia usa el mismo flujo del 105 que el menú de ayuda.
        tarjetaEmergencia.setOnClickListener {
            val emergencia = Intent(this, EmergenciaMenuActivity::class.java)
            emergencia.putExtra(EmergenciaMenuActivity.EXTRA_LLAMAR_EMERGENCIA, true)
            startActivity(emergencia)
        }

        tarjetaPedirAyuda.setOnClickListener {
            startActivity(Intent(this, EmergenciaMenuActivity::class.java))
        }

        findViewById<View>(R.id.botonAlertasRecibidas).setOnClickListener {
            startActivity(Intent(this, AlertaRecibidaActivity::class.java))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Conservamos Ocultar si Android recrea la Activity, por ejemplo al girar.
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Se conserva este manejo de Atrás para seguir el ejemplo del curso.")
    override fun onBackPressed() {
        if (!vistaDiscreta.volverSiEstaVisible()) super.onBackPressed()
    }
}
