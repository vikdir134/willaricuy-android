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

        // Botón "Ir al portal oficial" -> Permite abrir el portal MIMP o Chat 100
        findViewById<Button>(R.id.botonIrPortalOficial).setOnClickListener {
            mostrarOpcionesPortal()
        }

        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    private fun mostrarOpcionesPortal() {
        val opciones = arrayOf(
            "Portal oficial del Ministerio de la Mujer (MIMP)",
            "Chat 100 Oficial (Atención web en tiempo real)"
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.tarjeta_denunciar_titulo)
            .setItems(opciones) { _, indice ->
                val urlDestino = if (indice == 0) {
                    RepositorioOrientacion.URL_MIMP
                } else {
                    RepositorioOrientacion.URL_CHAT_100
                }
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(urlDestino)))
                } catch (_: android.content.ActivityNotFoundException) {
                    AlertDialog.Builder(this).setMessage(getString(R.string.sin_navegador, urlDestino))
                        .setPositiveButton(R.string.aceptar, null).show()
                }
            }
            .setNegativeButton(R.string.cancelar, null)
            .show()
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
