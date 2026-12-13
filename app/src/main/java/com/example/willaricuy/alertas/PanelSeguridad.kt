package com.example.willaricuy.alertas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.willaricuy.R
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.roundToInt

internal class PanelSeguridad(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val coral = Color.rgb(195, 84, 57)
    private val azul = Color.rgb(55, 94, 191)
    private val policia = Color.rgb(15, 106, 146)
    private val salud = Color.rgb(21, 123, 89)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun texto(tamano: Float, tono: Int, recurso: Int? = null) = TextView(context).apply {
        textSize = tamano
        setTextColor(tono)
        if (recurso != null) setText(recurso)
        setPadding(dp(4), dp(4), dp(4), dp(4))
    }
    private val tinta = ContextCompat.getColor(context, R.color.texto)
    private val estado = texto(13f, tinta)
    private val imagen = ImageView(context)
    private val personas = texto(14f, azul)
    private val comisarias = texto(14f, policia)
    private val hospitales = texto(14f, salud)
    private val servicios = texto(13f, tinta)
    private val leyenda = texto(14f, coral, R.string.mapa_leyenda)
    private val posiciones = texto(13f, tinta)
    private var zoom = 14
    private var generacion = 0
    private var local = false
    private var fondoCentro: PuntoMapa? = null
    private val explicacion = texto(12f, tinta, R.string.mapa_zonas)
    private var centro: PuntoMapa? = null
    private var celda: PuntoMapa? = null
    private var ayudantes = emptyList<ZonaAyuda>()
    private var base: Bitmap? = null
    private var cercanos: List<ServicioCercano>? = null
    private var intento = 0L
    private var fallo = false
    private var tareaMapa: Future<*>? = null
    private var tareaServicios: Future<*>? = null
    private var version = 0

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(Color.WHITE) }
        setPadding(dp(12), dp(10), dp(12), dp(10))
        addView(texto(17f, tinta, R.string.mapa_seguridad).apply { paint.isFakeBoldText = true })
        addView(estado)
        imagen.contentDescription = context.getString(R.string.mapa_seguridad)
        addView(imagen, LayoutParams(LayoutParams.MATCH_PARENT, dp(255)))
        addView(texto(12f, tinta, R.string.mapa_emergencia_atribucion).apply {
            setOnClickListener {
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://www.openstreetmap.org/copyright"))) }
            }
        })
        addView(LinearLayout(context).apply {
            listOf("− Alejar" to -1, "+ Acercar" to 1).forEach { (rotulo, paso) ->
                addView(android.widget.Button(context).apply {
                    text = rotulo
                    isAllCaps = false
                    setOnClickListener {
                        val siguiente = (zoom + paso).coerceIn(12, 18)
                        if (siguiente != zoom || base == null) {
                            zoom = siguiente
                            centro?.let { cargarMapa(it) }
                        }
                    }
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
        })
        addView(leyenda)
        addView(posiciones)
        addView(LinearLayout(context).apply {
            listOf(personas, comisarias, hospitales).forEach {
                it.gravity = Gravity.CENTER
                it.paint.isFakeBoldText = true
                addView(it, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
        })
        addView(explicacion)
        addView(servicios)
    }

    private fun horaLocal(iso: String): String {
        val formato = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
        formato.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return runCatching { android.text.format.DateFormat.format("HH:mm:ss", formato.parse(iso)!!).toString() }.getOrDefault("")
    }

    fun mostrar(punto: PuntoMapa, zonas: List<ZonaAyuda>? = null, precisa: Boolean = false,
                hora: String = "", receptor: Boolean = false, miPunto: PuntoMapa? = null) {
        visibility = VISIBLE
        personas.visibility = if (zonas == null) GONE else VISIBLE
        explicacion.visibility = personas.visibility
        ayudantes = zonas.orEmpty()
        referencia = miPunto
        explicacion.text = if (precisa) "Azul · Ayudantes que comparten su GPS. Se muestra el último punto recibido."
            else context.getString(R.string.mapa_zonas)
        leyenda.text = when {
            receptor && precisa -> "Rojo · Quien pidió ayuda     Azul · Tú"
            receptor -> "Zona aproximada de la solicitud"
            else -> context.getString(R.string.mapa_leyenda)
        }
        posiciones.text = if (precisa) buildString {
            append("Último GPS · ${horaLocal(hora)}\n${punto.latitud}, ${punto.longitud}")
            ayudantes.forEachIndexed { i, persona ->
                append("\nAyudante ${i+1} · ${horaLocal(persona.actualizadaEn)}\n${persona.latitud}, ${persona.longitud}")
            }
        } else ""
        posiciones.visibility = if (precisa) VISIBLE else GONE
        centro = punto
        val referenciaFondo = fondoCentro
        val pos = referenciaFondo?.let { ImagenMapaEmergencia.posicionEnImagen(punto, it, zoom) }
        if (pos == null || pos.x !in 130f..470f || pos.y !in 130f..470f || (base == null && tareaMapa == null)) {
            cargarMapa(punto)
        }
        val zona = ServiciosCercanos.celda(punto)
        if (celda != zona || (fallo && SystemClock.elapsedRealtime() - intento > 60000)) {
            celda = zona
            fallo = false
            intento = SystemClock.elapsedRealtime()
            tareaServicios?.cancel(true)
            val turno = ++generacion
            cercanos = ServiciosCercanos.guardados(zona)
            local = cercanos == null
            if (local) tareaServicios = executor.submit {
                val respaldo = runCatching { ServiciosCercanos.respaldo(context.applicationContext) }.getOrDefault(emptyList())
                post {
                    if (turno == generacion && local) {
                        cercanos = respaldo
                        pintar()
                    }
                }
                if (Thread.currentThread().isInterrupted) return@submit
                val datos = runCatching { ServiciosCercanos.consultar(zona) }.getOrNull()
                post {
                    if (turno != generacion) return@post
                    fallo = datos == null
                    local = fallo
                    cercanos = datos ?: respaldo
                    pintar()
                }
            }
        }
        pintar()
    }

    private var referencia: PuntoMapa? = null

    private fun cargarMapa(punto: PuntoMapa) {
        val nivel = zoom
        base = null
        fondoCentro = punto
        imagen.setImageDrawable(null)
        imagen.visibility = GONE
        estado.visibility = VISIBLE
        estado.setText(R.string.mapa_emergencia_cargando)
        tareaMapa?.cancel(true)
        val solicitud = ++version
        tareaMapa = mapas.submit {
            val mapa = runCatching { ImagenMapaEmergencia(context.applicationContext).cargarBase(punto, nivel) }.getOrNull()
            post {
                if (version != solicitud) return@post
                tareaMapa = null
                base = mapa
                estado.setText(R.string.mapa_emergencia_error)
                estado.visibility = if (mapa == null) VISIBLE else GONE
                imagen.visibility = if (mapa == null) GONE else VISIBLE
                pintar()
            }
        }
    }

    private fun pintar() {
        val origen = centro ?: return
        val todos = cercanos?.filter { it.distancia(origen) <= 2000 }?.sortedBy { it.distancia(origen) }
            ?.distinctBy { it.nombre.lowercase() to ServiciosCercanos.celda(it.punto) }
        val lugares = todos?.takeUnless { local && it.isEmpty() }
        fun contador(vista: TextView, cantidad: Int?, etiqueta: Int) {
            vista.text = context.getString(R.string.mapa_conteo, cantidad?.toString() ?: "—", context.getString(etiqueta))
        }
        contador(personas, ayudantes.size, R.string.mapa_personas)
        contador(comisarias, lugares?.count { !it.hospital }, R.string.mapa_policia)
        contador(hospitales, lugares?.count { it.hospital }, R.string.mapa_salud)
        val nota = when {
            local && lugares != null -> "Referencia local de Lima y Callao · OpenStreetMap, dic. 2026"
            fallo -> context.getString(R.string.mapa_sin_datos)
            lugares == null -> "Consultando centros cercanos…"
            lugares.isEmpty() -> "Sin comisarías ni hospitales identificados a 2 km."
            else -> "Centros a 2 km"
        }
        val seleccion = lugares.orEmpty().groupBy { it.hospital }.values.flatMap { it.take(3) }
        servicios.text = (listOf(nota) + seleccion.map {
            context.getString(R.string.mapa_distancia, it.nombre, it.distancia(origen))
        }).joinToString("\n")
        servicios.visibility = if (servicios.text.isEmpty()) GONE else VISIBLE
        val fondo = base ?: return
        val copia = fondo.copy(Bitmap.Config.ARGB_8888, true) ?: return
        val canvas = Canvas(copia)
        val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        fun marcar(punto: PuntoMapa, color: Int, rotulo: String, radio: Float) {
            val pos = ImagenMapaEmergencia.posicionEnImagen(punto, fondoCentro ?: return, zoom)
            fun circulo(r: Float, tono: Int) {
                pincel.color = tono
                canvas.drawCircle(pos.x, pos.y, r, pincel)
            }
            if (radio > 0) circulo(radio, color and 0xffffff or 0x38000000)
            circulo(20f, Color.WHITE)
            circulo(17f, color)
            pincel.color = Color.WHITE
            canvas.drawText(rotulo, pos.x, pos.y + 7f, pincel)
        }
        lugares.orEmpty().forEach {
            marcar(it.punto, if (it.hospital) salud else policia, if (it.hospital) "+" else "P", 0f)
        }
        val personasVisibles = ayudantes.map { PuntoMapa(it.latitud, it.longitud, false) } + listOfNotNull(referencia)
        personasVisibles.forEachIndexed { i, p -> marcar(p, azul, if (referencia != null) "T" else (i + 1).toString(), 0f) }
        val puntoRojo = ImagenMapaEmergencia.posicionEnImagen(origen, fondoCentro ?: return, zoom)
        if (personasVisibles.any {
                val otro = ImagenMapaEmergencia.posicionEnImagen(it, fondoCentro ?: return, zoom)
                kotlin.math.hypot(otro.x - puntoRojo.x, otro.y - puntoRojo.y) < 24f
            }) {
            pincel.color = azul
            canvas.drawCircle(puntoRojo.x, puntoRojo.y, 27f, pincel)
        }
        marcar(origen, coral, if (origen.aproximado) "≈" else "", if (origen.aproximado) 65f else 0f)
        imagen.setImageBitmap(copia)
    }

    fun limpiar() {
        version++
        generacion++
        referencia = null
        fondoCentro = null
        posiciones.text = ""
        tareaMapa?.cancel(true)
        tareaServicios?.cancel(true)
        tareaMapa = null
        centro = null
        celda = null
        base = null
        cercanos = null
        ayudantes = emptyList()
        imagen.setImageDrawable(null)
        servicios.text = ""
        visibility = View.GONE
    }

    override fun onDetachedFromWindow() {
        limpiar()
        super.onDetachedFromWindow()
    }

    private companion object {
        val mapas = Executors.newFixedThreadPool(2)
        val executor = Executors.newFixedThreadPool(3)
    }
}
