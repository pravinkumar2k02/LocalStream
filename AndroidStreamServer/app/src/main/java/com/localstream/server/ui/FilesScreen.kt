package com.localstream.server.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
    var query by rememberSaveable { mutableStateOf("") }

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
                    itemsIndexed(matches, key = { _, file -> file.id }) { index, file ->
                        FileRow(file, index, matches.size)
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
}

@Composable
private fun FileRow(file: MediaFile, index: Int, count: Int) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = {},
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
