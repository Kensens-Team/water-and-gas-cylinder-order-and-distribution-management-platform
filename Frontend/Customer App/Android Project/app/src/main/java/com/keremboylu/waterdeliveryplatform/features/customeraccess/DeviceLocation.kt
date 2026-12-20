package com.keremboylu.waterdeliveryplatform.features.customeraccess

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.delay

@SuppressLint("MissingPermission")
@Composable
internal fun rememberLocate(onResult: (Point?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentResult by rememberUpdatedState(onResult)
    var request by remember { mutableStateOf<CancellationTokenSource?>(null) }
    fun locate() {
        val source = CancellationTokenSource()
        request = source
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, source.token)
                .addOnCompleteListener { task ->
                    if (source.token.isCancellationRequested) return@addOnCompleteListener
                    request = null
                    currentResult(if (task.isSuccessful) task.result?.let { Point(it.latitude, it.longitude) } else null)
                }
        } catch (_: SecurityException) {
            request = null
            currentResult(null)
        }
    }
    LaunchedEffect(request) {
        val active = request ?: return@LaunchedEffect
        delay(15000)
        if (request === active) {
            active.cancel()
            request = null
            currentResult(null)
        }
    }
    DisposableEffect(Unit) { onDispose { request?.cancel() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) locate() else currentResult(null)
    }
    return {
        if (ContextCompat.checkSelfPermission(context, ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            locate()
        else permission.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
    }
}
