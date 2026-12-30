package com.music.bitchord.beta

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Asks once for the rough location and picks the local news filter from it. */
@Composable
internal fun FindHome() {
    val context = LocalContext.current
    var answered by remember { mutableStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answered++ }
    LaunchedEffect(answered) {
        val prefs = context.getSharedPreferences("news_home", Context.MODE_PRIVATE)
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!allowed) {
            News.country = ""
            if (!prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        } else {
            News.country = prefs.getString("country", "").orEmpty()
            val found = withContext(Dispatchers.IO) { countryOf(context) }
            if (found.isNotEmpty()) {
                News.country = found
                prefs.edit().putString("country", found).apply()
            }
        }
    }
}

/** The two-letter country the phone is in, by its location, else by the mobile network it is on. */
@Suppress("DEPRECATION", "MissingPermission")
private suspend fun countryOf(context: Context): String {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val place: Location? = runCatching {
        manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
    }.getOrNull() ?: if (Build.VERSION.SDK_INT >= 30 && runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
        withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine<Location?> { waiting ->
                runCatching {
                    manager.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, context.mainExecutor) { waiting.resume(it) }
                }.onFailure { waiting.resume(null) }
            }
        }
    } else null
    val named = place?.let {
        runCatching { Geocoder(context, Locale.US).getFromLocation(it.latitude, it.longitude, 1)?.firstOrNull()?.countryCode }.getOrNull()
    }
    val network = (context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)?.networkCountryIso
    return (named ?: network).orEmpty().uppercase(Locale.US)
}
