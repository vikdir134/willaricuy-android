package com.example.willaricuy

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class ComoDenunciarActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta
    private var pasoActual: Int = 0 // Índice 0 a 4 (Pasos 1 a 5)

    private lateinit var indicadores: List<TextView>
    private lateinit var textoTituloPaso: TextView
    private lateinit var textoDescripcionPaso: TextView
    private lateinit var textoContadorPaso: TextView
    private lateinit var botonAnterior: Button
    private lateinit var botonSiguiente: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_como_denunciar)

        vistaDiscreta = VistaDiscreta(this)

        findViewById<ImageButton>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }

        textoTituloPaso = findViewById(R.id.textoTituloPaso)
        textoDescripcionPaso = findViewById(R.id.textoDescripcionPaso)
        textoContadorPaso = findViewById(R.id.textoContadorPaso)
        botonAnterior = findViewById(R.id.botonPasoAnterior)
        botonSiguiente = findViewById(R.id.botonPasoSiguiente)

        indicadores = listOf(
            findViewById(R.id.indicadorPaso1),
            findViewById(R.id.indicadorPaso2),
            findViewById(R.id.indicadorPaso3),
            findViewById(R.id.indicadorPaso4),
            findViewById(R.id.indicadorPaso5)
        )

        // Permitir tocar directamente los círculos 1..5 usando bucle FOR
        for (i in indicadores.indices) {
            indicadores[i].setOnClickListener {
                pasoActual = i
                actualizarVistaPaso()
            }
        }

        botonAnterior.setOnClickListener {
            if (pasoActual > 0) {
                pasoActual-- // Operador unario de decremento
                actualizarVistaPaso()
            }
        }

        botonSiguiente.setOnClickListener {
            val pasos = RepositorioOrientacion.obtenerPasosDenuncia()
            if (pasoActual < pasos.size - 1) {
                pasoActual++ // Operador unario de incremento
                actualizarVistaPaso()
            }
        }

        // Conectar las 4 tarjetas de Canales de atención
        findViewById<View>(R.id.cardCanalLinea100).setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${RepositorioOrientacion.NUMERO_LINEA_100}")))
        }
        findViewById<View>(R.id.cardCanalChat100).setOnClickListener {
            abrirServicio(RepositorioOrientacion.URL_CHAT_100)
        }
        findViewById<View>(R.id.cardCanalPnp).setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:105")))
        }
        findViewById<View>(R.id.cardCanalCem).setOnClickListener {
            val intent = Intent(this, OrientacionActivity::class.java)
            intent.putExtra("MODO_ORIENTACION", "CENTROS")
            startActivity(intent)
        }

        if (savedInstanceState != null) {
            pasoActual = savedInstanceState.getInt("pasoActual", 0)
            if (savedInstanceState.getBoolean("pantallaOculta")) vistaDiscreta.mostrar()
        }

        actualizarVistaPaso()
    }

    private fun actualizarVistaPaso() {
        val pasos = RepositorioOrientacion.obtenerPasosDenuncia()
        val paso = pasos[pasoActual]

        textoTituloPaso.text = paso.getTitulo()
        textoDescripcionPaso.text = paso.getDescripcion()
        textoContadorPaso.text = "${pasoActual + 1} / ${pasos.size}"

        // Actualizar estado visual de los círculos 1..5
        for (i in indicadores.indices) {
            if (i == pasoActual) {
                indicadores[i].setBackgroundResource(R.drawable.circulo_azul)
                indicadores[i].setTextColor(ContextCompat.getColor(this, R.color.blanco))
            } else {
                indicadores[i].setBackgroundResource(R.drawable.paso_inactivo)
                indicadores[i].setTextColor(ContextCompat.getColor(this, R.color.azul))
            }
        }

        // Habilitar / deshabilitar botones Anterior y Siguiente
        botonAnterior.isEnabled = pasoActual > 0
        botonAnterior.setTextColor(
            ContextCompat.getColor(this, if (pasoActual > 0) R.color.texto else R.color.texto_secundario)
        )

        val haySiguiente = pasoActual < pasos.size - 1
        botonSiguiente.isEnabled = haySiguiente
        botonSiguiente.setTextColor(
            ContextCompat.getColor(this, if (haySiguiente) R.color.texto else R.color.texto_secundario)
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("pasoActual", pasoActual)
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Conservado para compatibilidad")
    override fun onBackPressed() {
        if (!vistaDiscreta.volverSiEstaVisible()) super.onBackPressed()
    }
}
