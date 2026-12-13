package com.example.willaricuy.foro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.willaricuy.R
import com.example.willaricuy.VistaDiscreta
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

class PublicarForoActivity : AppCompatActivity() {
    private var discreta: VistaDiscreta? = null
    private val foro by lazy { ForoComunitario(this) }
    private val tareas = TareasForo(this)
    private lateinit var enviar: Button
    private lateinit var adjuntar: Button
    private lateinit var quitar: Button
    private lateinit var reintentar: Button
    private lateinit var estado: TextView
    private lateinit var distrito: Spinner
    private lateinit var idSolicitud: String
    private var foto: Uri? = null
    private var distritos = emptyList<DistritoForo>()
    private var distritoInicial: String? = null

    private val elegirFoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            foto = uri
            mostrarFoto()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (foro.usuario == null) { finish(); return }
        setContentView(R.layout.activity_publicar_foro)
        discreta = configurarTituloForo(R.string.foro_nueva_publicacion, savedInstanceState)
        idSolicitud = savedInstanceState?.getString("idSolicitud") ?: UUID.randomUUID().toString()
        foto = savedInstanceState?.getString("foto")?.let(Uri::parse)
        distritoInicial = savedInstanceState?.getString("distrito")
        enviar = findViewById(R.id.foroEnviarRevision)
        adjuntar = findViewById(R.id.foroAdjuntarFoto)
        quitar = findViewById(R.id.foroQuitarFoto)
        reintentar = findViewById(R.id.foroReintentarDistritos)
        estado = findViewById(R.id.foroPublicarEstado)
        distrito = findViewById(R.id.foroDistritoPublicacion)
        val aviso = findViewById<CheckBox>(R.id.foroEsAviso)
        val referencia = findViewById<EditText>(R.id.foroReferencia)
        aviso.setOnCheckedChangeListener { _, activo ->
            referencia.visibility = if (activo) View.VISIBLE else View.GONE
        }
        adjuntar.setOnClickListener { elegirFoto.launch("image/*") }
        quitar.setOnClickListener {
            foto = null
            mostrarFoto()
        }
        enviar.setOnClickListener { enviarPublicacion(aviso.isChecked, referencia) }
        reintentar.setOnClickListener { cargarDistritos() }
        mostrarFoto()
        cargarDistritos()
    }

    private fun cargarDistritos() {
        enviar.isEnabled = false
        reintentar.visibility = View.GONE
        mostrarEstado(getString(R.string.foro_cargando))
        tareas.ejecutar(foro::distritos) { resultado ->
            resultado.onSuccess { disponibles ->
                distritos = disponibles
                val opciones = listOf(getString(R.string.foro_elegir_distrito_publicacion)) + disponibles.map { it.nombre }
                distrito.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, opciones)
                val preferido = RepositorioForo(this).miDistrito
                val indice = disponibles.indexOfFirst {
                    if (distritoInicial != null) it.id == distritoInicial
                    else normalizarBusquedaForo(it.nombre) == normalizarBusquedaForo(preferido)
                }
                distrito.setSelection(indice + 1)
                enviar.isEnabled = true
                estado.visibility = View.GONE
            }.onFailure {
                if (it is ErrorForo && it.codigo == 401) { finish(); return@ejecutar }
                mostrarEstado(it.mensajeForo(this))
                reintentar.visibility = View.VISIBLE
            }
        }
    }

    private fun enviarPublicacion(aviso: Boolean, referencia: EditText) {
        val mensaje = findViewById<EditText>(R.id.foroEditarPublicacion)
        val texto = mensaje.text.toString().trim()
        val lugar = referencia.text.toString().trim()
        val elegido = distritos.getOrNull(distrito.selectedItemPosition - 1)
        when {
            texto.isBlank() -> mensaje.error = getString(R.string.foro_texto_falta)
            elegido == null -> mostrarEstado(getString(R.string.foro_elegir_distrito_publicacion))
            aviso && lugar.isBlank() -> referencia.error = getString(R.string.foro_referencia_falta)
            else -> {
                val datos = JSONObject().put("id", idSolicitud).put("mensaje", texto)
                    .put("tipo", if (aviso) "AVISO" else "MENSAJE").put("distrito", elegido.id)
                if (aviso) datos.put("referencia", lugar)
                enviarPublicacion(datos, foto)
            }
        }
    }

    private fun enviarPublicacion(datos: JSONObject, adjunto: Uri?) {
        bloquearEnvio(true)
        mostrarEstado(getString(R.string.foro_cargando))
        tareas.ejecutar({
            if (adjunto != null) datos.put("foto", prepararFoto(adjunto))
            foro.enviar(datos)
        }) { resultado ->
            bloquearEnvio(false)
            resultado.onSuccess {
                setResult(RESULT_OK)
                finish()
            }.onFailure {
                mostrarEstado(it.mensajeForo(this))
                if (it is ErrorForo && it.codigo == 401) finish()
            }
        }
    }

    private fun prepararFoto(uri: Uri): String = try {
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) }
        val lado = maxOf(opciones.outWidth, opciones.outHeight)
        check(lado > 0)
        opciones.inSampleSize = 1
        while (lado / opciones.inSampleSize > 1440) opciones.inSampleSize *= 2
        opciones.inJustDecodeBounds = false
        val foto = checkNotNull(contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opciones)
        })
        try {
            val salida = ByteArrayOutputStream()
            check(foto.compress(Bitmap.CompressFormat.JPEG, 82, salida))
            if (salida.size() > 1024 * 1024) {
                salida.reset()
                check(foto.compress(Bitmap.CompressFormat.JPEG, 60, salida))
            }
            check(salida.size() <= 1024 * 1024)
            Base64.encodeToString(salida.toByteArray(), Base64.NO_WRAP)
        } finally {
            foto.recycle()
        }
    } catch (_: Exception) {
        throw ErrorForo(getString(R.string.foro_foto_error))
    }

    private fun bloquearEnvio(enCurso: Boolean) {
        enviar.isEnabled = !enCurso
        adjuntar.isEnabled = !enCurso
        quitar.isEnabled = !enCurso
    }

    private fun mostrarFoto() {
        adjuntar.setText(if (foto == null) R.string.foro_adjuntar_foto else R.string.foro_foto_adjunta)
        quitar.visibility = if (foto == null) View.GONE else View.VISIBLE
    }

    private fun mostrarEstado(mensaje: String) {
        estado.text = mensaje
        estado.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        if (foro.usuario == null) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("pantallaOculta", discreta?.estaVisible() == true)
        if (!::distrito.isInitialized) return
        outState.putString("idSolicitud", idSolicitud)
        outState.putString("foto", foto?.toString())
        outState.putString("distrito", distritos.getOrNull(distrito.selectedItemPosition - 1)?.id ?: distritoInicial)
    }

    @Deprecated("Mantiene la vista discreta al volver.")
    override fun onBackPressed() {
        if (discreta?.volverSiEstaVisible() != true) super.onBackPressed()
    }

    override fun onDestroy() {
        tareas.cerrar()
        super.onDestroy()
    }
}
