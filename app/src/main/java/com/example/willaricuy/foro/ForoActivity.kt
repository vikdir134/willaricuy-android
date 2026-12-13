package com.example.willaricuy.foro

import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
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
    private lateinit var botonDistrito: Button
    private lateinit var botonesFiltro: Map<FiltroForo, Button>
    private lateinit var informacion: TextView
    private lateinit var actualizar: Button
    private val foro by lazy { ForoComunitario(this) }
    private val tareas = TareasForo(this)
    private var compartidas = emptyList<PublicacionForo>()
    private var usuarioMostrado: String? = null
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
            alDarAbrazo = { publicacion ->
                repositorio.alternarAbrazo(publicacion.id)
                mostrarPublicaciones()
            },
            alVerComentarios = ::abrirComentarios
        )
        lista = findViewById(R.id.listaForo)
        lista.layoutManager = LinearLayoutManager(this)
        adaptador.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
        lista.adapter = adaptador
        vacio = findViewById(R.id.foroVacio)
        botonDistrito = findViewById<Button>(R.id.foroCambiarDistrito).apply {
            setOnClickListener { elegirDistrito() }
        }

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

    private fun cargarPublicaciones() {
        if (!verificarCuenta()) return
        val carga = ++versionCarga
        val usuarioSolicitante = foro.usuario
        if (usuarioMostrado != usuarioSolicitante) {
            compartidas = compartidas.filter { it.estado == EstadoForo.APROBADA }.map { it.copy(propia = false) }
            mostrarPublicaciones()
        }
        actualizar.isEnabled = false
        informacion.setText(R.string.foro_cargando)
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
                informacion.setText(R.string.foro_consultar)
                mostrarPublicaciones()
            }.onFailure { informacion.text = it.mensajeForo(this) }
        }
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
                if (opcion == FiltroForo.MI_DISTRITO && repositorio.miDistrito.isBlank()) elegirDistrito()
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
        botonDistrito.visibility = if (filtro == FiltroForo.MI_DISTRITO) View.VISIBLE else View.GONE
        botonDistrito.text = if (distrito.isBlank()) {
            getString(R.string.foro_elegir_distrito)
        } else {
            getString(R.string.foro_cambiar_distrito, distrito)
        }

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

    private fun elegirDistrito() {
        val campo = EditText(this).apply {
            setHint(R.string.foro_distrito)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            filters = arrayOf(InputFilter.LengthFilter(60))
            setText(repositorio.miDistrito)
        }
        val dialogo = AlertDialog.Builder(this)
            .setTitle(R.string.foro_elegir_distrito)
            .setMessage(R.string.foro_distrito_ayuda)
            .setView(conMargen(campo))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.foro_guardar, null)
            .show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val distrito = campo.text.toString().trim()
            if (distrito.isEmpty()) {
                campo.error = getString(R.string.foro_distrito_falta)
                return@setOnClickListener
            }
            repositorio.miDistrito = distrito
            mostrarPublicaciones(volverAlInicio = true)
            dialogo.dismiss()
        }
    }

    private fun abrirComentarios(publicacion: PublicacionForo) {
        buscador.clearFocus()
        val campo = EditText(this).apply {
            setHint(R.string.foro_texto_comentario)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters = arrayOf(InputFilter.LengthFilter(400))
            maxLines = 4
        }
        val comentarios = publicacion.comentarios.joinToString("\n\n")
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
            repositorio.comentar(publicacion.id, comentario)
            mostrarPublicaciones()
            dialogo.dismiss()
        }
    }

    private fun conMargen(campo: EditText): FrameLayout = FrameLayout(this).apply {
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
