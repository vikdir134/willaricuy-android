package com.example.willaricuy

import android.view.View
import android.view.WindowManager
import com.example.willaricuy.privacidad.PinManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Inicio y Configuración comparten esta vista para no repetir el comportamiento de Ocultar.
class VistaDiscreta(private val actividad: AppCompatActivity) {
    private val pin = PinManager(actividad)
    private var verificando = false
    private var yaSeguro = false
    private val contenido = actividad.findViewById<View>(R.id.contenidoPantalla)
    private val vista = actividad.findViewById<View>(R.id.vistaDiscreta)
    private val reloj = actividad.findViewById<TextView>(R.id.relojDiscreto)
    private val fecha = actividad.findViewById<TextView>(R.id.fechaDiscreta)

    init {
        actividad.findViewById<TextView>(R.id.botonSalirDiscreto).setOnClickListener { volverSiEstaVisible() }
    }

    fun mostrar() {
        if (!estaVisible()) {
            yaSeguro = actividad.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            actividad.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val ahora = Date()
        reloj.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(ahora)
        fecha.text = DateFormat.getDateInstance(DateFormat.FULL, Locale.getDefault()).format(ahora)
        (actividad.application as? com.example.willaricuy.alertas.AvisosEnApp)?.ocultar()
        contenido.visibility = View.INVISIBLE
        vista.visibility = View.VISIBLE
    }

    fun estaVisible(): Boolean = vista.visibility == View.VISIBLE

    fun volverSiEstaVisible(): Boolean {
        if (!estaVisible()) return false
        if (verificando) return true
        verificando = true
        pin.solicitar(actividad, {
            verificando = false
            vista.visibility = View.GONE
            contenido.visibility = View.VISIBLE
            if (!yaSeguro) actividad.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }, { verificando = false })
        return true
    }
}
