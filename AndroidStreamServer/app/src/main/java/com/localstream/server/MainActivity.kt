package com.localstream.server

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localstream.server.ui.FilesScreen
import com.localstream.server.ui.ServerScreen
import com.localstream.server.ui.SettingsScreen
import com.localstream.server.ui.StreamingViewModel
import com.localstream.server.ui.theme.LocalStreamServerTheme
import com.localstream.server.ui.theme.isDarkTheme

private enum class Destination(val label: String, val icon: ImageVector) {
    SERVER("Server", Icons.Rounded.WifiTethering),
    FILES("Files", Icons.Rounded.Folder),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: StreamingViewModel by viewModels()

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val dark = isDarkTheme(settings.themeMode)
            // Keeps the status and navigation bar icons readable when the theme is overridden
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark }
                )
                onDispose {}
            }
            LocalStreamServerTheme(settings.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) { AppRoot(viewModel) }
            }
        }
    }

    private companion object {
        // The same translucent bars Android uses behind three-button navigation
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}

@Composable
private fun AppRoot(viewModel: StreamingViewModel) {
    var destination by rememberSaveable { mutableStateOf(Destination.SERVER) }
    BackHandler(enabled = destination != Destination.SERVER) { destination = Destination.SERVER }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // A side rail on tablets and in landscape, a bottom bar on phones held upright
        val useRail = maxWidth >= 600.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                WideNavigationRail(
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
                ) {
                    Destination.entries.forEach { item ->
                        WideNavigationRailItem(
                            selected = destination == item,
                            onClick = { destination = item },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(item.label) },
                            railExpanded = false
                        )
                    }
                }
            }
            Scaffold(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        // The rail already keeps clear of a cutout on that side
                        if (useRail) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                        else Modifier
                    ),
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    if (!useRail) {
                        ShortNavigationBar {
                            Destination.entries.forEach { item ->
                                ShortNavigationBarItem(
                                    selected = destination == item,
                                    onClick = { destination = item },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(item.label) }
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                        // Keeps content clear of a camera cutout in landscape
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                ) {
                    when (destination) {
                        Destination.SERVER -> ServerScreen(viewModel)
                        Destination.FILES -> FilesScreen(viewModel)
                        Destination.SETTINGS -> SettingsScreen(viewModel)
                    }
                }
            }
        }
    }
}
