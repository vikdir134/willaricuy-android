package com.example.willaricuy.alertas

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.willaricuy.emergencia.PosicionUbicacion
import com.example.willaricuy.emergencia.util.MotivoFalloUbicacion
import com.example.willaricuy.emergencia.util.UbicacionHelper
import com.example.willaricuy.emergencia.util.UbicacionListener

internal class UbicacionComunitaria(contexto: Context) {
    private val ubicacion = UbicacionHelper(contexto)
    private val manejador = Handler(Looper.getMainLooper())
    private var esperando = false

    fun tienePermiso(): Boolean = ubicacion.tienePermisoPreciso()

    // Espero una ubicación reciente y dejo de buscar apenas la obtengo.
    fun obtener(alTerminar: (PosicionUbicacion?) -> Unit) {
        cancelar()
        esperando = true
        fun terminar(posicion: PosicionUbicacion?) {
            if (!esperando) return
            cancelar()
            alTerminar(posicion)
        }

        manejador.postDelayed({ terminar(null) }, TIEMPO_ESPERA_MS)
        ubicacion.iniciar(object : UbicacionListener {
            override fun alRecibirPosicion(posicion: PosicionUbicacion) {
                if (posicion.precisionM in 0.01f..100f &&
                    System.currentTimeMillis() - posicion.capturadaEn in 0..EDAD_MAXIMA_MS
                ) terminar(posicion)
            }

            override fun alFallar(motivo: MotivoFalloUbicacion) = terminar(null)
        })
    }

    fun cancelar() {
        esperando = false
        manejador.removeCallbacksAndMessages(null)
        ubicacion.detener()
    }

    companion object {
        private const val TIEMPO_ESPERA_MS = 15_000L
        private const val EDAD_MAXIMA_MS = 120_000L
    }
}
