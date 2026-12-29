package com.safestep.app

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.tasks.await

internal fun Location.ageMs() = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000
internal fun usableFix(age: Long, accuracy: Float, cached: Boolean) =
    age in 0L..(if (cached) 60000L else 15000L) && accuracy > 0 && accuracy <= (if (cached) 75f else 100f)

internal fun Location.usable(cached: Boolean) = hasAccuracy() && usableFix(ageMs(), accuracy, cached)
internal fun Location.description() = (if (ageMs() > 15000) "Son konum" else "Konum") +
    " · ${ageMs()/1000} sn önce · ±${kotlin.math.ceil(accuracy).toInt()} m"

// Both callers request runtime permission first. Clean up on timeout, navigation and cancellation.
@SuppressLint("MissingPermission")
internal suspend fun findPosition(context: Context): Location? = withContext(Dispatchers.Main.immediate) {
    val manager = context.getSystemService(LocationManager::class.java)
    val providers = manager.getProviders(true).filter { it == "gps" || it == "network" }
    if (providers.isEmpty()) return@withContext null
    val fixes = Channel<Location>(Channel.CONFLATED)
    val recent = mutableListOf<Location>()
    val callback = object : LocationListener {
        override fun onLocationChanged(l: Location) { if (l.usable(false)) fixes.trySend(l) }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }
    val token = CancellationTokenSource()
    val fused = launch {
        try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val request = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(15000).setDurationMillis(25000).build()
            client.getCurrentLocation(request, token.token).await()?.let {
                if (it.usable(false)) fixes.trySend(it)
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* platform remains active */ }
    }
    val cache = launch {
        try {
            LocationServices.getFusedLocationProviderClient(context).lastLocation.await()?.let { recent.add(it) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* optional cache */ }
    }
    try {
        for (provider in providers) {
            try {
                manager.requestLocationUpdates(provider, 1000L, 0f, callback, Looper.getMainLooper())
                manager.getLastKnownLocation(provider)?.let { recent.add(it) }
            } catch (_: SecurityException) { /* coarse permission may exclude GPS */ }
        }
        withTimeoutOrNull(25000) { fixes.receive() }?.takeIf { it.usable(false) }
            ?: recent.filter { it.usable(true) }.maxByOrNull { it.elapsedRealtimeNanos }
    } finally {
        token.cancel()
        fused.cancel()
        cache.cancel()
        manager.removeUpdates(callback)
        fixes.close()
    }
}
