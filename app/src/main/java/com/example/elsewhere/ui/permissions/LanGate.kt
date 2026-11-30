package com.example.elsewhere.ui.permissions

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.elsewhere.BuildConfig

private fun Context.isWifiConnected(): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
}

@Composable
fun LanGate(
    explanation: String,
    content: @Composable () -> Unit,
) {
    if (!BuildConfig.LAN_BEACONS) {
        content()
        return
    }

    val context = LocalContext.current
    var wifiConnected by remember { mutableStateOf(context.isWifiConnected()) }
    LifecycleResumeEffect(Unit) {
        wifiConnected = context.isWifiConnected()
        onPauseOrDispose { }
    }

    if (wifiConnected) {
        content()
    } else {
        GateCard(
            title = "Connect to Wi-Fi",
            body = "$explanation Everyone must join the same Wi-Fi network.",
            action = "Open Wi-Fi settings",
            onAction = { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
        )
    }
}
