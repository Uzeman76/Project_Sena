package com.sena.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.sena.app.model.UserLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class LocationSharingManager(private val context: Context) {
    private val locationManager: LocationManager? =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isSharing = MutableStateFlow(false)
    val isSharing: StateFlow<Boolean> = _isSharing.asStateFlow()

    private val _currentLocation = MutableStateFlow<UserLocation?>(null)
    val currentLocation: StateFlow<UserLocation?> = _currentLocation.asStateFlow()

    private val activeListeners = mutableListOf<LocationListener>()
    private var lastDispatchedLocation: Location? = null

    fun hasFineLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCoarseLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasLocationPermission(): Boolean {
        return hasFineLocationPermission() || hasCoarseLocationPermission()
    }

    fun isLocationProviderEnabled(): Boolean {
        val lm = locationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun startSharing(): Boolean {
        val lm = locationManager ?: return false
        if (!hasLocationPermission()) {
            _isSharing.value = false
            return false
        }

        // Emit best last-known location immediately for instant UX
        getBestLastKnownLocation()?.let { loc ->
            if (loc.isValidCoordinate()) {
                lastDispatchedLocation = loc
                _currentLocation.value = loc.toUserLocation()
            }
        }

        if (_isSharing.value && activeListeners.isNotEmpty()) {
            return true
        }

        clearRegisteredListeners()

        val hasFine = hasFineLocationPermission()
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
        }

        val availableProviders = runCatching { lm.allProviders }.getOrNull().orEmpty()
        var registeredAny = false

        for (provider in providers) {
            if (!availableProviders.contains(provider)) continue
            val providerListener = createSafeListener { location ->
                if (location.isValidCoordinate() && isBetterLocation(location, lastDispatchedLocation)) {
                    lastDispatchedLocation = location
                    _currentLocation.value = location.toUserLocation()
                }
            }
            val ok = runCatching {
                lm.requestLocationUpdates(
                    provider,
                    MIN_UPDATE_INTERVAL_MS,
                    MIN_UPDATE_DISTANCE_M,
                    providerListener,
                    Looper.getMainLooper()
                )
                true
            }.getOrDefault(false)

            if (ok) {
                activeListeners.add(providerListener)
                registeredAny = true
            }
        }

        _isSharing.value = registeredAny
        return registeredAny
    }

    fun stopSharing() {
        clearRegisteredListeners()
        lastDispatchedLocation = null
        _isSharing.value = false
        _currentLocation.value = null
    }

    private fun clearRegisteredListeners() {
        val lm = locationManager
        if (lm != null) {
            activeListeners.forEach { listener ->
                runCatching { lm.removeUpdates(listener) }
            }
        }
        activeListeners.clear()
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocationOnce(onResult: (UserLocation?) -> Unit) {
        val lm = locationManager
        if (lm == null || !hasLocationPermission()) {
            onResult(null)
            return
        }

        // If already sharing live and we have a recent fix, return it right away
        val live = _currentLocation.value
        if (live != null && System.currentTimeMillis() - live.updatedAt < 60_000L) {
            onResult(live)
            return
        }

        val bestLast = getBestLastKnownLocation()?.takeIf { it.isValidCoordinate() }
        if (bestLast != null && System.currentTimeMillis() - bestLast.time < 2 * 60_000L) {
            onResult(bestLast.toUserLocation())
            return
        }

        var delivered = false
        val tempListeners = mutableListOf<LocationListener>()

        fun finishWith(loc: UserLocation?) {
            if (delivered) return
            delivered = true
            tempListeners.forEach { l -> runCatching { lm.removeUpdates(l) } }
            tempListeners.clear()
            onResult(loc)
        }

        val hasFine = hasFineLocationPermission()
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
        }

        val availableProviders = runCatching { lm.allProviders }.getOrNull().orEmpty()
        var requested = false

        for (provider in providers) {
            if (!availableProviders.contains(provider)) continue
            val isEnabled = runCatching {
                provider == LocationManager.FUSED_PROVIDER || lm.isProviderEnabled(provider)
            }.getOrDefault(false)
            if (!isEnabled) continue

            val listener = createSafeListener { location ->
                if (location.isValidCoordinate()) {
                    finishWith(location.toUserLocation())
                }
            }
            val ok = runCatching {
                lm.requestLocationUpdates(
                    provider,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
                true
            }.getOrDefault(false)

            if (ok) {
                tempListeners.add(listener)
                requested = true
            }
        }

        if (!requested) {
            finishWith(bestLast?.toUserLocation())
            return
        }

        // Fallback timeout after 8 seconds -> return last known if available
        mainHandler.postDelayed({
            finishWith(bestLast?.toUserLocation())
        }, 8000L)
    }

    private fun createSafeListener(onSafeLocation: (Location) -> Unit): LocationListener {
        return object : LocationListener {
            override fun onLocationChanged(location: Location) {
                runCatching { onSafeLocation(location) }
            }

            override fun onLocationChanged(locations: MutableList<Location>) {
                runCatching {
                    locations.lastOrNull()?.let { onSafeLocation(it) }
                }
            }

            override fun onFlushComplete(requestCode: Int) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Suppress("OVERRIDE_DEPRECATION")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(): Location? {
        val lm = locationManager ?: return null
        val hasFine = hasFineLocationPermission()
        val providers = runCatching { lm.getProviders(true) }.getOrNull().orEmpty()
        var best: Location? = null
        for (provider in providers) {
            if (!hasFine && provider == LocationManager.GPS_PROVIDER) continue
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (!loc.isValidCoordinate()) continue
            if (best == null || isBetterLocation(loc, best)) {
                best = loc
            }
        }
        return best
    }

    private fun Location.isValidCoordinate(): Boolean {
        return latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -85.05..85.05 &&
            longitude in -180.0..180.0
    }

    private fun isBetterLocation(candidate: Location, currentBest: Location?): Boolean {
        if (currentBest == null) return true
        val timeDelta = candidate.time - currentBest.time
        val isSignificantlyNewer = timeDelta > 30_000L
        val isSignificantlyOlder = timeDelta < -30_000L
        if (isSignificantlyNewer) return true
        if (isSignificantlyOlder) return false

        val accuracyDelta = candidate.accuracy - currentBest.accuracy
        val isMoreAccurate = accuracyDelta < 0f
        val isNewer = timeDelta > 0L
        val isSignificantlyLessAccurate = accuracyDelta > 150f

        return isMoreAccurate || (isNewer && !isSignificantlyLessAccurate)
    }

    private fun Location.toUserLocation(): UserLocation {
        val safeAcc = if (accuracy.isFinite() && accuracy >= 0f) accuracy else 0f
        return UserLocation(
            latitude = latitude.coerceIn(-85.0, 85.0),
            longitude = longitude.coerceIn(-180.0, 180.0),
            accuracyMeters = safeAcc,
            updatedAt = System.currentTimeMillis()
        )
    }

    companion object {
        private const val MIN_UPDATE_INTERVAL_MS = 6_000L
        private const val MIN_UPDATE_DISTANCE_M = 8f

        fun formatDistanceBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): String {
            return runCatching {
                val results = FloatArray(1)
                Location.distanceBetween(lat1, lon1, lat2, lon2, results)
                val meters = results[0].takeIf { it.isFinite() && it >= 0f } ?: 0f
                when {
                    meters < 1000f -> "${meters.toInt()} m"
                    meters < 10_000f -> String.format(Locale.FRANCE, "%.1f km", meters / 1000f)
                    else -> "${(meters / 1000f).toInt()} km"
                }
            }.getOrDefault("0 m")
        }

        fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
            val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
            return when {
                diffSec < 45L -> "à l'instant"
                diffSec < 3600L -> "il y a ${diffSec / 60L} min"
                diffSec < 86_400L -> "il y a ${diffSec / 3600L} h"
                else -> "il y a ${diffSec / 86_400L} j"
            }
        }
    }
}
