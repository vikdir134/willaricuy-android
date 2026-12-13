package com.example.willaricuy.alertas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.net.http.HttpResponseCache
import androidx.core.content.ContextCompat
import com.example.willaricuy.BuildConfig
import com.example.willaricuy.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.sinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.tan

internal data class PuntoMapa(val latitud: Double, val longitud: Double, val aproximado: Boolean)

internal class ImagenMapaEmergencia(private val contexto: Context) {
    fun cargar(punto: PuntoMapa): Bitmap {
        val imagen = cargarBase(punto, ACERCAMIENTO_EMERGENCIA)
        val dibujo = Canvas(imagen)
        val pintura = Paint(Paint.ANTI_ALIAS_FLAG)
        val centro = LADO_IMAGEN / 2f
        pintura.color = ContextCompat.getColor(contexto, R.color.coral_oscuro)
        if (punto.aproximado) {
            val latitud = Math.toRadians(punto.latitud.coerceIn(-85.0511, 85.0511))
            val metrosPorPixel = 40_075_017.0 * cos(latitud) / ladoMundo(ACERCAMIENTO_EMERGENCIA)
            val radio = (900 / metrosPorPixel).toFloat().coerceAtMost(centro - 16)
            pintura.alpha = 70
            dibujo.drawCircle(centro, centro, radio, pintura)
            pintura.alpha = 255
            pintura.style = Paint.Style.STROKE
            pintura.strokeWidth = 4f
            dibujo.drawCircle(centro, centro, radio, pintura)
        } else {
            dibujo.drawCircle(centro, centro, 13f, pintura)
            pintura.color = ContextCompat.getColor(contexto, R.color.blanco)
            dibujo.drawCircle(centro, centro, 5f, pintura)
        }
        return imagen
    }

    fun cargarBase(centro: PuntoMapa, acercamiento: Int): Bitmap {
        prepararCache()
        val (x, y) = proyectar(centro, acercamiento)
        val inicioX = x - LADO_IMAGEN / 2
        val inicioY = y - LADO_IMAGEN / 2
        val imagen = Bitmap.createBitmap(LADO_IMAGEN, LADO_IMAGEN, Bitmap.Config.ARGB_8888)
        val dibujo = Canvas(imagen)
        val pintura = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        dibujo.drawColor(ContextCompat.getColor(contexto, R.color.fondo))
        val cuadrosPorLado = 1 shl acercamiento

        val columnas = indiceCuadro(inicioX)..indiceCuadro(inicioX + LADO_IMAGEN - 1)
        val filas = indiceCuadro(inicioY)..indiceCuadro(inicioY + LADO_IMAGEN - 1)
        for (fila in filas) {
            if (fila !in 0 until cuadrosPorLado) continue
            for (columna in columnas) {
                check(!Thread.currentThread().isInterrupted)
                val cuadro = descargarCuadro(acercamiento, (columna + cuadrosPorLado) % cuadrosPorLado, fila)
                val izquierda = (columna * LADO_CUADRO - inicioX).toFloat()
                val arriba = (fila * LADO_CUADRO - inicioY).toFloat()
                val destino = RectF(izquierda, arriba, izquierda + LADO_CUADRO, arriba + LADO_CUADRO)
                dibujo.drawBitmap(cuadro, null, destino, pintura)
            }
        }
        return imagen
    }

    private fun indiceCuadro(pixel: Double): Int = floor(pixel / LADO_CUADRO).toInt()

    private fun prepararCache() {
        if (HttpResponseCache.getInstalled() == null) {
            // Android conserva los cuadros según las cabeceras HTTP del proveedor.
            HttpResponseCache.install(File(contexto.cacheDir, "cuadros_mapa"), 16L * 1024 * 1024)
        }
    }

    private fun descargarCuadro(acercamiento: Int, x: Int, y: Int): Bitmap {
        val conexion = URL("https://tile.openstreetmap.org/$acercamiento/$x/$y.png")
            .openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 4_000
            conexion.readTimeout = 4_000
            conexion.setRequestProperty("User-Agent", "Willaricuy-Android/${BuildConfig.VERSION_NAME}")
            return conexion.inputStream.use {
                checkNotNull(BitmapFactory.decodeStream(it))
            }
        } finally {
            conexion.disconnect()
        }
    }

    companion object {
        private const val ACERCAMIENTO_EMERGENCIA = 15
        private const val LADO_CUADRO = 256
        const val LADO_IMAGEN = 600

        fun posicionEnImagen(punto: PuntoMapa, centro: PuntoMapa, acercamiento: Int): PointF {
            val (x, y) = proyectar(punto, acercamiento)
            val (centroX, centroY) = proyectar(centro, acercamiento)
            return PointF((x - centroX + LADO_IMAGEN / 2).toFloat(), (y - centroY + LADO_IMAGEN / 2).toFloat())
        }

        fun puntoEnImagen(x: Float, y: Float, centro: PuntoMapa, acercamiento: Int): PuntoMapa {
            val (cx, cy) = proyectar(centro, acercamiento)
            val mundo = ladoMundo(acercamiento)
            val longitud = (cx + x - LADO_IMAGEN / 2) / mundo * 360 - 180
            val latitud = Math.toDegrees(atan(sinh(PI * (1 - 2 * (cy + y - LADO_IMAGEN / 2) / mundo))))
            return PuntoMapa(latitud, longitud, aproximado = true)
        }

        private fun ladoMundo(acercamiento: Int) = (1 shl acercamiento) * LADO_CUADRO

        private fun proyectar(punto: PuntoMapa, acercamiento: Int): Pair<Double, Double> {
            val latitud = Math.toRadians(punto.latitud.coerceIn(-85.0511, 85.0511))
            val mundo = ladoMundo(acercamiento)
            val x = (punto.longitud + 180) / 360 * mundo
            val y = (1 - asinh(tan(latitud)) / PI) / 2 * mundo
            return x to y
        }
    }
}
