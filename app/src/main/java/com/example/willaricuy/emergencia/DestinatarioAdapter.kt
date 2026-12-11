package com.example.willaricuy.emergencia

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.recyclerview.widget.RecyclerView
import com.example.willaricuy.R

// Adaptador de la lista "Contactos notificados" dentro de CompartirUbicacionActivity.
class DestinatarioAdapter : RecyclerView.Adapter<DestinatarioAdapter.DestinatarioViewHolder>() {

    private val destinatarios = mutableListOf<DestinatarioAlerta>()
    private var comparticionDetenida = false

    fun actualizar(nuevaLista: List<DestinatarioAlerta>) {
        destinatarios.clear()
        destinatarios.addAll(nuevaLista)
        notifyDataSetChanged()
    }

    fun marcarDetenida(detenida: Boolean) {
        comparticionDetenida = detenida
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(padre: ViewGroup, tipoVista: Int): DestinatarioViewHolder {
        val vista = LayoutInflater.from(padre.context)
            .inflate(R.layout.item_destinatario_ubicacion, padre, false)
        return DestinatarioViewHolder(vista)
    }

    override fun onBindViewHolder(holder: DestinatarioViewHolder, posicion: Int) {
        holder.render(destinatarios[posicion], comparticionDetenida)
    }

    override fun getItemCount(): Int = destinatarios.size

    class DestinatarioViewHolder(vista: View) : RecyclerView.ViewHolder(vista) {
        private val textoInicial: TextView = vista.findViewById(R.id.textoInicialDestinatario)
        private val textoNombre: TextView = vista.findViewById(R.id.textoNombreDestinatario)
        private val textoEstado: TextView = vista.findViewById(R.id.textoEstadoDestinatario)

        fun render(destinatario: DestinatarioAlerta, detenida: Boolean) {
            textoInicial.text = destinatario.iniciales.take(1)
            textoNombre.text = destinatario.nombre
            textoEstado.setText(textoSegunEstado(destinatario.estadoEnvio, detenida))
        }

        // Una compartición detenida marca como "Cancelado" todo lo que aún no fue confirmado.
        @StringRes
        private fun textoSegunEstado(estado: EstadoEnvio, detenida: Boolean): Int = when {
            detenida && estado != EstadoEnvio.CONFIRMADO -> R.string.estado_envio_cancelado
            estado == EstadoEnvio.CONFIRMADO -> R.string.estado_envio_confirmado
            estado == EstadoEnvio.FALLIDO -> R.string.estado_envio_fallido
            else -> R.string.estado_envio_pendiente
        }
    }
}