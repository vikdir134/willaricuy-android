package com.example.willaricuy.foro

import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import com.example.willaricuy.R

internal fun Spinner.configurarDistritos(
    distritos: List<DistritoForo>,
    nombre: String,
    alElegir: (String) -> Unit
) {
    val opciones = distritos.map { it.nombre }.distinct().sortedBy(::normalizarBusquedaForo)
    onItemSelectedListener = null
    adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item,
        listOf(context.getString(R.string.foro_todos_distritos)) + opciones).apply {
        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
    }
    isEnabled = opciones.isNotEmpty()
    var anterior = opciones.indexOf(nombre) + 1
    setSelection(anterior, false)
    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            if (position == anterior || selectedItemPosition != position) return
            anterior = position
            alElegir(opciones.getOrNull(position - 1).orEmpty())
        }
    }
}
