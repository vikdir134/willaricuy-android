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
        addView(texto(12f, tinta, R.string.mapa_emergencia_atribucion))
        addView(texto(14f, coral, R.string.mapa_leyenda))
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

    fun mostrar(punto: PuntoMapa, zonas: List<ZonaAyuda>? = null) {
        visibility = VISIBLE
        personas.visibility = if (zonas == null) GONE else VISIBLE
        explicacion.visibility = personas.visibility
        ayudantes = zonas.orEmpty()
        if (centro != punto || (base == null && tareaMapa == null)) {
            centro = punto
            base = null
            imagen.setImageDrawable(null)
            imagen.visibility = GONE
            estado.visibility = VISIBLE
            estado.setText(R.string.mapa_emergencia_cargando)
            tareaMapa?.cancel(true)
            val solicitud = ++version
            tareaMapa = executor.submit {
                val mapa = runCatching { ImagenMapaEmergencia(context.applicationContext).cargarBase(punto, ZOOM) }.getOrNull()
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
        val zona = ServiciosCercanos.celda(punto)
        if (celda != zona || (fallo && SystemClock.elapsedRealtime() - intento > 90000)) {
            celda = zona
            cercanos = null
            fallo = false
            intento = SystemClock.elapsedRealtime()
            tareaServicios?.cancel(true)
            tareaServicios = executor.submit {
                val datos = runCatching { ServiciosCercanos.consultar(zona) }.getOrNull()
                post {
                    if (celda != zona) return@post
                    cercanos = datos
                    fallo = datos == null
                    pintar()
                }
            }
        }
        pintar()
    }

    private fun pintar() {
        val origen = centro ?: return
        val lugares = cercanos?.filter { it.distancia(origen) <= 2000 }?.sortedBy { it.distancia(origen) }
        fun contador(vista: TextView, cantidad: Int?, etiqueta: Int) {
            vista.text = context.getString(R.string.mapa_conteo, cantidad?.toString() ?: "—", context.getString(etiqueta))
        }
        contador(personas, ayudantes.size, R.string.mapa_personas)
        contador(comisarias, lugares?.count { !it.hospital }, R.string.mapa_policia)
        contador(hospitales, lugares?.count { it.hospital }, R.string.mapa_salud)
        servicios.text = if (fallo) context.getString(R.string.mapa_sin_datos) else
            lugares.orEmpty().filter { it.nombre.isNotBlank() }.take(3).joinToString("\n") {
                context.getString(R.string.mapa_distancia, it.nombre, it.distancia(origen))
            }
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
            val pos = ImagenMapaEmergencia.posicionEnImagen(punto, origen, ZOOM)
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
        ayudantes.groupingBy { it }.eachCount().forEach { (zona, n) ->
            marcar(PuntoMapa(zona.latitud, zona.longitud, true), azul, n.toString(), 44f)
        }
        // Si coinciden ambas zonas, se ve un aro azul alrededor del marcador personal.
        val coincide = ayudantes.any {
            val posicion = ImagenMapaEmergencia.posicionEnImagen(PuntoMapa(it.latitud, it.longitud, true), origen, ZOOM)
            kotlin.math.hypot(posicion.x - 300f, posicion.y - 300f) < 30f
        }
        if (coincide) {
            pincel.color = azul
            canvas.drawCircle(300f, 300f, 25f, pincel)
        }
        marcar(origen, coral, "", 38f)
        imagen.setImageBitmap(copia)
    }

    fun limpiar() {
        version++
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
        const val ZOOM = 14
        val executor = Executors.newFixedThreadPool(3)
    }
}
