package dev.treequill.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    private const val GPS_PRIORITY_TIMEOUT_MS = 4_500L
    private const val NETWORK_GRACE_TIMEOUT_MS = 2_500L
    private const val GOOD_GPS_ACCURACY_METERS = 35f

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

    /**
     * Races GPS and Network location providers in parallel so outdoor fixes are meter-accurate
     * while indoor/canopy checks quickly fall back to Network or cached location without stalling.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchBestLocation(context: Context): GpsCoordinate? = coroutineScope {
        if (!hasLocationPermission(context)) return@coroutineScope null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@coroutineScope null

        val gpsJob = async {
            withTimeoutOrNull(GPS_PRIORITY_TIMEOUT_MS) {
                requestProviderFix(context, manager, LocationManager.GPS_PROVIDER)
            }
        }
        val networkJob = async {
            withTimeoutOrNull(GPS_PRIORITY_TIMEOUT_MS + NETWORK_GRACE_TIMEOUT_MS) {
                requestProviderFix(context, manager, LocationManager.NETWORK_PROVIDER)
            }
        }

        val gpsFix = gpsJob.await()
        val gpsCoord = gpsFix?.toCoordinate(isCached = false)
        if (gpsCoord != null && (gpsCoord.accuracyMeters == null || gpsCoord.accuracyMeters <= GOOD_GPS_ACCURACY_METERS)) {
            networkJob.cancel()
            return@coroutineScope gpsCoord
        }

        val networkFix = networkJob.await()
        val networkCoord = networkFix?.toCoordinate(isCached = false)
        val selected = selectBestLocationCandidate(gpsCoord, networkCoord)
        if (selected != null) {
            return@coroutineScope selected
        }

        bestLastKnownLocation(manager)?.toCoordinate(isCached = true)
    }

    fun selectBestLocationCandidate(
        gps: GpsCoordinate?,
        network: GpsCoordinate?
    ): GpsCoordinate? {
        if (gps == null) return network
        if (network == null) return gps
        val gpsAcc = gps.accuracyMeters ?: Float.MAX_VALUE
        val netAcc = network.accuracyMeters ?: Float.MAX_VALUE
        return if (gpsAcc <= GOOD_GPS_ACCURACY_METERS || gpsAcc <= netAcc) gps else network
    }

    private fun Location.toCoordinate(isCached: Boolean): GpsCoordinate = GpsCoordinate(
        latitude = round5(latitude),
        longitude = round5(longitude),
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        isCachedEstimate = isCached
    )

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
        val nowMs = System.currentTimeMillis()
        val recentCutoffMs = nowMs - 60 * 60 * 1000L
        var bestRecent: Location? = null
        var bestAny: Location? = null

        for (p in providers) {
            val candidate = try {
                manager.getLastKnownLocation(p)
            } catch (_: Exception) {
                null
            } ?: continue
            if (candidate.time >= recentCutoffMs) {
                if (bestRecent == null || candidate.accuracy < bestRecent.accuracy) {
                    bestRecent = candidate
                }
            }
            if (bestAny == null || candidate.accuracy < bestAny.accuracy) {
                bestAny = candidate
            }
        }
        return bestRecent ?: bestAny
    }

    private fun round5(value: Double): Double = (value * 100_000.0).roundToLong() / 100_000.0
}
