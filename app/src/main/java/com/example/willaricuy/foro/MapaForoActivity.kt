package com.example.willaricuy.foro

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import com.example.willaricuy.alertas.ImagenMapaEmergencia

class MapaForoActivity : AppCompatActivity() {
    private var discreta: VistaDiscreta? = null
    private val foro by lazy { ForoComunitario(this) }
    private val tareas = TareasForo(this)
    private val tareasMapa = TareasForo(this)
    private lateinit var mapa: MapaDistritosForoView
    private lateinit var lista: LinearLayout
    private lateinit var buscador: SearchView
    private lateinit var estado: TextView
    private lateinit var actualizar: Button
    private var distritos = emptyList<DistritoForo>()
    private var seleccionado: String? = null
    private var cargado = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (foro.usuario == null) { finish(); return }
        setContentView(R.layout.activity_mapa_foro)
        discreta = configurarTituloForo(R.string.foro_mapa_calor, savedInstanceState)
        mapa = findViewById(R.id.foroMapaDistritos)
        lista = findViewById(R.id.foroListaMapa)
        buscador = findViewById(R.id.foroBuscarDistritoMapa)
        estado = findViewById(R.id.foroMapaEstado)
        actualizar = findViewById(R.id.foroActualizarMapa)
        seleccionado = savedInstanceState?.getString("seleccionado")
        buscador.setQuery(savedInstanceState?.getString("consulta").orEmpty(), false)
        buscador.clearFocus()
        buscador.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextChange(consulta: String): Boolean {
                if (cargado) mostrarDistritos()
                return true
            }

            override fun onQueryTextSubmit(consulta: String): Boolean {
                buscador.clearFocus()
                return true
            }
        })
        actualizar.setOnClickListener { cargarDistritos() }
        if (foro.configurado) cargarDistritos() else estado.setText(R.string.foro_sin_servidor)
        tareasMapa.ejecutar({
            ImagenMapaEmergencia(this).cargarBase(MapaDistritosForoView.CENTRO, MapaDistritosForoView.ACERCAMIENTO)
        }) { resultado ->
            resultado.onSuccess {
                mapa.mostrarBase(it)
                findViewById<TextView>(R.id.foroMapaAtribucion).visibility = View.VISIBLE
            }
        }
    }

    private fun cargarDistritos() {
        actualizar.visibility = View.GONE
        estado.setText(R.string.foro_cargando)
        tareas.ejecutar(foro::distritos) { resultado ->
            resultado.onSuccess {
                distritos = it
                cargado = true
                mostrarDistritos()
            }.onFailure {
                if (it is ErrorForo && it.codigo == 401) { finish(); return@ejecutar }
                estado.text = it.mensajeForo(this)
                actualizar.visibility = View.VISIBLE
            }
        }
    }

    private fun mostrarDistritos() {
        val consulta = normalizarBusquedaForo(buscador.query.toString())
        val visibles = distritos.filter { normalizarBusquedaForo(it.nombre).contains(consulta) }
        mapa.mostrar(visibles, seleccionado)
        lista.removeAllViews()
        estado.setText(when {
            visibles.isEmpty() -> R.string.foro_mapa_sin_resultados
            visibles.none { it.reportes > 0 } -> R.string.foro_mapa_vacio
            else -> R.string.foro_mapa_intensidad
        })
        visibles.forEach { distrito ->
            val fila = layoutInflater.inflate(android.R.layout.simple_list_item_2, lista, false)
            fila.findViewById<TextView>(android.R.id.text1).text = distrito.nombre
            fila.findViewById<TextView>(android.R.id.text2).text = resources.getQuantityString(
                R.plurals.foro_mapa_conteo, distrito.reportes, distrito.reportes
            )
            fila.isFocusable = true
            fila.isSelected = distrito.id == seleccionado
            fila.setOnClickListener {
                buscador.clearFocus()
                seleccionado = distrito.id
                mostrarDistritos()
            }
            lista.addView(fila)
        }
    }

    override fun onResume() {
        super.onResume()
        if (foro.usuario == null) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("pantallaOculta", discreta?.estaVisible() == true)
        if (!::buscador.isInitialized) return
        outState.putString("seleccionado", seleccionado)
        outState.putString("consulta", buscador.query.toString())
    }

    @Deprecated("Mantiene la vista discreta al volver.")
    override fun onBackPressed() {
        if (discreta?.volverSiEstaVisible() != true) super.onBackPressed()
    }

    override fun onDestroy() {
        tareas.cerrar()
        tareasMapa.cerrar()
        super.onDestroy()
    }
}
