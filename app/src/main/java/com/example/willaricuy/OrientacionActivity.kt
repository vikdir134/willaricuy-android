package com.example.willaricuy

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class OrientacionActivity : AppCompatActivity() {
    private lateinit var vistaDiscreta: VistaDiscreta
    private lateinit var contenedorTarjetas: LinearLayout
    private var modoActual: String = "INFO"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_orientacion)

        vistaDiscreta = VistaDiscreta(this)
        contenedorTarjetas = findViewById(R.id.contenedorTarjetas)
        modoActual = intent.getStringExtra("MODO_ORIENTACION") ?: "INFO"

        findViewById<ImageButton>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            setOnClickListener { finish() }
        }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener { vistaDiscreta.mostrar() }
        configurarNavegacionPrincipal(PestanaPrincipal.GUIA)

        configurarPantallaSegunModo()

        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    private fun configurarPantallaSegunModo() {
        val tituloView = findViewById<TextView>(R.id.tituloEncabezado)
        val panelFiltros = findViewById<LinearLayout>(R.id.panelFiltrosDistrito)

        when (modoActual) {
            "INFO" -> {
                tituloView.setText(R.string.opcion_info)
                cargarArticulos("INFO")
            }
            "DENUNCIA" -> {
                tituloView.setText(R.string.opcion_denuncia)
                cargarArticulos("DENUNCIA")
            }
            "FAQ" -> {
                tituloView.setText(R.string.opcion_faq)
                cargarArticulos("FAQ")
            }
            "DIRECTORIO" -> {
                startActivity(Intent(this, AyudaProfesionalActivity::class.java))
                finish()
            }
            "CENTROS" -> {
                tituloView.setText(R.string.opcion_centros)
                panelFiltros.visibility = View.VISIBLE
                configurarFiltrosCentros()
            }
        }
    }

    private fun cargarArticulos(tipo: String) {
        contenedorTarjetas.removeAllViews()
        val total = RepositorioOrientacion.contarArticulosPorTipo(tipo)

        val cabeceraContador = TextView(this).apply {
            text = "Mostrando $total recursos disponibles"
            setTextColor(ContextCompat.getColor(this@OrientacionActivity, R.color.texto_secundario))
            textSize = 13f
            setPadding(4, 0, 4, 12)
        }
        contenedorTarjetas.addView(cabeceraContador)

        for (articulo in RepositorioOrientacion.listaArticulos) {
            if (articulo.tipoSeccion == tipo) {
                agregarTarjetaVisual(
                    titulo = articulo.getTitulo(),
                    detalle = articulo.getDescripcion(),
                    textoBoton = null,
                    accion = null
                )
            }
        }
    }

    private fun configurarFiltrosCentros() {
        val spinner = findViewById<Spinner>(R.id.spinnerDistritos)
        val check24h = findViewById<CheckBox>(R.id.checkSolo24Horas)
        val distritos = arrayOf("Todos", "Lima Cercado", "San Juan de Lurigancho", "Miraflores", "Villa El Salvador", "Los Olivos")

        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, distritos)

        val actualizarLista = {
            val distritoElegido = spinner.selectedItem.toString()
            val centrosFiltrados = RepositorioOrientacion.filtrarCentrosPorDistrito(distritoElegido, check24h.isChecked)
            mostrarCentrosEnPantalla(centrosFiltrados)
        }

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                actualizarLista()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        check24h.setOnCheckedChangeListener { _, _ -> actualizarLista() }
    }

    private fun mostrarCentrosEnPantalla(centros: List<CentroAyuda>) {
        contenedorTarjetas.removeAllViews()
        if (centros.isEmpty()) {
            val vacio = TextView(this).apply {
                text = "No se encontraron centros con ese filtro."
                setPadding(12, 24, 12, 12)
            }
            contenedorTarjetas.addView(vacio)
            return
        }

        for (centro in centros) {
            val infoCompleta = "${centro.obtenerResumen()}\n📍 Dirección: ${centro.direccion}\n🗺️ Mapa sin GPS: ${centro.referenciaMapa}"
            agregarTarjetaVisual(
                titulo = centro.getTitulo(),
                detalle = infoCompleta,
                textoBoton = "Ver croquis / Llamar",
                accion = {
                    AlertDialog.Builder(this)
                        .setTitle(centro.getTitulo())
                        .setMessage("Ubicación referencial (Modo sin GPS):\n\n${centro.direccion}\n${centro.referenciaMapa}\n\n¿Deseas llamar al centro?")
                        .setPositiveButton("Llamar (${centro.telefono})") { _, _ ->
                            centro.ejecutarAccion(this)
                        }
                        .setNegativeButton(R.string.cancelar, null)
                        .show()
                }
            )
        }
    }

    private fun agregarTarjetaVisual(titulo: String, detalle: String, textoBoton: String?, accion: (() -> Unit)?) {
        val tarjeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.fondo_fila)
            elevation = 3f
            setPadding(36, 32, 36, 32)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        }

        val tvTitulo = TextView(this).apply {
            text = titulo
            textSize = 16f
            setTextColor(ContextCompat.getColor(this@OrientacionActivity, R.color.texto))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val tvDetalle = TextView(this).apply {
            text = detalle
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@OrientacionActivity, R.color.texto_secundario))
            setPadding(0, 10, 0, 0)
        }

        tarjeta.addView(tvTitulo)
        tarjeta.addView(tvDetalle)

        if (textoBoton != null && accion != null) {
            val btn = Button(this).apply {
                text = textoBoton
                setBackgroundResource(R.drawable.fondo_cta_comunidad)
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 20 }
                setOnClickListener { accion() }
            }
            tarjeta.addView(btn)
        }

        contenedorTarjetas.addView(tarjeta)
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
