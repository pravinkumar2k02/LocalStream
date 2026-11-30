package com.localstream.server

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.localstream.server.model.DeviceSession
import com.localstream.server.model.MediaFile
import com.localstream.server.ui.LabelWithControl
import com.localstream.server.ui.StatusTag
import com.localstream.server.ui.StreamingViewModel
import com.localstream.server.ui.theme.LocalStreamServerTheme

private val MAX_CONTENT_WIDTH = 720.dp

class MainActivity : ComponentActivity() {

    private val viewModel: StreamingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Picks light or dark system bar icons to match the theme, so they stay visible
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Request notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        setContent {
            LocalStreamServerTheme {
                MainScreen(viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MainScreen(viewModel: StreamingViewModel) {
    val context = LocalContext.current
    val isRunning by viewModel.isRunning.collectAsState()
    val isHttps by viewModel.isHttps.collectAsState()
    val useHttps by viewModel.useHttps.collectAsState()
    val pin by viewModel.currentPin.collectAsState()
    val pinAuthEnabled by viewModel.pinAuthEnabled.collectAsState()
    val port by viewModel.port.collectAsState()
    val rateLimit by viewModel.rateLimit.collectAsState()
    val maxFailedAttempts by viewModel.maxFailedAttempts.collectAsState()
    val folderName by viewModel.selectedFolderName.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val files by viewModel.files.collectAsState()
    val networkAddresses by viewModel.networkAddresses.collectAsState()
    val serverLogs by viewModel.serverLogs.collectAsState()
    val authorizedDevices by viewModel.authorizedDevices.collectAsState()

    var showManualTokenDialog by remember { mutableStateOf(false) }
    var manualTokenInput by remember { mutableStateOf("") }
    var manualClientNameInput by remember { mutableStateOf("") }

    // Folder Picker Launcher
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.onFolderSelected(uri)
        }
    }

    // QR Code Camera Scanner Launcher
    val qrScanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            val (success, message) = viewModel.onQrCodeScanned(result.contents)
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        // safeDrawing also keeps content clear of camera cutouts in landscape
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                title = {
                    Row(
                        modifier = Modifier.padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Local Stream Server",
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isRunning) Color(0xFF00E676) else Color(0xFF757575))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isRunning) (if (isHttps) "HTTPS" else "HTTP") else "STOPPED",
                                color = if (isRunning) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
        // On tablets and in landscape, keep the cards a readable width and centred. Using
        // padding (not a narrower list) lets a swipe anywhere on screen still scroll.
        val sidePadding = maxOf(16.dp, (maxWidth - MAX_CONTENT_WIDTH) / 2)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = sidePadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { Spacer(modifier = Modifier.height(2.dp)) }

            // 1. Connection Instructions Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Fast Pairing & Connection Guide", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "1. Connect laptop to this phone's Hotspot (or same Wi-Fi).\n" +
                            "2. Start Server below, then click '📷 Scan Laptop QR Code' to authorize your laptop in 1 second without typing.\n" +
                            "3. Multiple laptops can be paired simultaneously without disconnecting existing ones.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Server Control Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isRunning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        LabelWithControl(
                            stackBelow = 360.dp,
                            label = {
                                Column {
                                    Text(
                                        text = if (isRunning) (if (isHttps) "🔒 HTTPS Encrypted Server" else "⚡ HTTP Server Active") else "Server Idle",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp
                                    )
                                    Text(
                                        text = if (isRunning) "Listening on port $port" else "Configure settings and click Start",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            control = { stacked ->
                                Button(
                                    onClick = { viewModel.toggleServer() },
                                    modifier = if (stacked) Modifier.fillMaxWidth() else Modifier,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRunning) Color(0xFFD32F2F) else Color(0xFF00C853)
                                    )
                                ) {
                                    Icon(
                                        if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isRunning) "Stop" else "Start Server")
                                }
                            }
                        )

