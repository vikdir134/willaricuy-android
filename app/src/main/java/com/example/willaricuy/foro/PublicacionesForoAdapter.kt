package com.example.willaricuy.foro

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.willaricuy.R
import java.text.DateFormat
import java.util.Date

internal class PublicacionesForoAdapter(
    private val alDarAbrazo: (PublicacionForo) -> Unit,
    private val alVerComentarios: (PublicacionForo) -> Unit
) : ListAdapter<PublicacionForo, PublicacionesForoAdapter.Tarjeta>(Diferencias) {
    private val formatoFecha = DateFormat.getDateInstance(DateFormat.MEDIUM)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Tarjeta = Tarjeta(
        LayoutInflater.from(parent.context).inflate(R.layout.item_publicacion_foro, parent, false)
    )

    override fun onBindViewHolder(holder: Tarjeta, position: Int) {
        val publicacion = getItem(position)
        val contexto = holder.itemView.context
        holder.autor.setText(when {
            publicacion.propia && publicacion.estado == EstadoForo.LOCAL -> R.string.foro_publicacion_local
            publicacion.propia -> R.string.foro_publicacion_propia
            publicacion.estado == EstadoForo.LOCAL -> R.string.foro_publicacion_ejemplo
            else -> R.string.foro_publicacion_anonima
        })
        holder.distritoFecha.text = contexto.getString(
            R.string.foro_distrito_fecha, publicacion.distrito, formatoFecha.format(Date(publicacion.fecha))
        )
        holder.mensaje.text = publicacion.mensaje
        val etiqueta = when (publicacion.estado) {
            EstadoForo.EN_REVISION -> R.string.foro_en_revision
            EstadoForo.RECHAZADA -> R.string.foro_rechazada
            else -> if (publicacion.aviso) R.string.foro_aviso else null
        }
        if (etiqueta != null) holder.estado.setText(etiqueta)
        holder.estado.visibility = if (etiqueta == null) View.GONE else View.VISIBLE
        holder.acciones.visibility = if (publicacion.estado == EstadoForo.APROBADA) View.VISIBLE else View.GONE
        holder.abrazo.isSelected = publicacion.abrazoEnviado
        holder.abrazo.paint.isFakeBoldText = publicacion.abrazoEnviado
        holder.abrazo.text = if (publicacion.abrazoEnviado) contexto.getString(R.string.foro_abrazo_enviado, publicacion.abrazos)
            else contexto.getString(R.string.foro_abrazo, publicacion.abrazos)
        holder.abrazo.setOnClickListener { alDarAbrazo(publicacion) }
        val comentarios = publicacion.cantidadComentarios
        holder.comentarios.text = contexto.resources.getQuantityString(R.plurals.foro_cantidad_comentarios, comentarios, comentarios)
        holder.comentarios.setOnClickListener { alVerComentarios(publicacion) }
    }

    class Tarjeta(vista: View) : RecyclerView.ViewHolder(vista) {
        val autor: TextView = vista.findViewById(R.id.foroAutor)
        val distritoFecha: TextView = vista.findViewById(R.id.foroDistritoFecha)
        val mensaje: TextView = vista.findViewById(R.id.foroMensaje)
        val estado: TextView = vista.findViewById(R.id.foroEstadoPublicacion)
        val acciones: View = vista.findViewById(R.id.foroAccionesPublicacion)
        val abrazo: Button = vista.findViewById(R.id.foroDarAbrazo)
        val comentarios: Button = vista.findViewById(R.id.foroVerComentarios)
    }

    private object Diferencias : DiffUtil.ItemCallback<PublicacionForo>() {
        override fun areItemsTheSame(anterior: PublicacionForo, nueva: PublicacionForo) = anterior.id == nueva.id
        override fun areContentsTheSame(anterior: PublicacionForo, nueva: PublicacionForo) = anterior == nueva
    }
}
