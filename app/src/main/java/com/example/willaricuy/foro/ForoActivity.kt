package com.example.willaricuy.foro

import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Spinner
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.willaricuy.cuenta.SesionManager
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import kotlin.math.roundToInt

class ForoActivity : AppCompatActivity() {
    private lateinit var repositorio: RepositorioForo
    private lateinit var vistaDiscreta: VistaDiscreta
    private lateinit var adaptador: PublicacionesForoAdapter
    private lateinit var buscador: SearchView
    private lateinit var lista: RecyclerView
    private lateinit var vacio: TextView
    private lateinit var selectorDistrito: Spinner
    private var distritos = emptyList<DistritoForo>()
    private lateinit var botonesFiltro: Map<FiltroForo, Button>
    private lateinit var informacion: TextView
    private lateinit var actualizar: Button
    private val foro by lazy { ForoComunitario(this) }
    private val tareas = TareasForo(this)
    private var compartidas = emptyList<PublicacionForo>()
    private var usuarioMostrado: String? = null
    private val enviandoAbrazo = mutableSetOf<String>()
    private var versionCarga = 0
    private var filtro = FiltroForo.TODOS

    private val abrirPublicacion = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        if (resultado.resultCode == RESULT_OK) {
            filtro = FiltroForo.MIS_PUBLICACIONES
            buscador.setQuery("", false)
            mostrarPublicaciones(volverAlInicio = true)
            Toast.makeText(this, R.string.foro_enviado_revision, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (foro.usuario == null) { avisarSinCuenta(); return }
        setContentView(R.layout.activity_foro)
        repositorio = RepositorioForo(this)
        vistaDiscreta = VistaDiscreta(this)
        filtro = FiltroForo.values().firstOrNull { it.name == savedInstanceState?.getString("filtro") }
            ?: FiltroForo.TODOS

        configurarEncabezado()
        adaptador = PublicacionesForoAdapter(
            alDarAbrazo = ::alternarAbrazo,
            alVerComentarios = ::abrirComentarios
        )
        lista = findViewById(R.id.listaForo)
        lista.layoutManager = LinearLayoutManager(this)
        adaptador.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        lista.adapter = adaptador
        vacio = findViewById(R.id.foroVacio)
        selectorDistrito = findViewById(R.id.foroCambiarDistrito)
        configurarSelector()

        configurarFiltros()
        configurarBusqueda(savedInstanceState?.getString("consulta").orEmpty())
        configurarAccionesForo()
        mostrarPublicaciones()
        if (savedInstanceState?.getBoolean("pantallaOculta") == true) vistaDiscreta.mostrar()
    }

    override fun onResume() {
        super.onResume()
        if (!::vistaDiscreta.isInitialized) return
        if (!verificarCuenta()) return
        val aprobador = SesionManager.obtener(this).cuenta()?.usuario?.rol == "APROBADOR"
        findViewById<Button>(R.id.foroNuevaPublicacion).apply {
            setText(if (aprobador) R.string.revisar_publicaciones else R.string.foro_nueva_publicacion)
            setOnClickListener {
                buscador.clearFocus()
                when {
                    !foro.configurado -> Toast.makeText(this@ForoActivity, R.string.foro_sin_servidor, Toast.LENGTH_LONG).show()
                    !verificarCuenta() -> Unit
                    aprobador -> startActivity(Intent(this@ForoActivity, RevisionForoActivity::class.java))
                    else -> abrirPublicacion.launch(Intent(this@ForoActivity, PublicarForoActivity::class.java))
                }
            }
        }
        if (foro.configurado) cargarPublicaciones()
    }

    private fun avisarSinCuenta() {
        Toast.makeText(this, R.string.foro_requiere_cuenta, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun verificarCuenta(): Boolean {
        if (foro.usuario != null) return true
        compartidas = emptyList()
        if (::adaptador.isInitialized) adaptador.submitList(emptyList())
        if (::vistaDiscreta.isInitialized && vistaDiscreta.estaVisible()) return false
        if (!isFinishing) avisarSinCuenta()
        return false
    }

    private fun configurarAccionesForo() {
        informacion = findViewById(R.id.foroInformacion)
        actualizar = findViewById(R.id.foroActualizar)
        if (foro.configurado) findViewById<View>(R.id.foroAccionesCuenta).visibility = View.VISIBLE
        actualizar.setOnClickListener { cargarPublicaciones() }
        findViewById<Button>(R.id.foroAbrirCuenta).setOnClickListener {
            if (verificarCuenta()) startActivity(Intent(this, CuentaForoActivity::class.java))
        }
        findViewById<ImageButton>(R.id.foroAbrirMapa).setOnClickListener {
            if (verificarCuenta()) startActivity(Intent(this, MapaForoActivity::class.java))
        }
    }

    private fun cargarPublicaciones(mostrarProgreso: Boolean = true) {
        if (!verificarCuenta()) return
        val carga = ++versionCarga
        val usuarioSolicitante = foro.usuario
        if (usuarioMostrado != usuarioSolicitante) {
            compartidas = emptyList()
            repositorio = RepositorioForo(this)
            mostrarPublicaciones()
        }
        actualizar.isEnabled = false
        if (mostrarProgreso) {
            informacion.visibility = View.VISIBLE
            informacion.setText(R.string.foro_cargando)
        }
        tareas.ejecutar(foro::publicaciones) { resultado ->
            if (carga != versionCarga || !verificarCuenta()) return@ejecutar
            if (usuarioSolicitante != foro.usuario) {
                cargarPublicaciones()
                return@ejecutar
            }
            actualizar.isEnabled = true
            resultado.onSuccess {
                compartidas = it
                usuarioMostrado = usuarioSolicitante
                if (distritos.isEmpty()) cargarDistritos()
                informacion.visibility = View.GONE
                mostrarPublicaciones()
            }.onFailure { mostrarError(it) }
        }
    }

    private fun mostrarError(error: Throwable) {
        informacion.text = error.mensajeForo(this)
        informacion.visibility = View.VISIBLE
    }

    private fun configurarEncabezado() {
        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.foro_titulo)
        findViewById<ImageButton>(R.id.botonVolver).apply {
            visibility = View.VISIBLE
            contentDescription = getString(R.string.foro_volver_guia)
            setOnClickListener { finish() }
        }
        findViewById<Button>(R.id.botonOcultar).setOnClickListener {
            buscador.clearFocus()
            vistaDiscreta.mostrar()
        }
    }

    private fun configurarFiltros() {
        botonesFiltro = mapOf(
            FiltroForo.TODOS to findViewById<Button>(R.id.foroFiltroTodos),
            FiltroForo.RECIENTES to findViewById<Button>(R.id.foroFiltroRecientes),
            FiltroForo.MI_DISTRITO to findViewById<Button>(R.id.foroFiltroDistrito),
            FiltroForo.MIS_PUBLICACIONES to findViewById<Button>(R.id.foroFiltroPropias)
        )
        botonesFiltro.forEach { (opcion, boton) ->
            boton.setOnClickListener {
                buscador.clearFocus()
                filtro = opcion
                mostrarPublicaciones(volverAlInicio = true)
                configurarSelector()
                if (opcion == FiltroForo.MI_DISTRITO && selectorDistrito.selectedItemPosition <= 0) {
                    if (distritos.isEmpty()) cargarDistritos() else selectorDistrito.performClick()
                }
            }
        }
    }

    private fun configurarBusqueda(consulta: String) {
        buscador = findViewById(R.id.buscarForo)
        buscador.setQuery(consulta, false)
        buscador.clearFocus()
        buscador.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextChange(nuevoTexto: String): Boolean {
                mostrarPublicaciones(volverAlInicio = true)
                return true
            }

            override fun onQueryTextSubmit(consulta: String): Boolean {
                buscador.clearFocus()
                return true
            }
        })
    }

