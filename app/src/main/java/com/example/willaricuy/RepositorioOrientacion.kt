package com.example.willaricuy

// Objeto Singleton que almacena los datos locales (sin necesidad de internet)
object RepositorioOrientacion {

    // Tipos estáticos e inferidos
    const val NUMERO_LINEA_100: String = "100"
    const val URL_CHAT_100: String = "https://chat100.warminan.gob.pe/"
    const val URL_DENUNCIA = "https://www.gob.pe/21157-central-unica-de-denuncias-cud-denunciar-violencia-contra-la-mujer-y-los-integrantes-del-grupo-familiar"

    val listaCentros: List<CentroAyuda> = listOf(
        CentroAyuda(1, "CEM Comisaría Lima Cercado", "Atención integral legal y psicológica.", "Lima Cercado", "Jr. Monzón 130, Cercado de Lima", "014197260", true, "Referencia: A 2 cuadras de Plaza San Martín, frente al parque."),
        CentroAyuda(2, "CEM San Juan de Lurigancho", "Asesoría gratuita y patrocinio legal.", "San Juan de Lurigancho", "Av. Próceres de la Independencia 1540", "014582100", true, "Referencia: Altura Estación Los Postes del Metro, portón azul."),
        CentroAyuda(3, "CEM Miraflores", "Orientación psicológica y social.", "Miraflores", "Calle Tarata 269, Piso 2", "016177272", false, "Referencia: A media cuadra del Parque Kennedy, edificio municipal."),
        CentroAyuda(4, "CEM Comisaría Villa El Salvador", "Atención de denuncias urgentes.", "Villa El Salvador", "Av. Revolución s/n Sector 2", "012873411", true, "Referencia: Cruce con Av. César Vallejo, al lado de la posta."),
        CentroAyuda(5, "CEM Los Olivos", "Apoyo emocional y defensa legal.", "Los Olivos", "Av. Carlos Izaguirre 813", "015218890", false, "Referencia: Frente a la Municipalidad de Los Olivos.")
    )

    val listaArticulos: List<ArticuloGuia> = listOf(
        // INFORMACIÓN
        ArticuloGuia(20, "¿Qué es la violencia familiar?", "Es cualquier acción u omisión que cause daño físico, psicológico, sexual o económico dentro del entorno familiar o de pareja.", "INFO"),
        ArticuloGuia(21, "Tipos de violencia reconocidos", "1. Física (golpes, empujones)\n2. Psicológica (insultos, humillación, control)\n3. Sexual (acoso o actos sin consentimiento)\n4. Económica (retención de dinero o documentos).", "INFO"),
        // GUÍA DE DENUNCIA (5 pasos exactos)
        ArticuloGuia(30, "Ponte a salvo", "Aléjate del agresor de inmediato y busca un lugar con luz, negocios abiertos o gente alrededor.", "DENUNCIA", 1),
        ArticuloGuia(31, "Pide ayuda", "Identifica a un efectivo de Serenazgo, Policía Nacional o pide apoyo en voz alta a las personas que estén cerca (el apoyo comunitario frena al agresor).", "DENUNCIA", 2),
        ArticuloGuia(32, "Registra datos", "Si es seguro hacerlo, anota características físicas del agresor, vestimenta, hora exacta y si hubo testigos. Las fotos o videos sirven como prueba.", "DENUNCIA", 3),
        ArticuloGuia(33, "Denuncia", "El acoso sexual en espacios públicos es un delito en el Perú (Ley N° 30314). Puedes denunciarlo formalmente.", "DENUNCIA", 4),
        ArticuloGuia(34, "Recibe seguimiento", "Se te brindará un número de caso y contacto para hacer seguimiento.", "DENUNCIA", 5),
        // PREGUNTAS FRECUENTES
        ArticuloGuia(40, "¿Mis datos están protegidos?", "Sí. Toda tu información se guarda de forma privada y solo se comparte con quien tú decidas.", "FAQ"),
        ArticuloGuia(41, "¿Puedo usar la app sin crear una cuenta?", "Sí. Para publicar en el foro o conversar con profesionales necesitas una cuenta.", "FAQ"),
        ArticuloGuia(42, "¿Qué pasa si activo una alerta por error?", "Puedes cancelarla en cualquier momento desde la misma pantalla, sin ninguna consecuencia.", "FAQ"),
        ArticuloGuia(43, "¿Quién ve mis publicaciones en el foro?", "Las publicaciones son anónimas y no muestran tu nombre real ni tu foto.", "FAQ")
    )

    // Obtiene únicamente los 5 pasos de la guía de denuncia ordenados
    fun obtenerPasosDenuncia(): List<ArticuloGuia> {
        val pasos = mutableListOf<ArticuloGuia>()
        for (articulo in listaArticulos) {
            if (articulo.tipoSeccion == "DENUNCIA") {
                pasos.add(articulo)
            }
        }
        return pasos.sortedBy { it.ordenPaso }
    }

    // Obtiene únicamente las preguntas frecuentes desde el repositorio
    fun obtenerPreguntasFrecuentes(): List<ArticuloGuia> {
        val faqs = mutableListOf<ArticuloGuia>()
        for (articulo in listaArticulos) {
            if (articulo.tipoSeccion == "FAQ") {
                faqs.add(articulo)
            }
        }
        return faqs
    }

    // Uso de FOR y CONDICIONALES ANIDADOS para filtrar centros por distrito
    fun filtrarCentrosPorDistrito(distritoSeleccionado: String, solo24Horas: Boolean): List<CentroAyuda> {
        val resultado = mutableListOf<CentroAyuda>()
        for (centro in listaCentros) {
            val coincideDistrito: Boolean = distritoSeleccionado == "Todos" || centro.distrito.equals(distritoSeleccionado, ignoreCase = true)
            if (coincideDistrito) {
                if (!solo24Horas || centro.horario24Horas) {
                    resultado.add(centro)
                }
            }
        }
        return resultado
    }

    // Uso de WHILE para contar recursos disponibles por tipo
    fun contarArticulosPorTipo(tipo: String): Int {
        var indice = 0
        var contador = 0
        while (indice < listaArticulos.size) {
            if (listaArticulos[indice].tipoSeccion == tipo) {
                contador++
            }
            indice++
        }
        return contador
    }

}
