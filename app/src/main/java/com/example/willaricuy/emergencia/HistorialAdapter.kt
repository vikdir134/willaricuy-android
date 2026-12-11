package com.example.willaricuy.emergencia

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.willaricuy.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Adaptador de la pantalla de Historial Local de Alertas.
class HistorialAdapter(private val onVerDetalle: (Alerta) -> Unit) :
    RecyclerView.Adapter<HistorialAdapter.HistorialViewHolder>() {

    private val alertas = mutableListOf<Alerta>()

    fun actualizar(nuevaLista: List<Alerta>) {
        alertas.clear()
        alertas.addAll(nuevaLista)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): HistorialViewHolder {
        val vista = LayoutInflater.from(padre.context)
            .inflate(R.layout.item_historial_alerta, padre, false)
        return HistorialViewHolder(vista)
    }

    override fun onBindViewHolder(holder: HistorialViewHolder, posicion: Int) {
        holder.render(alertas[posicion], onVerDetalle)
    }

    override fun getItemCount(): Int = alertas.size

    class HistorialViewHolder(vista: View) : RecyclerView.ViewHolder(vista) {
        private val contexto = vista.context
        private val punto: View = vista.findViewById(R.id.puntoTipoAlerta)
        private val textoTipo: TextView = vista.findViewById(R.id.textoTipoAlerta)
        private val textoEstado: TextView = vista.findViewById(R.id.textoEstadoAlerta)
        private val textoFecha: TextView = vista.findViewById(R.id.textoFechaAlerta)
        private val textoDestinatarios: TextView = vista.findViewById(R.id.textoDestinatariosAlerta)

        fun render(alerta: Alerta, onAction: (Alerta) -> Unit) {
            textoTipo.text = textoSegunTipo(alerta.tipo)
            textoEstado.text = textoSegunEstado(alerta.estado)
            textoFecha.text = formatearFecha(alerta.creadaEn)
            textoDestinatarios.text = contexto.getString(
                R.string.destinatarios_formato,
                alerta.destinatarios.size
            )
            punto.setBackgroundResource(colorSegunTipo(alerta.tipo))
            itemView.setOnClickListener { onAction(alerta) }
        }

        private fun formatearFecha(instanteMs: Long): String =
            SimpleDateFormat(contexto.getString(R.string.formato_fecha_alerta), LOCALE_PERU).format(Date(instanteMs))

        private fun textoSegunTipo(tipo: TipoAlerta): String = when (tipo) {
            TipoAlerta.EMERGENCIA -> contexto.getString(R.string.tipo_alerta_emergencia)
            TipoAlerta.UBICACION -> contexto.getString(R.string.tipo_alerta_ubicacion)
            TipoAlerta.CONTACTO -> contexto.getString(R.string.tipo_alerta_contacto)
            TipoAlerta.COMUNITARIA -> contexto.getString(R.string.tipo_alerta_comunitaria)
        }

        private fun textoSegunEstado(estado: EstadoAlerta): String = when (estado) {
            EstadoAlerta.ACTIVA -> contexto.getString(R.string.estado_activa)
            EstadoAlerta.FINALIZADA -> contexto.getString(R.string.estado_finalizada)
            EstadoAlerta.CANCELADA -> contexto.getString(R.string.estado_cancelada)
            EstadoAlerta.EXPIRADA -> contexto.getString(R.string.estado_expirada)
        }

        private fun colorSegunTipo(tipo: TipoAlerta): Int = when (tipo) {
            TipoAlerta.EMERGENCIA -> R.drawable.fondo_circulo_coral
            TipoAlerta.UBICACION -> R.drawable.fondo_circulo_turquesa
            TipoAlerta.CONTACTO -> R.drawable.fondo_circulo_azul
            TipoAlerta.COMUNITARIA -> R.drawable.fondo_circulo_salvia
        }

        private companion object {
            val LOCALE_PERU = Locale("es", "PE")
        }
    }
}