package com.example.willaricuy

import android.app.Dialog
import android.content.Intent
import android.widget.Toast
import com.example.willaricuy.emergencia.util.EjecutorTareas
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.willaricuy.contactos.AccionesContacto
import com.example.willaricuy.contactos.ContactoAdapter
import com.example.willaricuy.contactos.ContactoEmergencia
import com.example.willaricuy.contactos.ContactoRepository
import com.example.willaricuy.emergencia.FabricaEmergencia
import com.example.willaricuy.emergencia.integracion.QuickEscapeNavigator

// CRUD local de contactos de confianza: alta manual, edición, favorito, eliminación
// y selección puntual desde la agenda del celular mediante ACTION_PICK.
class ContactosEmergenciaActivity : AppCompatActivity() {
    private lateinit var quickEscape: QuickEscapeNavigator
    private lateinit var contactoRepository: ContactoRepository
    private lateinit var listaContactos: RecyclerView
    private lateinit var adapter: ContactoAdapter
    private lateinit var textoListaVacia: TextView

    private var campoNombreDialogo: EditText? = null
    private var campoTelefonoDialogo: EditText? = null
    private var formulario: Dialog? = null
    private var editandoId: String? = null
    private var seleccionando = false

    // El selector concede acceso temporal únicamente al teléfono elegido.
    private val selectorContactoAgenda = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { resultado ->
        seleccionando = false
        val uri = resultado.data?.data
        if (resultado.resultCode == RESULT_OK && uri != null && uri.scheme == "content") {
            importarTelefono(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_contactos_emergencia)
        initUi()
        quickEscape.restaurarEstado(savedInstanceState)
        if (savedInstanceState?.getBoolean("seleccionando") == true && !quickEscape.estaVisible()) {
            val id = savedInstanceState.getString("edicion")
            val encontrado = contactoRepository.obtenerTodos().find { it.id == id }
            if (id == null || encontrado != null) abrirFormulario(encontrado)
        }
    }

    private fun initUi() {
        initVariables()
        initListeners()
        initRecyclerView()
    }

    private fun initVariables() {
        contactoRepository = FabricaEmergencia.obtener(this).contactos()
        quickEscape = QuickEscapeNavigator(this)
        listaContactos = findViewById(R.id.listaContactos)
        textoListaVacia = findViewById(R.id.textoListaVacia)
        findViewById<TextView>(R.id.tituloEncabezado).setText(R.string.titulo_contactos)
        findViewById<View>(R.id.botonVolver).visibility = View.VISIBLE
    }

    private fun initListeners() {
        findViewById<View>(R.id.botonVolver).setOnClickListener { finish() }
        findViewById<Button>(R.id.botonAgregarContacto).setOnClickListener { abrirFormulario(null) }
    }

    private fun initRecyclerView() {
        val acciones = AccionesContacto(
            alAlternarFavorito = { contacto -> alternarFavorito(contacto) },
            alEditar = { contacto -> abrirFormulario(contacto) },
            alEliminar = { contacto -> confirmarEliminar(contacto) }
        )
        adapter = ContactoAdapter(acciones)
        listaContactos.layoutManager = LinearLayoutManager(this)
        listaContactos.adapter = adapter
        actualizarLista()
    }

    private fun actualizarLista() {
        val contactos = contactoRepository.obtenerTodos()
        adapter.actualizar(contactos)
        textoListaVacia.visibility = if (contactos.isEmpty()) View.VISIBLE else View.GONE
        listaContactos.visibility = if (contactos.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun alternarFavorito(contacto: ContactoEmergencia) {
        contactoRepository.alternarFavorito(contacto.id)
        actualizarLista()
    }

    private fun confirmarEliminar(contacto: ContactoEmergencia) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.confirmar_eliminar_contacto, contacto.nombre))
            .setPositiveButton(R.string.eliminar) { _, _ ->
                contactoRepository.eliminar(contacto.id)
                actualizarLista()
            }
            .setNegativeButton(R.string.cancelar, null)
            .show()
    }

