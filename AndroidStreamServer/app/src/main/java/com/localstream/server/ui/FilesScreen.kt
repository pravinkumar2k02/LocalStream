package com.localstream.server.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.localstream.server.service.ServerStatus
import com.localstream.server.util.StreamLink
import com.localstream.server.util.StreamLinks
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.localstream.server.model.MediaFile

@Composable
fun FilesScreen(viewModel: StreamingViewModel) {
    val files by viewModel.files.collectAsStateWithLifecycle()
    val folderName by viewModel.folderName.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val addresses by viewModel.addresses.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var linkFileId by rememberSaveable { mutableStateOf<String?>(null) }

    // Pressing and holding a file makes a link for it and switches the server on. The link
    // carries the PIN, so it only works while the PIN is on.
    val onFileLongPress: (MediaFile) -> Unit = { file ->
        if (settings.pinAuthEnabled) {
            viewModel.startServerIfOff()
            linkFileId = file.id
        } else {
            Toast.makeText(context, "Turn on \"Allow a 4-digit PIN\" in Settings to make links", Toast.LENGTH_LONG).show()
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.chooseFolder(uri)
    }
    val matches = remember(files, query) {
        if (query.isBlank()) files else files.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            ScreenTopBar(
                title = "Files",
                subtitle = folderName ?: "No folder chosen",
                actions = {
                    if (folderName != null) {
                        IconButton(onClick = viewModel::rescan) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Scan again")
                        }
                        IconButton(onClick = { folderPicker.launch(null) }) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Change folder")
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        when {
            folderName == null -> EmptyState(
                icon = Icons.Rounded.CreateNewFolder,
                title = "Choose a folder",
                message = "Videos and music in it, and in its subfolders, can be played on your laptop.",
                actionLabel = "Choose folder",
                onAction = { folderPicker.launch(null) },
                modifier = Modifier.padding(padding)
            )

            scanning -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) { ContainedLoadingIndicator() }

            files.isEmpty() -> EmptyState(
                icon = Icons.Rounded.FolderOpen,
                title = "This folder is empty",
                message = "Choose another folder, or add files to this one and scan again.",
                actionLabel = "Change folder",
                onAction = { folderPicker.launch(null) },
                modifier = Modifier.padding(padding)
            )

            else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                ) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search ${files.size} files") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.extraLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        )
                    }
                    if (settings.pinAuthEnabled) {
                        item(key = "hint") {
                            Text(
                                "Press and hold a file to make a link you can share",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                            )
                        }
                    }
                    itemsIndexed(matches, key = { _, file -> file.id }) { index, file ->
                        FileRow(file, index, matches.size, onLongPress = { onFileLongPress(file) })
                    }
                    if (matches.isEmpty()) {
                        item(key = "none") {
                            Column(modifier = Modifier.padding(16.dp)) { Text("No file names match \"$query\"") }
                        }
                    }
                }
            }
        }
    }

    files.firstOrNull { it.id == linkFileId }?.let { file ->
        val running = status as? ServerStatus.Running
        val links = StreamLinks.forFile(file, settings, running?.port ?: settings.port, addresses)
        if (links.isEmpty()) {
            // The PIN was switched off while this was open
            linkFileId = null
        } else {
            StreamLinkDialog(file, links, status, onDismiss = { linkFileId = null })
        }
    }
}

@Composable
private fun StreamLinkDialog(file: MediaFile, links: List<StreamLink>, status: ServerStatus, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    when (status) {
                        is ServerStatus.Running -> "The server is on. Open this link on a laptop or phone on the same Wi-Fi or hotspot."
                        ServerStatus.Starting -> "Starting the server. The link works in a moment."
                        is ServerStatus.Failed -> "The server could not start: ${status.message}"
                        ServerStatus.Stopped -> "The server is off. Start it on the Server tab for the link to work."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                links.forEach { link ->
                    Column(modifier = Modifier.clickable { copyToClipboard(context, link.url, "Link copied") }) {
                        Text(link.label, style = MaterialTheme.typography.labelMedium)
                        Text(link.url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(
                    "Anyone with the link can play this file while the PIN is on. A new PIN in Settings stops old links.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { shareLink(context, file.name, links.first().url) }) { Text("Share") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { copyToClipboard(context, links.first().url, "Link copied") }) { Text("Copy") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

private fun shareLink(context: Context, fileName: String, url: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, fileName)
        .putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, "Share link"))
}

@Composable
private fun FileRow(file: MediaFile, index: Int, count: Int, onLongPress: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = {},
        onLongClick = onLongPress,
        onLongClickLabel = "Make a link to share",
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = cardRowColors(),
        leadingContent = {
            ShapeBadge(
                icon = when {
                    file.isVideo() -> Icons.Rounded.Movie
                    file.isAudio() -> Icons.Rounded.MusicNote
                    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                },
                shape = when {
                    file.isVideo() -> MaterialShapes.Cookie6Sided
                    file.isAudio() -> MaterialShapes.Circle
                    else -> MaterialShapes.Square
                }.toShape(),
                container = if (file.isVideo()) colors.primaryContainer else colors.secondaryContainer,
                content = if (file.isVideo()) colors.onPrimaryContainer else colors.onSecondaryContainer,
                size = 40.dp
            )
        },
        supportingContent = {
            Text("${file.getFormattedSize()} · ${file.mimeType}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    ) { Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