    private fun mostrarPublicaciones(volverAlInicio: Boolean = false) {
        if (!verificarCuenta()) return
        val consulta = buscador.query.toString()
        val distrito = repositorio.miDistrito
        val publicaciones = repositorio.publicaciones(filtro, consulta, compartidas.takeIf { foro.configurado })

        botonesFiltro.forEach { (opcion, boton) -> boton.isSelected = opcion == filtro }

        adaptador.submitList(publicaciones) {
            if (volverAlInicio && publicaciones.isNotEmpty()) lista.scrollToPosition(0)
        }
        if (publicaciones.isEmpty()) {
            lista.visibility = View.GONE
            vacio.setText(mensajeVacio(consulta, distrito))
            vacio.visibility = View.VISIBLE
        } else {
            lista.visibility = View.VISIBLE
            vacio.visibility = View.GONE
        }
    }

    private fun mensajeVacio(consulta: String, distrito: String): Int = when {
        filtro == FiltroForo.MI_DISTRITO && distrito.isBlank() -> R.string.foro_vacio_sin_distrito
        consulta.isNotBlank() -> R.string.foro_vacio_busqueda
        filtro == FiltroForo.RECIENTES -> R.string.foro_vacio_recientes
        filtro == FiltroForo.MI_DISTRITO -> R.string.foro_vacio_distrito
        filtro == FiltroForo.MIS_PUBLICACIONES -> R.string.foro_vacio_propias
        else -> R.string.foro_vacio
    }