    private fun abrirFormulario(contactoExistente: ContactoEmergencia?) {
        editandoId = contactoExistente?.id
        val dialogo = Dialog(this, R.style.TemaDialogoInferior)
        val vista = LayoutInflater.from(this).inflate(R.layout.dialogo_formulario_contacto, null)
        formulario = dialogo
        dialogo.setOnDismissListener {
            if (formulario === dialogo) {
                formulario = null
                campoNombreDialogo = null
                campoTelefonoDialogo = null
            }
        }
        dialogo.setContentView(vista)
        dialogo.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialogo.window?.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialogo.window?.setGravity(android.view.Gravity.BOTTOM)
        dialogo.setCanceledOnTouchOutside(true)

        val textoTitulo = vista.findViewById<TextView>(R.id.textoTituloFormulario)
        val botonCerrar = vista.findViewById<ImageButton>(R.id.botonCerrarFormulario)
        campoNombreDialogo = vista.findViewById(R.id.campoNombreContacto)
        campoTelefonoDialogo = vista.findViewById(R.id.campoTelefonoContacto)
        val textoError = vista.findViewById<TextView>(R.id.textoErrorFormulario)
        val botonAgenda = vista.findViewById<Button>(R.id.botonElegirAgenda)
        val botonGuardar = vista.findViewById<Button>(R.id.botonGuardarContacto)

        textoTitulo.setText(if (contactoExistente == null) R.string.nuevo_contacto else R.string.editar_contacto)
        campoNombreDialogo?.setText(contactoExistente?.nombre.orEmpty())
        campoTelefonoDialogo?.setText(contactoExistente?.telefono.orEmpty())

        botonCerrar.setOnClickListener { dialogo.dismiss() }
        botonAgenda.setOnClickListener {
            val elegirNumero = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            seleccionando = true
            try {
                selectorContactoAgenda.launch(elegirNumero)
            } catch (_: android.content.ActivityNotFoundException) {
                seleccionando = false
                avisarAgenda()
            } catch (_: SecurityException) {
                seleccionando = false
                avisarAgenda()
            }
        }
        botonGuardar.setOnClickListener {
            guardarDesdeFormulario(contactoExistente, textoError)
                .let { exitoso -> if (exitoso) dialogo.dismiss() }
        }
        dialogo.show()
    }

    private fun guardarDesdeFormulario(contactoExistente: ContactoEmergencia?, textoError: TextView): Boolean {
        val nombre = campoNombreDialogo?.text?.toString().orEmpty()
        val telefono = campoTelefonoDialogo?.text?.toString().orEmpty()
        return try {
            if (contactoExistente == null) {
                contactoRepository.agregar(ContactoEmergencia(nombre, telefono))
            } else {
                contactoRepository.actualizar(ContactoEmergencia(
                    contactoExistente.id, nombre, telefono, contactoExistente.esFavorito
                ))
            }
            actualizarLista()
            true
        } catch (e: IllegalArgumentException) {
            textoError.text = e.message ?: getString(R.string.error_generico)
            textoError.visibility = View.VISIBLE
            false
        }
    }

    private fun avisarAgenda() {
        Toast.makeText(this, "No se pudo leer ese teléfono. Elige otro número o escríbelo manualmente.", Toast.LENGTH_LONG).show()
    }

    private fun importarTelefono(uri: Uri) {
        val dialogo = formulario ?: return
        val guardar = dialogo.findViewById<Button>(R.id.botonGuardarContacto)
        val agenda = dialogo.findViewById<Button>(R.id.botonElegirAgenda)
        guardar.isEnabled = false
        agenda.isEnabled = false
        EjecutorTareas.enSegundoPlano({
            val columnas = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER)
            contentResolver.query(uri, columnas, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val numero = cursor.getString(cursor.getColumnIndexOrThrow(columnas[1])).orEmpty()
                val nombre = cursor.getString(cursor.getColumnIndexOrThrow(columnas[0])).orEmpty()
                val limpio = ContactoEmergencia.normalizarTelefono(numero)
                if (!limpio.matches(Regex("[+]?[0-9]{7,15}"))) return@use null
                (nombre.trim().ifBlank { limpio }) to limpio
            }
        }) { resultado ->
            if (isFinishing || isDestroyed || formulario !== dialogo || !dialogo.isShowing) return@enSegundoPlano
            guardar.isEnabled = true
            agenda.isEnabled = true
            val datos = resultado.getOrNull()
            if (datos == null) {
                avisarAgenda()
            } else {
                campoNombreDialogo?.setText(datos.first)
                campoTelefonoDialogo?.setText(datos.second)
                dialogo.findViewById<TextView>(R.id.textoErrorFormulario).visibility = View.GONE
                guardar.text = "Guardar contacto"
            }
        }
    }

    override fun onDestroy() {
        formulario?.dismiss()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("seleccionando", seleccionando)
        outState.putString("edicion", editandoId)
        quickEscape.guardarEstado(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Se conserva este manejo de Atrás para seguir el ejemplo del curso.")
    override fun onBackPressed() {
        if (!quickEscape.volverSiEstaVisible()) super.onBackPressed()
    }
}
