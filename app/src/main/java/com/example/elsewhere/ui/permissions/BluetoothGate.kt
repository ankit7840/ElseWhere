package com.example.elsewhere.ui.permissions

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.elsewhere.BuildConfig
import com.example.elsewhere.ui.theme.BeaconTeal
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.Line
import com.example.elsewhere.ui.theme.MutedText
import com.example.elsewhere.ui.theme.Surface

/** Runtime permissions Beacons need: Nearby devices on Android 12+, location on older versions. */
val beaconPermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

private fun Context.hasBeaconPermissions(): Boolean =
    beaconPermissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

private fun Context.bluetoothAdapter(): BluetoothAdapter? =
    getSystemService(BluetoothManager::class.java)?.adapter

/**
 * Shows [content] only once Beacons can work: the phone has Bluetooth LE, the user granted
 * permission (ONB-3) and Bluetooth is on. Otherwise explains what's missing and how to fix it.
 * Always passes through when simulated Beacons are in use.
 */
@Composable
fun BluetoothGate(
    explanation: String,
    content: @Composable () -> Unit,
) {
    if (BuildConfig.FAKE_BEACONS) {
        content()
        return
    }

    val context = LocalContext.current
    val supported = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) && context.bluetoothAdapter() != null
    }
    var granted by remember { mutableStateOf(context.hasBeaconPermissions()) }
    var bluetoothOn by remember { mutableStateOf(context.bluetoothAdapter()?.isEnabled == true) }
    var askedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedOnce = true
        granted = context.hasBeaconPermissions()
    }
    val enableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        bluetoothOn = context.bluetoothAdapter()?.isEnabled == true
    }

    // Re-check when returning from Settings or the system Bluetooth dialog.
    LifecycleResumeEffect(Unit) {
        granted = context.hasBeaconPermissions()
        bluetoothOn = context.bluetoothAdapter()?.isEnabled == true
        onPauseOrDispose { }
    }

    when {
        !supported -> GateCard(
            title = "Bluetooth not available",
            body = "This phone doesn't support Bluetooth Low Energy, so it can't send or receive Beacons.",
        )
        !granted -> GateCard(
            title = "Allow Nearby devices",
            body = explanation + if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                " On this Android version Bluetooth scanning also needs location access and location turned on."
            } else {
                ""
            },
            action = "Allow",
            onAction = { permissionLauncher.launch(beaconPermissions) },
            secondaryAction = if (askedOnce) "Open app settings" else null,
            onSecondaryAction = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
        )
        !bluetoothOn -> GateCard(
            title = "Turn on Bluetooth",
            body = "Beacons travel phone to phone over Bluetooth. No internet needed.",
            action = "Turn on",
            onAction = { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
        )
        else -> content()
    }
}

@Composable
internal fun GateCard(
    title: String,
    body: String,
    action: String? = null,
    onAction: () -> Unit = {},
    secondaryAction: String? = null,
    onSecondaryAction: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MutedText)
        if (action != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = BeaconTeal, contentColor = Ground),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(action)
            }
        }
        if (secondaryAction != null) {
            TextButton(onClick = onSecondaryAction, modifier = Modifier.fillMaxWidth()) {
                Text(secondaryAction, color = BeaconTeal)
            }
        }
    }
}