    private fun alternarAbrazo(publicacion: PublicacionForo) {
        if (!verificarCuenta() || !enviandoAbrazo.add(publicacion.id)) return
        tareas.ejecutar({ foro.abrazo(publicacion.id, !publicacion.abrazoEnviado) }) { resultado ->
            enviandoAbrazo.remove(publicacion.id)
            if (!verificarCuenta()) return@ejecutar
            resultado.onSuccess {
                // Mostrar el abrazo confirmado sin desplazar la tarjeta durante la recarga.
                val activo = !publicacion.abrazoEnviado
                compartidas = compartidas.map {
                    if (it.id != publicacion.id || it.abrazoEnviado == activo) it
                    else it.copy(abrazoEnviado = activo,
                        abrazos = (it.abrazos + if (activo) 1 else -1).coerceAtLeast(0))
                }
                mostrarPublicaciones()
                cargarPublicaciones(mostrarProgreso = false)
            }
                .onFailure { mostrarError(it) }
        }
    }

    private var abriendo = false
    private fun <T> cargarDialogo(operacion: () -> T, mostrar: (T) -> Unit) {
        val usuario = foro.usuario ?: return
        if (abriendo) return
        abriendo = true
        informacion.visibility = View.VISIBLE
        informacion.setText(R.string.foro_cargando)
        tareas.ejecutar(operacion) { resultado ->
            abriendo = false
            if (!verificarCuenta() || foro.usuario != usuario) return@ejecutar
            informacion.visibility = View.GONE
            if (vistaDiscreta.estaVisible() || !hasWindowFocus()) return@ejecutar
            resultado.onSuccess(mostrar).onFailure { mostrarError(it) }
        }
    }

    private fun cargarDistritos() {
        tareas.ejecutar(foro::distritos) { resultado ->
            if (!verificarCuenta()) return@ejecutar
            resultado.onSuccess {
                distritos = it
                configurarSelector()
            }.onFailure {
                informacion.visibility = View.VISIBLE
                informacion.text = it.mensajeForo(this)
            }
        }
    }

    private fun configurarSelector() {
        val actual = if (filtro == FiltroForo.MI_DISTRITO) repositorio.miDistrito else ""
        selectorDistrito.configurarDistritos(distritos, actual) { nombre ->
            if (nombre.isBlank()) filtro = FiltroForo.TODOS
            else {
                repositorio.miDistrito = nombre
                filtro = FiltroForo.MI_DISTRITO
            }
            buscador.clearFocus()
            mostrarPublicaciones(volverAlInicio = true)
        }
    }

    private fun abrirComentarios(publicacion: PublicacionForo) =
        cargarDialogo({ foro.comentarios(publicacion.id) }) { mensajes ->
            mostrarComentarios(publicacion, mensajes)
        }

    private fun mostrarComentarios(publicacion: PublicacionForo, mensajes: List<String>) {
        var intento: Pair<String, String>? = null
        val campo = EditText(this).apply {
            setHint(R.string.foro_texto_comentario)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters = arrayOf(InputFilter.LengthFilter(400))
            maxLines = 4
        }
        val comentarios = mensajes.joinToString("\n\n")
            .ifEmpty { getString(R.string.foro_comentarios_vacios) }
        val dialogo = AlertDialog.Builder(this)
            .setTitle(R.string.foro_comentarios)
            .setMessage(comentarios)
            .setView(conMargen(campo))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.foro_comentar, null)
            .show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val comentario = campo.text.toString().trim()
            if (comentario.isEmpty()) {
                campo.error = getString(R.string.foro_texto_falta)
                return@setOnClickListener
            }
            val boton = dialogo.getButton(AlertDialog.BUTTON_POSITIVE)
            if (!boton.isEnabled) return@setOnClickListener
            val clave = intento?.takeIf { it.first == comentario }?.second ?: java.util.UUID.randomUUID().toString()
            intento = comentario to clave
            boton.isEnabled = false
            campo.isEnabled = false
            tareas.ejecutar({ foro.comentar(publicacion.id, comentario, clave) }) { resultado ->
                resultado.onSuccess {
                    dialogo.dismiss()
                    cargarPublicaciones()
                }.onFailure {
                    boton.isEnabled = true
                    campo.isEnabled = true
                    campo.error = it.mensajeForo(this)
                }
            }
        }
    }

    private fun conMargen(campo: View): FrameLayout = FrameLayout(this).apply {
        val margen = (24 * resources.displayMetrics.density).roundToInt()
        setPadding(margen, 0, margen, 0)
        addView(campo, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::buscador.isInitialized) return
        outState.putString("filtro", filtro.name)
        outState.putString("consulta", buscador.query.toString())
        outState.putBoolean("pantallaOculta", vistaDiscreta.estaVisible())
    }

    @Deprecated("Se conserva el comportamiento de Atrás de las demás pantallas.")
    override fun onBackPressed() {
        if (!::vistaDiscreta.isInitialized || !vistaDiscreta.volverSiEstaVisible()) super.onBackPressed()
    }

    override fun onDestroy() {
        tareas.cerrar()
        super.onDestroy()
    }
}