                        if (isRunning) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(12.dp))

                            Text("Detected Server Addresses:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(6.dp))

                            val scheme = if (isRunning) (if (isHttps) "https" else "http") else (if (useHttps) "https" else "http")
                            if (networkAddresses.isEmpty()) {
                                Text("$scheme://192.168.43.1:$port (Default Hotspot)", fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            } else {
                                networkAddresses.forEach { addr ->
                                    val fullUrl = "$scheme://${addr.ipAddress}:$port"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(addr.displayName, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(fullUrl, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }
                                        IconButton(onClick = {
                                            copyToClipboard(context, fullUrl, "Server URL copied!")
                                        }) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy URL")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. QR Code Camera Authorization & Authorized Devices Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                // Wraps within the card at large font sizes
                                Text("Device Authorization (QR Pairing)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // QR Scan Action Buttons: the second one wraps when both will not fit
                        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val options = ScanOptions().apply {
                                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                        setPrompt("Point camera at the QR code displayed on the laptop")
                                        setCameraId(0)
                                        setBeepEnabled(true)
                                        setBarcodeImageEnabled(false)
                                        setOrientationLocked(false)
                                    }
                                    qrScanLauncher.launch(options)
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan Laptop QR")
                            }

                            OutlinedButton(
                                onClick = { showManualTokenDialog = true }
                            ) {
                                Text("Manual Token")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(10.dp))

                        // Active Authorized Devices List
                        Text(
                            text = "Authorized Live Devices (${authorizedDevices.size}):",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        if (authorizedDevices.isEmpty()) {
                            Text(
                                text = "No devices authorized yet. Click 'Scan Laptop QR' above to approve a laptop connection without breaking any other sessions.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            authorizedDevices.forEach { device ->
                                DeviceSessionRow(device = device, onRevoke = { viewModel.revokeDevice(device.token) })
                            }
                        }
                    }
                }
            }

            // 4. Security PIN & Rate Limiting Settings Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Security & Rate Limiting Settings", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // HTTPS Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("End-to-End HTTPS / TLS 1.3", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    StatusTag(
                                        text = if (useHttps) "PORT 8443 (SECURE)" else "PORT 8080 (PLAIN)",
                                        active = useHttps
                                    )
                                }
                                Text(
                                    text = if (isRunning) {
                                        if (useHttps) "🔒 Active: Running with TLS 1.3 / RSA-2048 encryption (Port $port)"
                                        else "⚠️ Active: Running unencrypted HTTP. Tap switch to switch to HTTPS immediately."
                                    } else {
                                        if (useHttps) "Enabled: Server will start in HTTPS mode (Port $port)"
                                        else "Disabled: Server will start in Plain HTTP mode (Port $port)"
                                    },
                                    fontSize = 11.sp,
                                    color = if (useHttps) Color(0xFF00C853) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = useHttps,
                                onCheckedChange = { viewModel.setUseHttps(it) },
                                enabled = true
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(8.dp))

                        // Rate Limit Setting
                        StepperSetting(
                            title = "Request Rate Limit",
                            description = "Max requests per second per IP",
                            value = "$rateLimit req/s",
                            onDecrease = { viewModel.setRateLimit(rateLimit - 5) },
                            onIncrease = { viewModel.setRateLimit(rateLimit + 5) }
                        )

                        // Max Failed Auth Attempts
                        StepperSetting(
                            title = "Brute Force Ban Threshold",
                            description = "Auto-ban IP for 60s after failed attempts",
                            value = "$maxFailedAttempts attempts",
                            onDecrease = { viewModel.setMaxFailedAttempts(maxFailedAttempts - 1) },
                            onIncrease = { viewModel.setMaxFailedAttempts(maxFailedAttempts + 1) }
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(8.dp))

                        // 4-Digit PIN Authentication Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("4-Digit PIN Authentication", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    StatusTag(
                                        text = if (pinAuthEnabled) "PIN ACTIVE" else "PIN OFF (QR ONLY)",
                                        active = pinAuthEnabled
                                    )
                                }
                                Text(
                                    text = if (pinAuthEnabled) {
                                        "Enabled: Devices can connect using PIN $pin. Tap switch to turn OFF."
                                    } else {
                                        "Disabled: 4-digit PIN is blocked. Secure QR pairing only."
                                    },
                                    fontSize = 11.sp,
                                    color = if (pinAuthEnabled) Color(0xFF00C853) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = pinAuthEnabled,
                                onCheckedChange = { viewModel.setPinAuthEnabled(it) }
                            )
                        }

                        // Collapsible PIN code panel visible only when PIN is enabled
                        if (pinAuthEnabled) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Current 4-Digit PIN", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = pin,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 18.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { copyToClipboard(context, pin, "PIN copied to clipboard!") }) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy PIN")
                                    }
                                    IconButton(onClick = { viewModel.regeneratePin() }) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Regenerate PIN")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Folder Selector Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        LabelWithControl(
                            stackBelow = 300.dp,
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Media Folder", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                }
                            },
                            control = { stacked ->
                                Button(
                                    onClick = { folderPickerLauncher.launch(null) },
                                    modifier = if (stacked) Modifier.fillMaxWidth() else Modifier
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (folderName != null) "Change Folder" else "Pick Folder")
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        if (folderName != null) {
                            Text(
                                text = "Selected: $folderName",
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (isScanning) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Scanning files...", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                Text(
                                    text = "${files.size} media file(s) available for streaming",
                                    fontSize = 12.sp,
                                    color = Color(0xFF00C853)
                                )
                            }
                        } else {
                            Text(
                                text = "No folder selected. Tap 'Pick Folder' to choose a directory with video or audio files.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 6. Scanned Files Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Discovered Files (${files.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (folderName != null) {
                        TextButton(onClick = {
                            viewModel.selectedFolderUri.value?.let { viewModel.scanFolder(it) }
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rescan", fontSize = 12.sp)
                        }
                    }
                }
            }

            // 7. Scanned Files Items
            if (files.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (folderName == null) "Select a folder above to discover files" else "No files found in selected folder",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                items(files) { file ->
                    MediaFileRow(file)
                }
            }

            // 8. Recent Server Activity Logs
            if (serverLogs.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Recent Server Activity & Logs", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            serverLogs.takeLast(7).reversed().forEach { logLine ->
                                Text(
                                    text = logLine,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
        }
    }

    // Manual Token Input Dialog
    if (showManualTokenDialog) {
        AlertDialog(
            onDismissRequest = { showManualTokenDialog = false },
            title = { Text("Authorize Device Manually") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Paste the session token displayed on your laptop screen:", fontSize = 12.sp)
                    OutlinedTextField(
                        value = manualTokenInput,
                        onValueChange = { manualTokenInput = it },
                        label = { Text("Session Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualClientNameInput,
                        onValueChange = { manualClientNameInput = it },
                        label = { Text("Device Name (e.g. My Laptop)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (manualTokenInput.isNotBlank()) {
                        viewModel.authorizeManualToken(manualTokenInput, manualClientNameInput)
                        Toast.makeText(context, "Device Authorized!", Toast.LENGTH_SHORT).show()
                        showManualTokenDialog = false
                        manualTokenInput = ""
                        manualClientNameInput = ""
                    }
                }) {
                    Text("Authorize")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualTokenDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/** A setting with minus and plus buttons that drop below the text on narrow screens. */
@Composable
private fun StepperSetting(
    title: String,
    description: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    LabelWithControl(
        stackBelow = 360.dp,
        label = {
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        control = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDecrease) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease")
                }
                Text(
                    value,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
                IconButton(onClick = onIncrease) {
                    Icon(Icons.Default.Add, contentDescription = "Increase")
                }
            }
        }
    )
}

@Composable
fun DeviceSessionRow(device: DeviceSession, onRevoke: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF00E676))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(device.clientName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    text = "Token: ${device.token.take(12)}... ${if (device.ipAddress.isNotBlank()) "| IP: ${device.ipAddress}" else ""}",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onRevoke, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Revoke Device", tint = Color(0xFFD32F2F))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaFileRow(file: MediaFile) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            file.isVideo() -> Color(0xFF1E88E5)
                            file.isAudio() -> Color(0xFF43A047)
                            else -> Color(0xFF757575)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    when {
                        file.isVideo() -> Icons.Default.Movie
                        file.isAudio() -> Icons.Default.MusicNote
                        else -> Icons.AutoMirrored.Filled.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(file.mimeType, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                    }
                    Text(file.getFormattedSize(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("ID: ${file.id}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

fun copyToClipboard(context: Context, text: String, toastMessage: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("LocalStream", text)
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
}
