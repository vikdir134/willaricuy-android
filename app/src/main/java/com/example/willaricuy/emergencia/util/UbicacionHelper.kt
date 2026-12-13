package com.example.willaricuy.emergencia.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.willaricuy.emergencia.NivelUbicacion
import com.example.willaricuy.emergencia.PosicionUbicacion

enum class MotivoFalloUbicacion { SIN_PERMISO, SIN_PROVEEDOR, ERROR }

interface UbicacionListener {
    fun alRecibirPosicion(posicion: PosicionUbicacion)
    fun alFallar(motivo: MotivoFalloUbicacion)
}

class UbicacionHelper(contexto: Context) {
    private val contexto = contexto.applicationContext
    private val manager = this.contexto.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var escuchaActiva: LocationListener? = null

    fun tienePermisoPreciso(): Boolean = concedido(Manifest.permission.ACCESS_FINE_LOCATION)

    fun tienePermiso(): Boolean = tienePermisoPreciso() || concedido(Manifest.permission.ACCESS_COARSE_LOCATION)

    fun nivelDisponible(): NivelUbicacion =
        if (tienePermisoPreciso()) NivelUbicacion.PRECISA else NivelUbicacion.APROXIMADA

    @SuppressLint("MissingPermission")
    fun iniciar(listener: UbicacionListener) {
        detener()
        if (!tienePermiso()) {
            listener.alFallar(MotivoFalloUbicacion.SIN_PERMISO)
            return
        }
        val proveedores = proveedoresActivos()
        if (proveedores.isEmpty()) {
            listener.alFallar(MotivoFalloUbicacion.SIN_PROVEEDOR)
            return
        }
        try {
            val escucha = crearEscucha(listener)
            escuchaActiva = escucha
            proveedores.forEach {
                manager.requestLocationUpdates(it, INTERVALO_MS, DISTANCIA_MINIMA_M, escucha, Looper.getMainLooper())
            }
            proveedores.mapNotNull { manager.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
                ?.let { listener.alRecibirPosicion(aPosicion(it)) }
        } catch (e: SecurityException) {
            detener()
            listener.alFallar(MotivoFalloUbicacion.SIN_PERMISO)
        } catch (e: RuntimeException) {
            detener()
            listener.alFallar(MotivoFalloUbicacion.ERROR)
        }
    }

    // En API 21 y 22 removeUpdates exige uno de los dos permisos de ubicación.
    // Lint no reconoce la comprobación que se hace en tienePermiso().
    @SuppressLint("MissingPermission")
    fun detener() {
        val escucha = escuchaActiva ?: return
        escuchaActiva = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M && !tienePermiso()) return
        try {
            manager.removeUpdates(escucha)
        } catch (_: SecurityException) {
            // El usuario pudo retirar el permiso mientras se buscaba la ubicación.
        }
    }

    private fun proveedoresActivos(): List<String> {
        val candidatos = mutableListOf<String>()
        if (tienePermisoPreciso()) candidatos.add(LocationManager.GPS_PROVIDER)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) candidatos.add(LocationManager.FUSED_PROVIDER)
        candidatos.add(LocationManager.NETWORK_PROVIDER)
        return candidatos.filter { manager.isProviderEnabled(it) }
    }

    private fun crearEscucha(listener: UbicacionListener) = object : LocationListener {
        override fun onLocationChanged(location: Location) = listener.alRecibirPosicion(aPosicion(location))

        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Requerido para Android anterior a 10.")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private fun aPosicion(ubicacion: Location) =
        PosicionUbicacion(ubicacion.latitude, ubicacion.longitude, ubicacion.accuracy, ubicacion.time)

    private fun concedido(permiso: String): Boolean =
        ContextCompat.checkSelfPermission(contexto, permiso) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val INTERVALO_MS = 15_000L
        private const val DISTANCIA_MINIMA_M = 10f
    }
}
