package com.example.willaricuy

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.example.willaricuy.cuenta.CuentaActivity
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.foro.ForoActivity
import com.example.willaricuy.foro.MapaForoActivity

class ComunidadActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta
    private var destinoPendiente: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_comunidad)

        vistaDiscreta = VistaDiscreta(this)
        destinoPendiente = savedInstanceState?.getInt("destino")?.takeIf { it != 0 }

        findViewById<ImageButton>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }
        configurarNavegacionPrincipal(PestanaPrincipal.GUIA)

        // 1. Tarjeta INFORMACIÓN -> Abre InformacionActivity (4 tarjetas)
        findViewById<View>(R.id.cardInformacion).setOnClickListener {
            startActivity(Intent(this, InformacionActivity::class.java))
        }

        for (id in listOf(R.id.cardForo, R.id.cardMapaCalor)) {
            findViewById<View>(id).setOnClickListener {
                if (SesionManager.obtener(this).cuenta() != null) abrir(id)
                else AlertDialog.Builder(this)
                    .setMessage(if (id == R.id.cardForo) R.string.foro_requiere_cuenta else R.string.mapa_requiere_cuenta)
                    .setNegativeButton(R.string.cancelar, null)
                    .setPositiveButton(R.string.foro_iniciar_sesion) { _, _ ->
                        destinoPendiente = id
                        startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", CuentaActivity.LOGIN))
                    }.show()
            }
        }

        findViewById<View>(R.id.cardDenunciar).setOnClickListener {
            startActivity(Intent(this, DenunciarActivity::class.java))
        }

        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    private fun abrir(id: Int) {
        val destino = if (id == R.id.cardMapaCalor) MapaForoActivity::class.java else ForoActivity::class.java
        startActivity(Intent(this, destino))
    }

    override fun onResume() {
        super.onResume()
        val destino = destinoPendiente ?: return
        destinoPendiente = null
        if (!vistaDiscreta.estaVisible() && SesionManager.obtener(this).cuenta() != null) abrir(destino)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        destinoPendiente?.let { outState.putInt("destino", it) }
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Conservado para compatibilidad con MainActivity")
    override fun onBackPressed() {
        if (!vistaDiscreta.volverSiEstaVisible()) super.onBackPressed()
    }
}
