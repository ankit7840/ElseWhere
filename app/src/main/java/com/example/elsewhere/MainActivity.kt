package com.example.elsewhere

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.background.BeaconNotifications
import com.example.elsewhere.ui.navigation.ElsewhereNavHost
import com.example.elsewhere.ui.theme.ElsewhereTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** A screen a notification asked to open, until the nav host has opened it. */
    private val openRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, so keep system bar icons light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeOpenRequest(intent)
        setContent {
            val request by openRequest.collectAsStateWithLifecycle()
            ElsewhereTheme {
                ElsewhereNavHost(openRequest = request, onOpened = { openRequest.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeOpenRequest(intent)
    }

    private fun takeOpenRequest(intent: Intent?) {
        intent?.getStringExtra(BeaconNotifications.EXTRA_OPEN)?.let { openRequest.value = it }
    }
}
