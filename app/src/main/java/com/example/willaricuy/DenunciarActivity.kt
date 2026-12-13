package com.example.willaricuy

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class DenunciarActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_denunciar)

        vistaDiscreta = VistaDiscreta(this)

        findViewById<ImageButton>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }
        findViewById<Button>(R.id.botonCancelarDenuncia).setOnClickListener { finish() }

        findViewById<Button>(R.id.botonIrPortalOficial).setOnClickListener {
            abrirServicio(RepositorioOrientacion.URL_DENUNCIA)
        }
        findViewById<Button>(R.id.botonChatOrientacion).setOnClickListener {
            abrirServicio(RepositorioOrientacion.URL_CHAT_100)
        }
        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Conservado para compatibilidad")
    override fun onBackPressed() {
        if (!vistaDiscreta.volverSiEstaVisible()) super.onBackPressed()
    }
}

internal fun AppCompatActivity.abrirServicio(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: android.content.ActivityNotFoundException) {
        AlertDialog.Builder(this).setMessage(getString(R.string.sin_navegador, url))
            .setPositiveButton(R.string.aceptar, null).show()
    }
}
