package com.example.elsewhere.ui.footprint

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.elsewhere.ui.components.DeleteEchoDialog
import com.example.elsewhere.ui.components.EchoCard
import com.example.elsewhere.ui.components.EmptyState
import com.example.elsewhere.ui.components.MissionHeader
import com.example.elsewhere.ui.theme.EchoAmber
import com.example.elsewhere.ui.theme.Ground
import com.example.elsewhere.ui.theme.MutedText

private val tabs = listOf("Left by you", "Unlocked")

/** The user's private record of Echoes they left and Echoes they unlocked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FootprintScreen(
    modifier: Modifier = Modifier,
    viewModel: FootprintViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var deletingId by remember { mutableStateOf<String?>(null) }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            MissionHeader(
                title = "Footprint",
                subtitle = "PERSONAL SIGNAL LOG",
                accent = EchoAmber,
            )
        }
        SecondaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = Ground,
            contentColor = EchoAmber,
            modifier = Modifier.padding(top = 8.dp),
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title) },
                    unselectedContentColor = MutedText,
                )
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectedTab == 0) {
                if (state.left.isEmpty()) {
                    item { EmptyState("No Echoes yet", "Leave one from Create and it will show up here.") }
                }
                items(state.left, key = { it.id }) { echo ->
                    EchoCard(echo = echo, onDelete = { deletingId = echo.id })
                }
            } else {
                if (state.unlocked.isEmpty()) {
                    item { EmptyState("Nothing unlocked yet", "Walk to a glowing pin on the Map to read what's there.") }
                }
                items(state.unlocked, key = { it.id }) { echo ->
                    EchoCard(
                        echo = echo,
                        onResonate = { viewModel.toggleResonate(echo.id) },
                        onSave = { viewModel.toggleSave(echo.id) },
                    )
                }
            }
        }
    }

    deletingId?.let { id ->
        DeleteEchoDialog(
            onConfirm = {
                viewModel.delete(id)
                deletingId = null
            },
            onDismiss = { deletingId = null },
        )
    }
}
