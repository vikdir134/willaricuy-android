package com.example.willaricuy

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.example.willaricuy.cuenta.CuentaActivity
import org.json.JSONArray
import org.json.JSONObject

class AyudaProfesionalActivity : PantallaPrivada() {
    private val contenedorProfesionales by lazy { findViewById<LinearLayout>(R.id.contenedorProfesionales) }
    private val accion by lazy { findViewById<Button>(R.id.accionAyuda) }
    private val directorio by lazy { findViewById<Button>(R.id.abrirDirectorio) }
    private val bandeja by lazy { findViewById<Button>(R.id.abrirBandeja) }
    private val aviso by lazy { findViewById<TextView>(R.id.avisoAyuda) }
    private val reloj = Handler(Looper.getMainLooper())
    private var categoriaSeleccionada = "Todos"
    private var verChats = false
    private var rol = ""
    private var perfiles = emptyList<ProfesionalAyuda>()
    private var chats = JSONArray()
    private var version = 0
    private val chips by lazy {
        listOf(
            findViewById<TextView>(R.id.chipTodos) to "Todos",
            findViewById<TextView>(R.id.chipPsicologia) to "Psicología",
            findViewById<TextView>(R.id.chipLegal) to "Asesoría legal",
            findViewById<TextView>(R.id.chipSocial) to "Trabajo social"
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preparar(R.layout.activity_ayuda_profesional, R.string.info_profesional_titulo, savedInstanceState)
        categoriaSeleccionada = savedInstanceState?.getString("categoria") ?: "Todos"
        verChats = savedInstanceState?.getBoolean("chats") == true
        chips.forEach { (vista, categoria) ->
            vista.setOnClickListener {
                categoriaSeleccionada = categoria
                mostrar()
            }
        }
        directorio.setOnClickListener { verChats = false; mostrar() }
        bandeja.setOnClickListener { verChats = true; mostrar(); cargar() }
    }

    override fun onResume() {
        super.onResume()
        contenedorProfesionales.removeAllViews()
        findViewById<View>(R.id.pestanasAyuda).visibility = View.GONE
        findViewById<View>(R.id.filtrosAyuda).visibility = View.GONE
        perfiles = emptyList()
        chats = JSONArray()
        if (sesiones.cuenta() == null) {
            estado.setText(R.string.ayuda_ingresar)
            accion.visibility = View.VISIBLE
            accion.setText(R.string.foro_iniciar_sesion)
            accion.setOnClickListener {
                startActivity(Intent(this, CuentaActivity::class.java).putExtra("modo", CuentaActivity.LOGIN))
            }
        } else {
            estado.setText(R.string.foro_cargando)
            cargar()
        }
    }

    private fun cargar() {
        reloj.removeCallbacksAndMessages(null)
        val v = ++version
        accion.visibility = View.GONE
        solicitar({ pedir(it, "/api/ayuda").comoJson()!! }, {
            accion.visibility = View.VISIBLE
            accion.setText(R.string.ayuda_reintentar)
            accion.setOnClickListener { cargar() }
        }) { datos ->
            if (version != v) return@solicitar
            val rolAnterior = rol
            rol = datos.getString("rol")
            if (rol != "USUARIO") verChats = rol == "PROFESIONAL"
            val lista = datos.getJSONArray("profesionales")
            perfiles = List(lista.length()) { i ->
                val p = lista.getJSONObject(i)
                ProfesionalAyuda(p.getString("id"), p.getString("nombre"), p.getString("categoria"),
                    p.getString("especialidad"), p.getBoolean("demo"))
            }
            val anteriores = chats
            chats = datos.getJSONArray("chats")
            if (rolAnterior != rol || contenedorProfesionales.childCount == 0 ||
                anteriores.toString() != chats.toString() || estado.text.isNotEmpty()) mostrar()
            if (verChats) reloj.postDelayed({ cargar() }, 6000)
        }
    }

    private fun mostrar() {
        val profesional = rol == "PROFESIONAL"
        findViewById<TextView>(R.id.tituloEncabezado).setText(
            if (profesional) R.string.ayuda_pro_titulo else R.string.info_profesional_titulo)
        findViewById<TextView>(R.id.subtituloAyuda).setText(
            if (profesional) R.string.ayuda_pro_subtitulo else R.string.ayuda_prof_subtitulo)
        findViewById<View>(R.id.pestanasAyuda).visibility = if (rol == "USUARIO") View.VISIBLE else View.GONE
        findViewById<View>(R.id.filtrosAyuda).visibility = if (verChats) View.GONE else View.VISIBLE
        directorio.isSelected = !verChats
        bandeja.isSelected = verChats
        aviso.setText(when {
            profesional -> R.string.ayuda_pro_info
            perfiles.any { it.demo } -> R.string.ayuda_demo
            else -> R.string.banner_confidencialidad
        })
        contenedorProfesionales.removeAllViews()
        if (verChats) {
            for (i in 0 until chats.length()) agregarChat(chats.getJSONObject(i))
        } else {
            actualizarEstilosChips(chips)
            perfiles.filter { categoriaSeleccionada == "Todos" || it.categoria == categoriaSeleccionada }
                .forEach { contenedorProfesionales.addView(crearTarjetaProfesional(it)) }
        }
        estado.text = when {
            contenedorProfesionales.childCount > 0 -> ""
            profesional -> getString(R.string.ayuda_pro_vacio)
            verChats -> getString(R.string.ayuda_chats_vacio)
            else -> getString(R.string.ayuda_sin_perfiles)
        }
    }

    private fun agregarChat(chat: JSONObject) {
        val fila = layoutInflater.inflate(R.layout.item_bandeja, contenedorProfesionales, false)
        val nombre = chat.getString("nombre")
        fila.findViewById<TextView>(R.id.inicialFila).apply {
            text = nombre.take(1).uppercase()
            if (!chat.getBoolean("propio")) setBackgroundResource(R.drawable.circulo_salvia)
        }
        fila.findViewById<TextView>(R.id.tituloFila).text = nombre
        fila.findViewById<TextView>(R.id.fechaFila).text = fecha(chat.getLong("fecha"))
        val resumen = chat.getString("resumen")
        fila.findViewById<TextView>(R.id.resumenFila).text =
            if (chat.getBoolean("propio")) getString(R.string.ayuda_tu_mensaje, resumen) else resumen
        fila.setOnClickListener { abrirChat(chat.getString("id"), nombre, chat.getBoolean("demo")) }
        contenedorProfesionales.addView(fila)
    }

    private fun abrirChat(id: String, nombre: String, demo: Boolean) {
        startActivity(Intent(this, ChatProfesionalActivity::class.java)
            .putExtra("otro", id).putExtra("nombre", nombre).putExtra("demo", demo))
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun actualizarEstilosChips(chips: List<Pair<TextView, String>>) {
        for (par in chips) {
            val activo = par.second == categoriaSeleccionada
            par.first.setBackgroundResource(
                if (activo) R.drawable.chip_turquesa_activo else R.drawable.chip_blanco_inactivo
            )
            par.first.setTextColor(
                ContextCompat.getColor(this, if (activo) R.color.blanco else R.color.texto)
            )
        }
    }

    private fun crearTarjetaProfesional(prof: ProfesionalAyuda): View {
        val fuenteNunito = ResourcesCompat.getFont(this, R.font.nunito_extrabold)
        val fuenteInterBold = ResourcesCompat.getFont(this, R.font.inter_bold)

        val tarjeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.fondo_pildora_faq)
            elevation = 3f
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }

        // Fila superior: Avatar circular con inicial + Nombre + Especialidad
        val filaSuperior = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val fondoAvatar = when (prof.categoria) {
            "Psicología" -> R.drawable.circulo_azul
            "Trabajo social" -> R.drawable.circulo_salvia
            else -> R.drawable.circulo_coral
        }

        val avatar = TextView(this).apply {
            text = prof.nombre.take(1).uppercase()
            textSize = 20f
            typeface = fuenteNunito ?: Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@AyudaProfesionalActivity, R.color.blanco))
            gravity = Gravity.CENTER
            setBackgroundResource(fondoAvatar)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }

        val columnaTexto = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        }

        val tvNombre = TextView(this).apply {
            text = prof.nombre
            textSize = 16f
            typeface = fuenteNunito ?: Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@AyudaProfesionalActivity, R.color.texto))
        }

        val tvEspecialidad = TextView(this).apply {
            text = prof.especialidad
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@AyudaProfesionalActivity, R.color.texto_secundario))
            setPadding(0, 6, 0, 0)
        }

        columnaTexto.addView(tvNombre)
        columnaTexto.addView(tvEspecialidad)
        filaSuperior.addView(avatar)
        filaSuperior.addView(columnaTexto)

        // Fila intermedia: Estado de disponibilidad + Píldora de categoría
        val filaEstado = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12); bottomMargin = dp(12) }
        }

        val colorEstado = R.color.turquesa_oscuro
        val tvEstado = TextView(this).apply {
            setText(if (prof.demo) R.string.ayuda_demo_corto else R.string.ayuda_disponible)
            textSize = 12f
            typeface = fuenteInterBold ?: Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@AyudaProfesionalActivity, colorEstado))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val emojiCategoria = when (prof.categoria) {
            "Psicología" -> "🧠"
            "Asesoría legal" -> "⚖️"
            else -> "🤝"
        }

        val badgeCategoria = TextView(this).apply {
            text = getString(R.string.ayuda_categoria, emojiCategoria, prof.categoria)
            textSize = 11f
            typeface = fuenteInterBold ?: Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@AyudaProfesionalActivity, R.color.texto_secundario))
            setBackgroundResource(R.drawable.etiqueta_beige)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }

        filaEstado.addView(tvEstado)
        filaEstado.addView(badgeCategoria)

        val botonContactar = Button(this).apply {
            text = getString(R.string.ayuda_abrir)
            textSize = 14f
            isAllCaps = false
            typeface = fuenteInterBold ?: Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(this@AyudaProfesionalActivity, R.color.blanco))
            setBackgroundResource(R.drawable.fondo_turquesa)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
            setOnClickListener {
                abrirChat(prof.id, prof.nombre, prof.demo)
            }
        }

        tarjeta.addView(filaSuperior)
        tarjeta.addView(filaEstado)
        if (rol == "USUARIO") tarjeta.addView(botonContactar)

        return tarjeta
    }

    override fun onPause() {
        ++version
        reloj.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("categoria", categoriaSeleccionada)
        outState.putBoolean("chats", verChats)
        super.onSaveInstanceState(outState)
    }
}
