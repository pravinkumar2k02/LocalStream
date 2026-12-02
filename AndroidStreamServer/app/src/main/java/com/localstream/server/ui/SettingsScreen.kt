package com.localstream.server.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localstream.server.BuildConfig
import com.localstream.server.data.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: StreamingViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            ScreenTopBar(title = "Settings", scrollBehavior = scrollBehavior)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                SectionTitle("Security")
                SwitchRow(
                    index = 0, count = 3,
                    title = "HTTPS encryption",
                    description = if (settings.useHttps) "Port 8443, encrypted" else "Port 8080, not encrypted",
                    checked = settings.useHttps,
                    onChange = viewModel::setUseHttps
                )
                SwitchRow(
                    index = 1, count = 3,
                    title = "Allow a 4-digit PIN",
                    description = if (settings.pinAuthEnabled) "PIN and QR pairing both work" else "QR pairing only",
                    checked = settings.pinAuthEnabled,
                    onChange = { on -> viewModel.update { it.copy(pinAuthEnabled = on) } }
                )
                SegmentedListItem(
                    onClick = { copyToClipboard(context, settings.pin, "PIN copied") },
                    shapes = ListItemDefaults.segmentedShapes(2, 3),
                    colors = cardRowColors(),
                    supportingContent = { Text("PIN") },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { copyToClipboard(context, settings.pin, "PIN copied") }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy PIN")
                            }
                            IconButton(onClick = viewModel::regeneratePin) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "New PIN")
                            }
                        }
                    }
                ) { Text(settings.pin, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace) }

                SectionTitle("Limits")
                StepperRow(
                    index = 0, count = 2,
                    title = "Requests per second",
                    value = settings.requestsPerSecond.toString(),
                    onLess = { viewModel.update { it.copy(requestsPerSecond = (it.requestsPerSecond - 5).coerceIn(5, 200)) } },
                    onMore = { viewModel.update { it.copy(requestsPerSecond = (it.requestsPerSecond + 5).coerceIn(5, 200)) } }
                )
                StepperRow(
                    index = 1, count = 2,
                    title = "Wrong tries before a 60 s ban",
                    value = settings.maxFailedAttempts.toString(),
                    onLess = { viewModel.update { it.copy(maxFailedAttempts = (it.maxFailedAttempts - 1).coerceIn(3, 20)) } },
                    onMore = { viewModel.update { it.copy(maxFailedAttempts = (it.maxFailedAttempts + 1).coerceIn(3, 20)) } }
                )

                SectionTitle("Appearance")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        ToggleButton(
                            checked = settings.themeMode == mode,
                            onCheckedChange = { viewModel.update { it.copy(themeMode = mode) } }
                        ) {
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "System"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                }
                            )
                        }
                    }
                }

                SectionTitle("Recent activity")
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (logs.isEmpty()) {
                            Text("Nothing yet", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            logs.takeLast(15).reversed().forEach {
                                Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }

                SectionTitle("About")
                Text(
                    "Local Stream Server ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    index: Int,
    count: Int,
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    // A plain row with a switch: the checkable row style fills every switched-on row with colour
    SegmentedListItem(
        onClick = { onChange(!checked) },
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = cardRowColors(),
        supportingContent = { Text(description) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) }
    ) { Text(title) }
}

/** A number with minus and plus buttons, on its own line so nothing gets squeezed. */
@Composable
private fun StepperRow(index: Int, count: Int, title: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
    SegmentedListItem(
        onClick = {},
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = cardRowColors(),
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                FilledTonalIconButton(onClick = onLess, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Less")
                }
                Text(
                    value,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                FilledTonalIconButton(onClick = onMore, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, contentDescription = "More")
                }
            }
        }
    ) { Text(title) }
}
