package com.example.willaricuy.foro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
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
    private val calor = ContextCompat.getColor(contexto, R.color.coral_oscuro)
    private val pintura = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val recuadro = RectF(0f, 0f, lado, lado)
    private var distritos = emptyList<DistritoForo>()
    private var seleccionado: String? = null
    private var base: Bitmap? = null
    private var distritoTocado: DistritoForo? = null
    private var inicioX = 0f
    private var inicioY = 0f
    private val margenToque = ViewConfiguration.get(contexto).scaledTouchSlop
    internal var alPulsarDistrito: ((DistritoForo) -> Unit)? = null

    internal fun mostrar(distritos: List<DistritoForo>, seleccionado: String?) {
        this.distritos = distritos
        this.seleccionado = seleccionado
        invalidate()
    }

    internal fun mostrarBase(imagen: Bitmap) {
        base = imagen
        invalidate()
    }

    override fun onDraw(dibujo: Canvas) {
        super.onDraw(dibujo)
        val escala = escala()
        dibujo.save()
        dibujo.translate((width - lado * escala) / 2, (height - lado * escala) / 2)
        dibujo.scale(escala, escala)
        dibujo.clipRect(recuadro)
        pintura.color = fondo
        dibujo.drawRect(recuadro, pintura)
        base?.let { dibujo.drawBitmap(it, null, recuadro, pintura) }
        distritos.forEach { distrito ->
            val posicion = posicion(distrito)
            val radio = radio(distrito)
            if (distrito.reportes > 0) {
                val intensidad = (145 + 35 * sqrt(distrito.reportes.toFloat())).toInt().coerceAtMost(255)
                val nucleo = Color.argb(intensidad, Color.red(calor), Color.green(calor), Color.blue(calor))
                pintura.shader = RadialGradient(posicion.x, posicion.y, radio,
                    nucleo, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                dibujo.drawCircle(posicion.x, posicion.y, radio, pintura)
                pintura.shader = null
            }
            if (distrito.id == seleccionado) {
                pintura.color = seleccion
                pintura.style = Paint.Style.STROKE
                pintura.strokeWidth = 4f
                dibujo.drawCircle(posicion.x, posicion.y, radio, pintura)
                pintura.style = Paint.Style.FILL
            }
        }
        dibujo.restore()
    }

    private fun escala() = minOf(width, height) / lado

    private fun posicion(distrito: DistritoForo) = ImagenMapaEmergencia.posicionEnImagen(
        PuntoMapa(distrito.latitud, distrito.longitud, aproximado = true), CENTRO, ACERCAMIENTO
    )

    private fun radio(distrito: DistritoForo) = (30 + 18 * sqrt(distrito.reportes.toFloat())).coerceAtMost(98f)

    private fun distritoEn(x: Float, y: Float): DistritoForo? {
        val escala = escala()
        if (escala <= 0f) return null
        val px = (x - (width - lado * escala) / 2) / escala
        val py = (y - (height - lado * escala) / 2) / escala
        if (px !in 0f..lado || py !in 0f..lado) return null
        return distritos.asSequence().filter { it.reportes > 0 }.map { distrito ->
            val punto = posicion(distrito)
            distrito to hypot(px - punto.x, py - punto.y)
        }.filter { (distrito, distancia) -> distancia <= radio(distrito) }
            .minByOrNull { it.second }?.first
    }

    override fun onTouchEvent(evento: MotionEvent): Boolean {
        when (evento.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                distritoTocado = distritoEn(evento.x, evento.y) ?: return false
                inicioX = evento.x
                inicioY = evento.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(evento.x - inicioX, evento.y - inicioY) > margenToque) distritoTocado = null
            }
            MotionEvent.ACTION_CANCEL -> distritoTocado = null
            MotionEvent.ACTION_UP -> {
                if (distritoTocado != null && distritoTocado == distritoEn(evento.x, evento.y)) performClick()
                distritoTocado = null
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        val distrito = distritoTocado ?: return false
        alPulsarDistrito?.invoke(distrito)
        return true
    }

    internal companion object {
        val CENTRO = PuntoMapa(-12.104, -77.032, aproximado = true)
        const val ACERCAMIENTO = 11
    }
}
