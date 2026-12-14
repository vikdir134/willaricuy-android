package com.example.willaricuy.emergencia

import java.util.UUID

class Alerta(
    val id: String,
    val claveSolicitud: String,
    val tipo: TipoAlerta,
    radioM: Int,
    val creadaEn: Long,
    val expiraEn: Long,
    estado: EstadoAlerta,
    val destinatarios: List<DestinatarioAlerta>
) {
    var radioM: Int = radioM
        set(value) {
            require(value in RADIO_MINIMO_M..RADIO_MAXIMO_M) {
                "El radio debe estar entre $RADIO_MINIMO_M y $RADIO_MAXIMO_M metros."
            }
            field = value
        }

    @Volatile
    var estado: EstadoAlerta = estado
        private set

    init {
        require(id.isNotBlank() && claveSolicitud.isNotBlank()) { "La alerta necesita identificador y clave de solicitud." }
        require(expiraEn > creadaEn) { "La alerta debe expirar después de crearse." }
        require(expiraEn - creadaEn <= DURACION_MAXIMA_MS) { "Una alerta no puede durar más de $DURACION_MAXIMA_HORAS horas." }
        this.radioM = radioM
    }

    fun estaVigente(ahora: Long = System.currentTimeMillis()): Boolean =
        estado == EstadoAlerta.ACTIVA && ahora < expiraEn

    fun cambiarEstado(nuevo: EstadoAlerta) {
        when (estado) {
            EstadoAlerta.ACTIVA -> {
                require(nuevo != EstadoAlerta.ACTIVA) { "La alerta ya está activa." }
                estado = nuevo
            }
            else -> throw IllegalStateException("La alerta ya terminó y no puede cambiar de estado.")
        }
    }

    companion object {
        const val RADIO_MINIMO_M = 100
        const val RADIO_MAXIMO_M = 5000
        const val RADIO_POR_DEFECTO_M = 1000
        const val DURACION_MAXIMA_HORAS = 24L
        const val DURACION_COMUNITARIA_HORAS = 1L
        private const val MS_POR_HORA = 3_600_000L
        private const val DURACION_MAXIMA_MS = DURACION_MAXIMA_HORAS * MS_POR_HORA

        fun nueva(
            tipo: TipoAlerta,
            destinatarios: List<DestinatarioAlerta> = emptyList(),
            radioM: Int = RADIO_POR_DEFECTO_M
        ): Alerta {
            val ahora = System.currentTimeMillis()
            val horas = when (tipo) {
                TipoAlerta.COMUNITARIA, TipoAlerta.EMERGENCIA -> DURACION_COMUNITARIA_HORAS
                else -> DURACION_MAXIMA_HORAS
            }
            return Alerta(
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                tipo,
                radioM,
                ahora,
                ahora + horas * MS_POR_HORA,
                EstadoAlerta.ACTIVA,
                destinatarios
            )
        }
    }
}
