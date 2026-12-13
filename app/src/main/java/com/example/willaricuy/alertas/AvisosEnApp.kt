package com.example.willaricuy.alertas

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import com.example.willaricuy.AlertaRecibidaActivity
import com.example.willaricuy.R
import java.util.concurrent.Executors

class AvisosEnApp : Application(), Application.ActivityLifecycleCallbacks {
    private val hilo = Handler(Looper.getMainLooper())
    private val red = Executors.newSingleThreadExecutor()
    private val instalacion by lazy { InstalacionComunitaria(this) }
    private val repositorio by lazy { RepositorioAlertasComunitarias.obtener(this) }
    private var pantalla: Activity? = null
    private var consultando = false
    private var aviso: View? = null
    private var mostrado: String? = null
    private val vistos = mutableSetOf<String>()
    private val revisar = Runnable { consultar() }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityResumed(activity: Activity) {
        pantalla = activity
        if (activity is AlertaRecibidaActivity) activity.intent.getStringExtra(ExtrasAlerta.ID)?.let { vistos.add(it) }
        comprobar()
    }

    override fun onActivityPaused(activity: Activity) {
        if (pantalla !== activity) return
        ocultar()
        pantalla = null
        hilo.removeCallbacks(revisar)
    }

    fun comprobar() {
        hilo.removeCallbacks(revisar)
        hilo.post(revisar)
    }

    fun ocultar() {
        aviso?.let { (it.parent as? FrameLayout)?.removeView(it) }
        aviso = null
        mostrado = null
    }

    private fun permite(activity: Activity): Boolean =
        !activity.isFinishing && !activity.isDestroyed && instalacion.participacionVigente() &&
            NotificacionesComunitarias.permitidas(this) &&
            activity.findViewById<View>(R.id.vistaDiscreta)?.visibility != View.VISIBLE

    private fun consultar() {
        hilo.removeCallbacks(revisar)
        val actual = pantalla ?: return
        if (instalacion.participacionVigente()) hilo.postDelayed(revisar, 10_000)
        if (!permite(actual)) {
            ocultar()
            if (!instalacion.participacionVigente()) vistos.clear()
            return
        }
        if (consultando) return
        val cuenta = instalacion.tokenReceptor() ?: return
        consultando = true
        red.execute {
            val pendientes = runCatching {
                repositorio.recibidas().filter { it.estado == "ACTIVA" && it.respuesta == "PENDIENTE" }
                    .map { it.id }
            }.getOrNull()
            hilo.post {
                consultando = false
                if (actual !== pantalla) return@post
                if (!permite(actual) || cuenta != instalacion.tokenReceptor() || pendientes == null) {
                    ocultar()
                    return@post
                }
                vistos.retainAll(pendientes.toSet())
                val id = pendientes.firstOrNull { it !in vistos }
                if (id != mostrado) {
                    ocultar()
                    if (id != null) mostrar(actual, id)
                }
            }
        }
    }

    private fun mostrar(activity: Activity, id: String) {
        val raiz = activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val margen = (12 * resources.displayMetrics.density).toInt()
        val barra = LinearLayout(activity).apply {
            setBackgroundResource(R.drawable.fondo_turquesa)
            elevation = margen.toFloat()
        }
        fun boton() = Button(activity).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setTextColor(ContextCompat.getColor(activity, R.color.blanco))
            isAllCaps = false
            setPadding(margen, margen, margen, margen)
        }
        barra.addView(boton().apply {
            setText(R.string.aviso_interno)
            setOnClickListener {
                if (!permite(activity)) return@setOnClickListener ocultar()
                vistos.add(id)
                ocultar()
                activity.startActivity(Intent(activity, AlertaRecibidaActivity::class.java).putExtra(ExtrasAlerta.ID, id))
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        barra.addView(boton().apply {
            text = "×"
            textSize = 22f
            contentDescription = getString(R.string.aviso_cerrar)
            setOnClickListener { vistos.add(id); ocultar() }
        }, LinearLayout.LayoutParams(margen * 4, LinearLayout.LayoutParams.WRAP_CONTENT))
        raiz.addView(barra, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            setMargins(margen, margen * 6, margen, 0)
        })
        mostrado = id
        aviso = barra
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
