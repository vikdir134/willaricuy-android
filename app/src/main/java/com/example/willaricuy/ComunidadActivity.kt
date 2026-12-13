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

class ComunidadActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta
    private var abrirForoAlVolver = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_comunidad)

        vistaDiscreta = VistaDiscreta(this)
        abrirForoAlVolver = savedInstanceState?.getBoolean("abrirForoAlVolver") == true

        findViewById<ImageButton>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }
        configurarNavegacionPrincipal(PestanaPrincipal.GUIA)

        // 1. Tarjeta INFORMACIÓN -> Abre InformacionActivity (4 tarjetas)
        findViewById<View>(R.id.cardInformacion).setOnClickListener {
            startActivity(Intent(this, InformacionActivity::class.java))
        }

        // 2. Tarjeta FORO -> Abre el Foro comunitario
        findViewById<View>(R.id.cardForo).setOnClickListener {
            if (SesionManager.obtener(this).cuenta() != null) {
                startActivity(Intent(this, ForoActivity::class.java))
            } else {
                AlertDialog.Builder(this)
                    .setMessage(R.string.foro_requiere_cuenta)
                    .setNegativeButton(R.string.cancelar, null)
                    .setPositiveButton(R.string.foro_iniciar_sesion) { _, _ ->
                        abrirForoAlVolver = true
                        startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", CuentaActivity.LOGIN))
                    }.show()
            }
        }

        // 3. Tarjeta DENUNCIAR -> Abre DenunciarActivity (Portal oficial)
        findViewById<View>(R.id.cardDenunciar).setOnClickListener {
            startActivity(Intent(this, DenunciarActivity::class.java))
        }

        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    override fun onResume() {
        super.onResume()
        if (abrirForoAlVolver) {
            abrirForoAlVolver = false
            if (!vistaDiscreta.estaVisible() && SesionManager.obtener(this).cuenta() != null) {
                startActivity(Intent(this, ForoActivity::class.java))
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("abrirForoAlVolver", abrirForoAlVolver)
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Conservado para compatibilidad con MainActivity")
    override fun onBackPressed() {
        if (!vistaDiscreta.volverSiEstaVisible()) super.onBackPressed()
    }
}
