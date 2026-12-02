package com.localstream.server.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.localstream.server.model.DeviceSession
import com.localstream.server.service.ServerStatus
import kotlinx.coroutines.delay

@Composable
fun ServerScreen(viewModel: StreamingViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val addresses by viewModel.addresses.collectAsStateWithLifecycle()
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showManualEntry by rememberSaveable { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.refreshAddresses()
                delay(5000)
            }
        }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { Toast.makeText(context, viewModel.onQrCodeScanned(it), Toast.LENGTH_LONG).show() }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            ScreenTopBar(
                title = "Local Stream",
                subtitle = if (files.size == 1) "1 file shared" else "${files.size} files shared",
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // A readable width, centred, on tablets and in landscape
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
            ) {
                StatusCard(status, settings.useHttps, settings.port, onToggle = viewModel::toggleServer)

                val running = status as? ServerStatus.Running
                if (running != null) {
                    SectionTitle("Address for your laptop")
                    val scheme = if (running.https) "https" else "http"
                    val urls = if (addresses.isEmpty()) {
                        listOf("Default hotspot address" to "$scheme://192.168.43.1:${running.port}")
                    } else {
                        addresses.map { it.displayName to "$scheme://${it.ipAddress}:${running.port}" }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        urls.forEachIndexed { index, (name, url) ->
                            SegmentedListItem(
                                onClick = { copyToClipboard(context, url, "Address copied") },
                                shapes = ListItemDefaults.segmentedShapes(index, urls.size),
                                colors = cardRowColors(),
                                overlineContent = { Text(name) },
                                trailingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy address") }
                            ) { Text(url, fontFamily = FontFamily.Monospace) }
                        }
                    }
                }

                SectionTitle("Pair a laptop")
                PairButtons(
                    onScan = {
                        scanner.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt("Point the camera at the QR code on the laptop")
                                .setBeepEnabled(true)
                                .setOrientationLocked(false)
                        )
                    },
                    onManual = { showManualEntry = true }
                )

                SectionTitle("Paired laptops (${devices.size})")
                if (devices.isEmpty()) {
                    Text(
                        "Connect the laptop to this phone's hotspot or the same Wi-Fi, choose Pair (QR) in the laptop player, then scan its code here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                } else {
                    DeviceList(devices, onRemove = viewModel::revokeDevice)
                }

                if (settings.pinAuthEnabled) {
                    SectionTitle("PIN")
                    SegmentedListItem(
                        onClick = { copyToClipboard(context, settings.pin, "PIN copied") },
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        colors = cardRowColors(),
                        supportingContent = { Text("Laptops can also connect with this PIN") },
                        trailingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy PIN") }
                    ) { Text(settings.pin, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace) }
                }
            }
        }
    }

    if (showManualEntry) {
        ManualPairDialog(
            onDismiss = { showManualEntry = false },
            onPair = { token, name ->
                if (viewModel.authorizeManualToken(token, name)) {
                    showManualEntry = false
                    Toast.makeText(context, "Laptop paired", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Paste the whole token from the laptop", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
private fun StatusCard(status: ServerStatus, useHttps: Boolean, port: Int, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val running = status as? ServerStatus.Running
    val failed = status as? ServerStatus.Failed
    val starting = status == ServerStatus.Starting

    val compact = isShortWindow()
    val badgeSize = if (compact) 56.dp else 88.dp
    val badge: @Composable () -> Unit = {
        if (starting) {
            LoadingIndicator(modifier = Modifier.size(badgeSize))
        } else {
            ShapeBadge(
                icon = if (failed != null) Icons.Rounded.Warning else Icons.Rounded.WifiTethering,
                shape = (if (running != null) MaterialShapes.Cookie12Sided else MaterialShapes.Circle).toShape(),
                container = when {
                    running != null -> colors.primary
                    failed != null -> colors.errorContainer
                    else -> colors.surfaceContainerHighest
                },
                content = when {
                    running != null -> colors.onPrimary
                    failed != null -> colors.onErrorContainer
                    else -> colors.onSurfaceVariant
                },
                size = badgeSize
            )
        }
    }
    val headline = when {
        running != null -> "Server is on"
        starting -> "Starting…"
        failed != null -> "Server could not start"
        else -> "Server is off"
    }
    val detail = when {
        failed != null -> failed.message
        running != null -> "${if (running.https) "HTTPS (encrypted)" else "HTTP (not encrypted)"} · port ${running.port}"
        else -> "${if (useHttps) "HTTPS (encrypted)" else "HTTP (not encrypted)"} · port $port"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (running != null) colors.primaryContainer else colors.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 16.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (compact) {
                // Beside each other, so the button stays on screen
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    badge()
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(headline, style = MaterialTheme.typography.titleLarge)
                        Text(detail, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(12.dp))
            } else {
                badge()
                Spacer(Modifier.height(16.dp))
                Text(headline, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(detail, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
            }
            Button(
                onClick = onToggle,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 32.dp, vertical = if (compact) 12.dp else 16.dp),
                colors = if (running != null || starting) {
                    ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(if (running != null || starting) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (running != null || starting) "Stop server" else "Start server",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PairButtons(onScan: () -> Unit, onManual: () -> Unit) {
    // The second button wraps onto its own line when both will not fit
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Button(onClick = onScan, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Scan QR code", maxLines = 1, softWrap = false)
        }
        OutlinedButton(onClick = onManual, shapes = ButtonDefaults.shapes()) {
            Text("Enter token", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun DeviceList(devices: List<DeviceSession>, onRemove: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        devices.forEachIndexed { index, device ->
            SegmentedListItem(
                onClick = {},
                shapes = ListItemDefaults.segmentedShapes(index, devices.size),
                colors = cardRowColors(),
                leadingContent = {
                    ShapeBadge(
                        Icons.Rounded.Laptop,
                        MaterialShapes.Square.toShape(),
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer,
                        size = 40.dp
                    )
                },
                supportingContent = {
                    Text(
                        if (device.ipAddress.isNotBlank()) device.ipAddress else "Not connected yet",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onRemove(device.token) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove ${device.clientName}")
                    }
                }
            ) { Text(device.clientName, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun ManualPairDialog(onDismiss: () -> Unit, onPair: (token: String, name: String) -> Unit) {
    var token by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter the laptop's token") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Paste the session token shown under the QR code on the laptop.")
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Session token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPair(token, name) }) { Text("Pair") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
