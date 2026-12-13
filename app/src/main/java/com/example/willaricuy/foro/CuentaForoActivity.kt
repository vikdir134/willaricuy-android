package com.example.willaricuy.foro

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.ConfiguracionActivity
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import com.example.willaricuy.cuenta.CuentaActivity
import com.example.willaricuy.cuenta.SesionManager

// Entrada de compatibilidad desde el foro: no administra una segunda cuenta.
class CuentaForoActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val destino = if (SesionManager.obtener(this).cuenta() == null) {
            Intent(this, CuentaActivity::class.java).putExtra("modo", CuentaActivity.LOGIN)
        } else Intent(this, ConfiguracionActivity::class.java)
        startActivity(destino)
        finish()
    }
}

internal fun AppCompatActivity.configurarTituloForo(
    titulo: Int, estado: Bundle?, alOcultar: () -> Unit = {}
): VistaDiscreta {
    findViewById<TextView>(R.id.tituloEncabezado).setText(titulo)
    val discreta = VistaDiscreta(this)
    findViewById<View>(R.id.botonOcultar).setOnClickListener {
        (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(it.windowToken, 0)
        currentFocus?.clearFocus()
        alOcultar()
        discreta.mostrar()
    }
    findViewById<ImageButton>(R.id.botonVolver).apply {
        visibility = View.VISIBLE
        contentDescription = getString(R.string.foro_volver)
        setOnClickListener { finish() }
    }
    if (estado?.getBoolean("pantallaOculta") == true) discreta.mostrar()
    return discreta
}

internal fun Throwable.mensajeForo(actividad: AppCompatActivity): String =
    if (this is ErrorForo) message.orEmpty() else actividad.getString(R.string.foro_error_servidor)
