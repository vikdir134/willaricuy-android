package com.example.willaricuy.foro

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import com.example.willaricuy.alertas.ImagenMapaEmergencia
import java.text.DateFormat
import java.util.Date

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
    private val panel by lazy { findViewById<View>(R.id.mapaPanel) }
    private val contenido by lazy { findViewById<View>(R.id.mapaContenido) }
    private var solicitud = 0
    @Volatile private var versionMapa = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (foro.usuario == null) { finish(); return }
        setContentView(R.layout.activity_mapa_foro)
        discreta = configurarTituloForo(R.string.foro_mapa_calor, savedInstanceState) {
            cerrarPanel()
        }
        mapa = findViewById(R.id.foroMapaDistritos)
        lista = findViewById(R.id.foroListaMapa)
        buscador = findViewById(R.id.foroBuscarDistritoMapa)
        estado = findViewById(R.id.foroMapaEstado)
        actualizar = findViewById(R.id.foroActualizarMapa)
        seleccionado = savedInstanceState?.getString("seleccionado")
        mapa.alPulsarDistrito = ::abrirDistrito
        configurarZoom()
        panel.setOnClickListener { cerrarPanel() }
        findViewById<View>(R.id.mapaCerrarPanel).setOnClickListener { cerrarPanel() }
        findViewById<View>(R.id.botonVolver).apply {
            contentDescription = getString(R.string.volver_inicio)
            setOnClickListener { if (!cerrarPanel()) finish() }
        }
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
        findViewById<Button>(R.id.foroReintentarBase).setOnClickListener { cargarBase() }
        cargarBase()
    }

    private fun configurarZoom() {
        val acercar = findViewById<Button>(R.id.mapaAcercar)
        val alejar = findViewById<Button>(R.id.mapaAlejar)
        acercar.setOnClickListener { mapa.cambiarZoom(2f) }
        alejar.setOnClickListener { mapa.cambiarZoom(.5f) }
        findViewById<Button>(R.id.mapaCentrar).setOnClickListener {
            buscador.setQuery("", false)
            buscador.clearFocus()
            mapa.cambiarZoom(.25f)
        }
        mapa.alCambiarZoom = { zoom ->
            acercar.isEnabled = zoom < 4f
            alejar.isEnabled = zoom > 1f
            findViewById<TextView>(R.id.mapaZoom).text = getString(R.string.mapa_zoom, zoom)
        }
        mapa.alCambiarZoom?.invoke(1f)
        mapa.alPedirDetalle = { centro, nivel, zona ->
            val version = ++versionMapa
            tareasMapa.ejecutar({
                if (version == versionMapa) ImagenMapaEmergencia(this).cargarBase(centro, nivel) else null
            }) { resultado ->
                // Si falla un cuadro de mayor resolución, la base sigue siendo navegable.
                if (version == versionMapa) resultado.getOrNull()?.let {
                    mapa.mostrarBase(it, zona)
                    findViewById<View>(R.id.foroMapaAtribucion).visibility = View.VISIBLE
                }
            }
        }
    }

    private fun cargarBase() {
        val reintentarBase = findViewById<Button>(R.id.foroReintentarBase)
        reintentarBase.visibility = View.GONE
        tareasMapa.ejecutar({
            ImagenMapaEmergencia(this).cargarBase(MapaDistritosForoView.CENTRO, MapaDistritosForoView.ACERCAMIENTO)
        }) { resultado ->
            resultado.onSuccess {
                mapa.mostrarBase(it)
                findViewById<TextView>(R.id.foroMapaAtribucion).visibility = View.VISIBLE
            }.onFailure {
                reintentarBase.visibility = View.VISIBLE
            }
        }
    }

    private fun cargarDistritos() {
        actualizar.isEnabled = false
        estado.setText(R.string.foro_cargando)
        tareas.ejecutar(foro::distritos) { resultado ->
            actualizar.isEnabled = true
            actualizar.visibility = View.VISIBLE
            resultado.onSuccess {
                distritos = it
                cargado = true
                mostrarDistritos()
            }.onFailure {
                if (it is ErrorForo && it.codigo == 401) { finish(); return@ejecutar }
                estado.text = it.mensajeForo(this)
            }
        }
    }

    private fun mostrarDistritos() {
        val consulta = normalizarBusquedaForo(buscador.query.toString())
        val visibles = distritos.filter { normalizarBusquedaForo(it.nombre).contains(consulta) }
        mapa.mostrar(visibles, seleccionado, distritos.maxOfOrNull { it.reportes } ?: 0)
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
            fila.isFocusable = distrito.reportes > 0
            fila.isSelected = distrito.id == seleccionado
            if (distrito.reportes > 0) fila.setOnClickListener { abrirDistrito(distrito) }
            lista.addView(fila)
        }
    }

    private fun abrirDistrito(distrito: DistritoForo) {
        buscador.clearFocus()
        seleccionado = distrito.id
        mostrarDistritos()
        estado.setText(R.string.foro_cargando)
        val actual = ++solicitud
        val usuario = foro.usuario
        tareas.ejecutar({ foro.publicacionesDistrito(distrito) }) { resultado ->
            if (actual != solicitud || discreta?.estaVisible() == true || foro.usuario != usuario) {
                if (foro.usuario == null && discreta?.estaVisible() == false) finish()
                return@ejecutar
            }
            mostrarDistritos()
            resultado.onSuccess { publicaciones ->
                if (publicaciones.isEmpty()) cargarDistritos()
                else mostrarPublicaciones(distrito, publicaciones)
            }.onFailure {
                if (it is ErrorForo && it.codigo == 401) finish()
                else estado.text = it.mensajeForo(this)
            }
        }
    }

    private fun mostrarPublicaciones(distrito: DistritoForo, publicaciones: List<PublicacionDistrito>) {
        val formato = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val tarjetas = findViewById<LinearLayout>(R.id.mapaPublicaciones)
        tarjetas.removeAllViews()
        publicaciones.take(5).forEach { publicacion ->
            val tarjeta = layoutInflater.inflate(R.layout.item_mapa_publicacion, tarjetas, false)
            tarjeta.findViewById<TextView>(R.id.mapaFecha).text = formato.format(Date(publicacion.fecha))
            tarjeta.findViewById<TextView>(R.id.mapaMensaje).text = publicacion.mensaje
            tarjetas.addView(tarjeta)
        }
        contenido.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        panel.visibility = View.VISIBLE
        findViewById<TextView>(R.id.mapaDistritoTitulo).apply {
            text = distrito.nombre
            requestFocus()
        }
        findViewById<ScrollView>(R.id.mapaScrollPublicaciones).scrollTo(0, 0)
    }

    private fun cerrarPanel(): Boolean {
        solicitud++
        val abierto = panel.visibility == View.VISIBLE
        panel.visibility = View.GONE
        contenido.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (cargado) mostrarDistritos()
        return abierto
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
        if (discreta == null || (discreta?.volverSiEstaVisible() != true && !cerrarPanel())) super.onBackPressed()
    }

    override fun onDestroy() {
        versionMapa++
        tareas.cerrar()
        tareasMapa.cerrar()
        super.onDestroy()
    }
}
