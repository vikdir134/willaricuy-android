package com.example.willaricuy.emergencia.util

import android.os.Handler
import android.os.Looper
import java.util.Locale

// Cronómetro mm:ss calculado contra el reloj desde un instante de inicio (p. ej. Alerta.creadaEn).
// Como no acumula ticks, no se desfasa si la pantalla se pausa, se recrea o se vuelve a abrir.
class Cronometro(private val alActualizar: (String) -> Unit) {
    private val manejador = Handler(Looper.getMainLooper())
    private var inicioMs = 0L

    private val tarea = object : Runnable {
        override fun run() {
            alActualizar(formatear(segundosDesdeInicio()))
            manejador.postDelayed(this, MILISEGUNDOS_POR_SEGUNDO)
        }
    }

    fun iniciarDesde(instanteInicioMs: Long) {
        detener()
        inicioMs = instanteInicioMs
        tarea.run()
    }

    fun detener() = manejador.removeCallbacks(tarea)

    private fun segundosDesdeInicio(): Long =
        ((System.currentTimeMillis() - inicioMs) / MILISEGUNDOS_POR_SEGUNDO).coerceAtLeast(0L)

    companion object {
        private const val MILISEGUNDOS_POR_SEGUNDO = 1000L
        private const val SEGUNDOS_POR_MINUTO = 60L
        private const val FORMATO_TIEMPO = "%02d:%02d"

        fun formatear(segundos: Long): String =
            String.format(Locale.US, FORMATO_TIEMPO, segundos / SEGUNDOS_POR_MINUTO, segundos % SEGUNDOS_POR_MINUTO)
    }
}