package com.example.willaricuy.foro

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.example.willaricuy.PantallaPrivada
import com.example.willaricuy.R
import org.json.JSONObject

class RevisionForoActivity : PantallaPrivada() {
    private val id by lazy { intent.getStringExtra("publicacion") }
    private val actualizar by lazy { findViewById<Button>(R.id.revisionActualizar) }
    private val lista by lazy { findViewById<LinearLayout>(R.id.revisionLista) }
    private val texto by lazy { findViewById<EditText>(R.id.revisionTexto) }
    private val aprobar by lazy { findViewById<Button>(R.id.revisionAprobar) }
    private val rechazar by lazy { findViewById<Button>(R.id.revisionRechazar) }
    private val ruta = "/api/foro/revision"
    private var cargado = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preparar(R.layout.activity_revision_foro, R.string.revision_titulo, savedInstanceState)
        findViewById<TextView>(R.id.revisionGuia).setText(
            if (id == null) R.string.revision_intro else R.string.revision_privada
        )
        actualizar.setOnClickListener { cargar() }
        aprobar.setOnClickListener { confirmar(true) }
        rechazar.setOnClickListener { confirmar(false) }
    }

    override fun onResume() {
        super.onResume()
        if (sesiones.cuenta()?.usuario?.rol != "APROBADOR") return finish()
        if (!cargado || id == null) cargar()
    }

    private fun titulo(p: JSONObject): String {
        val tipo = if (p.getString("tipo") == "AVISO") R.string.foro_aviso else R.string.revision_mensaje
        return getString(R.string.foro_distrito_fecha, getString(tipo), p.getString("distrito"))
    }

    private fun cargar() {
        actualizar.isEnabled = false
        estado.setText(R.string.foro_cargando)
        val cabecera = findViewById<TextView>(R.id.revisionTitulo)
        val fallo = { actualizar.isEnabled = true }
        if (id == null) {
            lista.removeAllViews()
            solicitar({ pedir(it, ruta).comoArreglo()!! }, fallo) { datos ->
                actualizar.isEnabled = true
                cabecera.text = getString(R.string.revision_cola, datos.length())
                estado.text = if (datos.length() == 0) getString(R.string.revision_vacia) else ""
                for (i in 0 until datos.length()) {
                    val p = datos.getJSONObject(i)
                    val fila = layoutInflater.inflate(R.layout.item_bandeja, lista, false)
                    fila.findViewById<TextView>(R.id.inicialFila).apply {
                        text = getString(R.string.revision_numero, i + 1)
                        if (p.getString("tipo") == "AVISO") setBackgroundResource(R.drawable.circulo_coral)
                    }
                    fila.findViewById<TextView>(R.id.fechaFila).text = fecha(p.getLong("fecha"))
                    fila.findViewById<TextView>(R.id.tituloFila).text = titulo(p)
                    fila.findViewById<TextView>(R.id.resumenFila).text = p.getString("resumen")
                    fila.setOnClickListener {
                        startActivity(Intent(this, RevisionForoActivity::class.java).putExtra("publicacion", p.getString("id")))
                    }
                    lista.addView(fila)
                }
            }
        } else solicitar({ token ->
            val p = pedir(token, "$ruta/$id").comoJson()!!
            val foto = p.optString("foto").takeIf { it.isNotEmpty() }?.let {
                val bytes = Base64.decode(it, Base64.DEFAULT)
                val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
                while (maxOf(opciones.outHeight, opciones.outWidth) / opciones.inSampleSize.coerceAtLeast(1) > 1280) {
                    opciones.inSampleSize = opciones.inSampleSize.coerceAtLeast(1) * 2
                }
                opciones.inJustDecodeBounds = false
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
            }
            p to foto
        }, fallo) { (p, foto) ->
            cargado = true
            actualizar.visibility = View.GONE
            estado.text = if (p.has("foto") && foto == null) getString(R.string.foro_foto_error) else ""
            cabecera.text = titulo(p)
            findViewById<View>(R.id.revisionDetalle).visibility = View.VISIBLE
            findViewById<TextView>(R.id.revisionRelato).text = p.getString("relato")
            texto.setText(p.getString("relato"))
            if (!p.isNull("referencia")) findViewById<TextView>(R.id.revisionLugar).apply {
                visibility = View.VISIBLE
                text = getString(R.string.foro_distrito_fecha, getString(R.string.foro_referencia), p.getString("referencia"))
            }
            if (foto != null) findViewById<ImageView>(R.id.revisionFoto).apply {
                setImageBitmap(foto)
                visibility = View.VISIBLE
            }
        }
    }

    private fun confirmar(aceptar: Boolean) {
        val publico = texto.text.toString().trim()
        if (aceptar && publico.isBlank()) {
            texto.error = getString(R.string.foro_texto_falta)
            return
        }
        AlertDialog.Builder(this)
            .setMessage(if (aceptar) R.string.revision_confirmar else R.string.revision_descartar)
            .setNegativeButton(R.string.cancelar, null)
            .setPositiveButton(if (aceptar) R.string.revision_aprobar else R.string.revision_rechazar) { _, _ ->
                val datos = JSONObject().put("estado", if (aceptar) "APROBADA" else "RECHAZADA")
                if (aceptar) datos.put("texto", publico)
                aprobar.isEnabled = false
                rechazar.isEnabled = false
                texto.isEnabled = false
                solicitar({ pedir(it, "$ruta/$id", datos, editar = true) }, {
                    aprobar.isEnabled = true
                    rechazar.isEnabled = true
                    texto.isEnabled = true
                }) {
                    estado.setText(R.string.revision_exito)
                    if (!discreta.estaVisible()) finish()
                }
            }.show()
    }
}
