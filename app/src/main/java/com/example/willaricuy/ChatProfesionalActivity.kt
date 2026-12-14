package com.example.willaricuy

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import java.util.UUID

class ChatProfesionalActivity : PantallaPrivada() {
    private val ruta by lazy { "/api/ayuda/chats/" + intent.getStringExtra("otro") }
    private val entrada by lazy { findViewById<EditText>(R.id.inputMensajeChat) }
    private val enviar by lazy { findViewById<Button>(R.id.botonEnviarChat) }
    private val lista by lazy { findViewById<RecyclerView>(R.id.scrollChat) }
    private val reloj = Handler(Looper.getMainLooper())
    private val mensajes = mutableListOf<JSONObject>()
    private var activo = false
    private var cargando = false
    private var enviando = false
    private var pendiente: JSONObject? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preparar(R.layout.activity_chat_profesional, R.string.ayuda_chats, savedInstanceState)
        findViewById<TextView>(R.id.nombreChat).text = intent.getStringExtra("nombre")
        val prueba = intent.getBooleanExtra("demo", false) || sesiones.cuenta()?.usuario?.demo == true
        findViewById<TextView>(R.id.avisoChat).apply {
            visibility = if (prueba) View.GONE else View.VISIBLE
            setText(R.string.ayuda_alias)
        }
        lista.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        lista.adapter = AdaptadorMensajes()
        enviar.isEnabled = false
        enviar.setOnClickListener { enviarMensaje() }
    }

    override fun onResume() {
        super.onResume()
        activo = true
        recibir()
    }

    override fun onPause() {
        activo = false
        reloj.removeCallbacksAndMessages(null)
        super.onPause()
    }

    private fun programar(espera: Long) {
        reloj.removeCallbacksAndMessages(null)
        if (activo) reloj.postDelayed({ recibir() }, espera)
    }

    private fun recibir() {
        if (cargando || enviando || !activo) return
        cargando = true
        val desde = mensajes.lastOrNull()?.getLong("orden") ?: 0L
        solicitar({ pedir(it, "$ruta?desde=$desde").comoArreglo()!! }, {
            cargando = false
            programar(6000)
        }) { nuevos ->
            cargando = false
            val inicio = mensajes.size
            val alFinal = !lista.canScrollVertically(1)
            for (i in 0 until nuevos.length()) mensajes.add(nuevos.getJSONObject(i))
            if (mensajes.size > inicio) {
                lista.adapter?.notifyItemRangeInserted(inicio, mensajes.size - inicio)
                if (alFinal || mensajes.last().getBoolean("propio")) lista.scrollToPosition(mensajes.lastIndex)
            }
            if (!enviando) {
                enviar.isEnabled = true
                if (pendiente == null) estado.text = if (mensajes.isEmpty()) getString(R.string.ayuda_primer_mensaje) else ""
                programar(if (nuevos.length() == 100) 0 else 3000)
            }
        }
    }

    private fun enviarMensaje() {
        val texto = entrada.text.toString().trim()
        if (texto.isEmpty()) {
            entrada.error = getString(R.string.foro_texto_falta)
            return
        }
        val datos = pendiente?.takeIf { it.getString("texto") == texto }
            ?: JSONObject().put("id", UUID.randomUUID().toString()).put("texto", texto)
        pendiente = datos
        enviando = true
        enviar.isEnabled = false
        entrada.isEnabled = false
        estado.setText(R.string.ayuda_enviando)
        solicitar({ pedir(it, ruta, datos) }, {
            enviando = false
            enviar.isEnabled = true
            entrada.isEnabled = true
            enviar.setText(R.string.ayuda_reintentar)
            programar(3000)
        }) {
            enviando = false
            pendiente = null
            entrada.text.clear()
            entrada.isEnabled = true
            enviar.isEnabled = true
            enviar.setText(R.string.enviar)
            estado.text = ""
            recibir()
        }
    }

    private class Fila(val grupo: LinearLayout) : RecyclerView.ViewHolder(grupo)

    private inner class AdaptadorMensajes : RecyclerView.Adapter<Fila>() {
        override fun getItemCount() = mensajes.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Fila(layoutInflater.inflate(R.layout.item_mensaje, parent, false) as LinearLayout)

        override fun onBindViewHolder(holder: Fila, position: Int) {
            val mensaje = mensajes[position]
            val propio = mensaje.getBoolean("propio")
            val margen = (40 * resources.displayMetrics.density).toInt()
            with(holder.grupo) {
                gravity = if (propio) Gravity.END else Gravity.START
                setPaddingRelative(if (propio) margen else 0, paddingTop, if (propio) 0 else margen, paddingBottom)
                findViewById<View>(R.id.burbuja).setBackgroundResource(
                    if (propio) R.drawable.cuadro_turquesa else R.drawable.fondo_fila)
                findViewById<TextView>(R.id.cuerpoMensaje).text = mensaje.getString("texto")
                val hora = fecha(mensaje.getLong("fecha"))
                findViewById<TextView>(R.id.horaMensaje).text =
                    if (propio) getString(R.string.ayuda_tu_mensaje, hora) else hora
            }
        }
    }
}
