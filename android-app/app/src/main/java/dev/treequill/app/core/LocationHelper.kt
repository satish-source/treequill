package dev.treequill.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToLong

data class GpsCoordinate(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val isCachedEstimate: Boolean = false
)

object LocationHelper {
    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchBestLocation(context: Context): GpsCoordinate? {
        if (!hasLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val fresh = withTimeoutOrNull(10_000L) {
            requestProviderFix(context, manager, LocationManager.GPS_PROVIDER)
                ?: requestProviderFix(context, manager, LocationManager.NETWORK_PROVIDER)
        }
        if (fresh != null) {
            return GpsCoordinate(
                latitude = round5(fresh.latitude),
                longitude = round5(fresh.longitude),
                accuracyMeters = if (fresh.hasAccuracy()) fresh.accuracy else null,
                isCachedEstimate = false
            )
        }

        val last = bestLastKnownLocation(manager) ?: return null
        return GpsCoordinate(
            latitude = round5(last.latitude),
            longitude = round5(last.longitude),
            accuracyMeters = if (last.hasAccuracy()) last.accuracy else null,
            isCachedEstimate = true
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestProviderFix(
        context: Context,
        manager: LocationManager,
        provider: String
    ): Location? {
        val enabled = try {
            manager.isProviderEnabled(provider)
        } catch (_: Exception) {
            false
        }
        if (!enabled) return null

        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context)
                ) { location ->
                    if (cont.isActive) {
                        cont.resume(location)
                    }
                }
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun bestLastKnownLocation(manager: LocationManager): Location? {
        val providers = try {
            manager.getProviders(true)
        } catch (_: Exception) {
            emptyList()
        }
        var best: Location? = null
        for (p in providers) {
            val candidate = try {
                manager.getLastKnownLocation(p)
            } catch (_: Exception) {
                null
            } ?: continue
            if (best == null || candidate.accuracy < best.accuracy) {
                best = candidate
            }
        }
        return best
    }

    private fun round5(value: Double): Double = (value * 100_000.0).roundToLong() / 100_000.0
}
