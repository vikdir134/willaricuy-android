package com.example.willaricuy.contactos

import java.util.UUID

class ContactoEmergencia(
    val id: String,
    nombre: String,
    telefono: String,
    var esFavorito: Boolean = false
) {
    var nombre: String = nombre
        set(value) {
            val limpio = value.trim()
            require(limpio.isNotEmpty()) { "El nombre o sobrenombre no puede estar vacío." }
            require(limpio.length <= LARGO_MAXIMO_NOMBRE) { "El nombre no puede superar los $LARGO_MAXIMO_NOMBRE caracteres." }
            field = limpio
        }

    var telefono: String = telefono
        set(value) {
            val limpio = normalizarTelefono(value)
            require(limpio.matches(PATRON_TELEFONO)) { "Número de teléfono inválido." }
            field = limpio
        }

    val inicial: String
        get() = nombre.take(1).uppercase()

    val iniciales: String
        get() = nombre.take(2).uppercase()

    init {
        require(id.isNotBlank()) { "El identificador del contacto no puede estar vacío." }
        this.nombre = nombre
        this.telefono = telefono
    }

    constructor(nombre: String, telefono: String) : this(UUID.randomUUID().toString(), nombre, telefono)

    companion object {
        const val LARGO_MAXIMO_NOMBRE = 40
        private val PATRON_TELEFONO = Regex("^\\+?[0-9]{7,15}$")
        private val SEPARADORES = Regex("[\\s\\-().]")

        // En Perú, el mismo móvil puede venir de la agenda con o sin prefijo internacional.
        fun claveTelefono(valor: String): String =
            normalizarTelefono(valor).replace(Regex("^(?:[+]?51|0051)(?=9[0-9]{8}$)"), "")

        fun normalizarTelefono(valor: String): String = valor.replace(SEPARADORES, "").replace("\u00a0", "").replace("\u202f", "")
    }
}
