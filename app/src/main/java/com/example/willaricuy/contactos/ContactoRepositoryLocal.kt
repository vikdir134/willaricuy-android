package com.example.willaricuy.contactos

import com.example.willaricuy.emergencia.EmergenciaPreferences
import com.example.willaricuy.emergencia.integracion.PrivacidadProvider
import com.example.willaricuy.emergencia.red.ApiException

class ContactoRepositoryLocal(
    private val preferencias: EmergenciaPreferences,
    private val privacidad: PrivacidadProvider,
    private val remoto: ContactoRemoto? = null
) : ContactoRepository {

    override fun obtenerTodos(): List<ContactoEmergencia> =
        preferencias.obtenerContactos().sortedByDescending { it.esFavorito }

    override fun agregar(contacto: ContactoEmergencia) {
        val actuales = preferencias.obtenerContactos()
        validarTelefonoNoRepetido(actuales, contacto)
        if (contacto.esFavorito) actuales.forEach { it.esFavorito = false }
        preferencias.guardarContactos(asegurarUnFavorito(actuales + contacto))
    }

    override fun actualizar(contacto: ContactoEmergencia) {
        val actuales = preferencias.obtenerContactos()
        require(actuales.any { it.id == contacto.id }) { "El contacto ya no existe." }
        validarTelefonoNoRepetido(actuales, contacto)
        val actualizados = actuales.map {
            if (it.id == contacto.id) contacto
            else it.apply { if (contacto.esFavorito) esFavorito = false }
        }
        preferencias.guardarContactos(asegurarUnFavorito(actualizados))
    }

    override fun eliminar(id: String) {
        val restantes = preferencias.obtenerContactos().filter { it.id != id }
        preferencias.guardarContactos(asegurarUnFavorito(restantes))
    }

    override fun alternarFavorito(id: String) {
        val actuales = preferencias.obtenerContactos()
        if (actuales.none { it.id == id }) return
        actuales.forEach { it.esFavorito = (it.id == id) }
        preferencias.guardarContactos(actuales)
    }

    override fun obtenerPrioritario(): ContactoEmergencia? = obtenerTodos().firstOrNull()

    override fun sincronizarContactosSiAutorizado(usuarioId: String, token: String): ResultadoSincronizacion {
        if (!privacidad.sincronizarContactos()) return ResultadoSincronizacion.NO_AUTORIZADO
        val servicio = remoto ?: return ResultadoSincronizacion.SIN_SERVIDOR
        val contactos = obtenerTodos()
        if (contactos.isEmpty()) return ResultadoSincronizacion.SIN_CONTACTOS
        return try {
            if (servicio.respaldar(usuarioId, token, contactos)) ResultadoSincronizacion.SINCRONIZADO
            else ResultadoSincronizacion.ERROR
        } catch (e: ApiException) {
            ResultadoSincronizacion.ERROR
        }
    }

    private fun validarTelefonoNoRepetido(actuales: List<ContactoEmergencia>, contacto: ContactoEmergencia) {
        val numero = ContactoEmergencia.claveTelefono(contacto.telefono)
        val repetido = actuales.any { it.id != contacto.id && ContactoEmergencia.claveTelefono(it.telefono) == numero }
        require(!repetido) { "Ya tienes un contacto con ese número." }
    }

    private fun asegurarUnFavorito(lista: List<ContactoEmergencia>): List<ContactoEmergencia> {
        if (lista.isNotEmpty() && lista.none { it.esFavorito }) {
            lista.first().esFavorito = true
        }
        return lista
    }
}
