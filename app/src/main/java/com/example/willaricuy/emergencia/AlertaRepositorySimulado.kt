package com.example.willaricuy.emergencia

class AlertaRepositorySimulado(private val almacen: AlmacenAlertasLocal) : AlertaRepository {

    override fun crear(alerta: Alerta, posicion: PosicionUbicacion?): Alerta {
        almacen.guardar(alerta)
        return alerta
    }

    override fun enviarPosicion(alerta: Alerta, posicion: PosicionUbicacion) = Unit

    override fun terminar(alerta: Alerta, estado: EstadoAlerta) {
        if (alerta.estado == EstadoAlerta.ACTIVA) alerta.cambiarEstado(estado)
        almacen.guardar(alerta)
    }

    override fun actualizarEstadosEnvio(alerta: Alerta): List<DestinatarioAlerta> {
        // Una muestra de GPS no acredita la entrega de un mensaje.
        alerta.destinatarios.forEach { it.estadoEnvio = EstadoEnvio.PENDIENTE }
        return alerta.destinatarios
    }

    override fun obtenerActiva(): Alerta? = almacen.obtenerActiva()

    override fun obtenerHistorial(): List<Alerta> = almacen.obtenerHistorial()
}
