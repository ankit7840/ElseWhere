package com.example.elsewhere.ui.echo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.ui.components.EchoCard
import com.example.elsewhere.ui.components.EmptyState
import com.example.elsewhere.ui.components.ReportDialog
import com.example.elsewhere.ui.theme.Ground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotEchoesScreen(
    onBack: () -> Unit,
    viewModel: SpotEchoesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var reportingId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = Ground,
        topBar = {
            TopAppBar(
                title = { Text(state.spotName ?: "Unlocked here") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ground),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.echoes.isEmpty()) {
                item { EmptyState("Nothing to read here", "These Echoes were removed or are still sealed.") }
            }
            items(state.echoes, key = { it.id }) { echo ->
                EchoCard(
                    echo = echo,
                    onResonate = { viewModel.toggleResonate(echo.id) },
                    onSave = { viewModel.toggleSave(echo.id) },
                    onReport = { reportingId = echo.id },
                )
            }
        }
    }

    reportingId?.let { id ->
        ReportDialog(
            onConfirm = {
                viewModel.report(id)
                reportingId = null
            },
            onDismiss = { reportingId = null },
        )
    }
}
