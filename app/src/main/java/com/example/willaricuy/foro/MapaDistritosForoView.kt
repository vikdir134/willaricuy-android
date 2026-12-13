package com.example.willaricuy.foro

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import com.example.willaricuy.R
import com.example.willaricuy.alertas.ImagenMapaEmergencia
import com.example.willaricuy.alertas.PuntoMapa
import kotlin.math.hypot
import kotlin.math.sqrt

class MapaDistritosForoView @JvmOverloads constructor(
    contexto: Context, atributos: AttributeSet? = null
) : View(contexto, atributos) {
    private val lado = ImagenMapaEmergencia.LADO_IMAGEN.toFloat()
    private val fondo = ContextCompat.getColor(contexto, R.color.turquesa_suave)
    private val seleccion = ContextCompat.getColor(contexto, R.color.turquesa_oscuro)
    private val pintura = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val densidad = resources.displayMetrics.density
    private val etiqueta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 12 * densidad
        typeface = Typeface.DEFAULT_BOLD
    }
    private val area = RectF(0f, 0f, lado, lado)
    private var zonas = emptyList<Zona>()

    private inner class Zona(val distrito: DistritoForo, maximo: Int) {
        private val punto = ImagenMapaEmergencia.posicionEnImagen(
            PuntoMapa(distrito.latitud, distrito.longitud, true), CENTRO, ACERCAMIENTO)
        val x get() = width / 2f + (punto.x - centroX) * escala
        val y get() = height / 2f + (punto.y - centroY) * escala
        val texto = resources.getString(R.string.mapa_numero, distrito.reportes)
        val radioTexto = maxOf(11 * densidad, etiqueta.measureText(texto) / 2 + 5 * densidad)
        private val intensidad = sqrt(distrito.reportes.toFloat() / maximo)
        val radio get() = (23 + 32 * intensidad) * densidad * sqrt(zoom)
        val opacidad = (120 + 125 * intensidad).toInt()
        private val color = Color.HSVToColor(floatArrayOf(42f * (1 - intensidad),
            .74f + .24f * intensidad, 1f - .22f * intensidad))
        val degradado = RadialGradient(0f, 0f, 1f, intArrayOf(color, color, color and 0x00ffffff),
            floatArrayOf(0f, .28f, 1f), Shader.TileMode.CLAMP)
    }
    private var seleccionado: String? = null
    private var base: Bitmap? = null
    private var detalle: Bitmap? = null
    private var zonaDetalle = RectF()
    private var centroX = lado / 2
    private var centroY = lado / 2
    private var zoom = 1f
    private val escala get() = width / lado * zoom
    private var toque: DistritoForo? = null
    private var ultimoX = 0f
    private var ultimoY = 0f
    private var arrastrando = false
    private val margen = ViewConfiguration.get(contexto).scaledTouchSlop
    internal var alPulsarDistrito: ((DistritoForo) -> Unit)? = null
    internal var alCambiarZoom: ((Float) -> Unit)? = null
    internal var alPedirDetalle: ((PuntoMapa, Int, RectF) -> Unit)? = null
    private val pedirDetalle = Runnable {
        if (zoom > 1f) {
            val niveles = if (zoom > 2f) 2 else 1
            val radio = lado / (2 shl niveles)
            val centro = ImagenMapaEmergencia.puntoEnImagen(centroX, centroY, CENTRO, ACERCAMIENTO)
            alPedirDetalle?.invoke(centro, ACERCAMIENTO + niveles,
                RectF(centroX - radio, centroY - radio, centroX + radio, centroY + radio))
        }
    }
    private val gesto = ScaleGestureDetector(contexto, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            cambiarZoom(detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    }).apply { isQuickScaleEnabled = false }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val ancho = MeasureSpec.getSize(widthMeasureSpec)
        val tamano = minOf(ancho, (410 * densidad).toInt())
        setMeasuredDimension(tamano, tamano)
    }

    internal fun mostrar(datos: List<DistritoForo>, seleccionado: String?, totalMayor: Int) {
        zonas = datos.filter { it.reportes > 0 }.sortedBy { it.reportes }.map { Zona(it, totalMayor) }
        this.seleccionado = seleccionado
        invalidate()
    }

    internal fun mostrarBase(imagen: Bitmap, zona: RectF? = null) {
        if (zona == null) base = imagen else {
            detalle = imagen
            zonaDetalle = zona
        }
        invalidate()
    }

    internal fun cambiarZoom(factor: Float, x: Float = width / 2f, y: Float = height / 2f) {
        if (escala <= 0f) return
        val anterior = escala
        zoom = (zoom * factor).coerceIn(1f, 4f)
        // Mantener el punto bajo los dedos al cambiar de escala.
        mover((x - width / 2f) * (1 / anterior - 1 / escala),
            (y - height / 2f) * (1 / anterior - 1 / escala))
        alCambiarZoom?.invoke(zoom)
    }

    private fun mover(dx: Float, dy: Float) {
        val mitad = lado / (2 * zoom)
        centroX = (centroX + dx).coerceIn(mitad, lado - mitad)
        centroY = (centroY + dy).coerceIn(mitad, lado - mitad)
        invalidate()
        removeCallbacks(pedirDetalle)
        postDelayed(pedirDetalle, 350)
    }

    override fun onDraw(dibujo: Canvas) {
        super.onDraw(dibujo)
        dibujo.drawColor(fondo)
        dibujo.save()
        dibujo.translate(width / 2f - centroX * escala, height / 2f - centroY * escala)
        dibujo.scale(escala, escala)
        pintura.color = Color.WHITE
        base?.let { dibujo.drawBitmap(it, null, area, pintura) }
        if (zoom > 1f) detalle?.let { dibujo.drawBitmap(it, null, zonaDetalle, pintura) }
        dibujo.restore()
        for (zona in zonas) {
            dibujo.save()
            dibujo.translate(zona.x, zona.y)
            dibujo.scale(zona.radio, zona.radio)
            pintura.shader = zona.degradado
            pintura.alpha = zona.opacidad
            dibujo.drawCircle(0f, 0f, 1f, pintura)
            dibujo.restore()
        }
        pintura.shader = null
        for (zona in zonas) {
            val activa = zona.distrito.id == seleccionado
            pintura.color = if (activa) seleccion else Color.WHITE
            dibujo.drawCircle(zona.x, zona.y, zona.radioTexto, pintura)
            etiqueta.color = if (activa) Color.WHITE else Color.BLACK
            dibujo.drawText(zona.texto, zona.x, zona.y - (etiqueta.ascent() + etiqueta.descent()) / 2, etiqueta)
        }
    }

    private fun distritoEn(x: Float, y: Float) = zonas.map { zona ->
        zona to hypot(x - zona.x, y - zona.y)
    }.filter { (zona, distancia) -> distancia <= zona.radio }.minByOrNull { it.second }?.first?.distrito

    override fun onTouchEvent(evento: MotionEvent): Boolean {
        gesto.onTouchEvent(evento)
        when (evento.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                toque = distritoEn(evento.x, evento.y)
                ultimoX = evento.x
                ultimoY = evento.y
                arrastrando = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> toque = null
            MotionEvent.ACTION_POINTER_UP -> {
                val indice = if (evento.actionIndex == 0) 1 else 0
                ultimoX = evento.getX(indice)
                ultimoY = evento.getY(indice)
            }
            MotionEvent.ACTION_MOVE -> if (evento.pointerCount == 1) {
                val dx = ultimoX - evento.x
                val dy = ultimoY - evento.y
                if (arrastrando || hypot(dx, dy) > margen) {
                    toque = null
                    arrastrando = true
                    if (zoom > 1f) mover(dx / escala, dy / escala)
                    else parent.requestDisallowInterceptTouchEvent(false)
                    ultimoX = evento.x
                    ultimoY = evento.y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent.requestDisallowInterceptTouchEvent(false)
                if (evento.actionMasked == MotionEvent.ACTION_UP && toque != null &&
                    toque == distritoEn(evento.x, evento.y)) performClick()
                toque = null
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        val distrito = toque ?: return false
        alPulsarDistrito?.invoke(distrito)
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(pedirDetalle)
        super.onDetachedFromWindow()
    }

    internal companion object {
        val CENTRO = PuntoMapa(-12.104, -77.032, aproximado = true)
        const val ACERCAMIENTO = 11
    }
}
