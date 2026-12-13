package com.example.willaricuy

import android.content.Context
import android.content.Intent
import android.net.Uri

// HERENCIA 1: Centro de Ayuda (CEM / Comisaría / Salud) por distrito sin GPS
class CentroAyuda(
    id: Int,
    titulo: String,
    descripcion: String,
    val distrito: String,
    val direccion: String,
    val telefono: String,
    val horario24Horas: Boolean,
    val referenciaMapa: String // Descripción textual de ubicación sin GPS
) : RecursoOrientacion(id, titulo, descripcion), AccionAyuda {

    override fun obtenerCategoria(): String = "Centro de Atención ($distrito)"

    override fun obtenerResumen(): String {
        // Operador ternario equivalente en Kotlin (if-else como expresión)
        val estadoHorario: String = if (horario24Horas) "Atención 24/7" else "Horario de oficina"
        return "$tituloRecurso - $distrito ($estadoHorario)"
    }

    override fun ejecutarAccion(contexto: Context) {
        // Abre el marcador telefónico con el número del centro
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$telefono"))
        contexto.startActivity(intent)
    }
}

data class ProfesionalAyuda(
    val id: String,
    val nombre: String,
    val categoria: String,
    val especialidad: String,
    val demo: Boolean
)

// HERENCIA 3: Información, Guía de Denuncia y Preguntas Frecuentes
class ArticuloGuia(
    id: Int,
    titulo: String,
    contenido: String,
    val tipoSeccion: String, // "INFO", "DENUNCIA", "FAQ"
    val ordenPaso: Int = 0
) : RecursoOrientacion(id, titulo, contenido) {

    override fun obtenerCategoria(): String = tipoSeccion
}
