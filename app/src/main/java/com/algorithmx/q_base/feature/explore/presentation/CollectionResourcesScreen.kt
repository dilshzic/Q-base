package com.algorithmx.q_base.feature.explore.presentation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.algorithmx.q_base.data.collections.CollectionResource
import com.algorithmx.q_base.data.collections.ResourceType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionResourcesScreen(
    collectionId: String,
    folderId: String?,
    isUserGroupAdmin: Boolean = false,
    onBack: () -> Unit,
    onNavigateToFolder: (String) -> Unit,
    onNavigateToPdfViewer: (String, String) -> Unit,
    viewModel: CollectionResourcesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val resources by viewModel.resources.collectAsState()
    val currentFolder by viewModel.currentFolder.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val isLinked by viewModel.isLinked.collectAsState()

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var resourceToMove by remember { mutableStateOf<CollectionResource?>(null) }
    
    var showLinkDialog by remember { mutableStateOf(false) }
    var userHint by remember { mutableStateOf("") }

    val workName = "Linker_${collectionId}"
    val workInfos by remember(collectionId) {
        androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName)
    }.collectAsState(initial = emptyList())
    
    val isLinkerRunning = workInfos.any { it.state == androidx.work.WorkInfo.State.RUNNING || it.state == androidx.work.WorkInfo.State.ENQUEUED }
    val isLinkerComplete = workInfos.any { it.state == androidx.work.WorkInfo.State.SUCCEEDED } && !isLinkerRunning
    val linkerProgressMsg = workInfos.find { it.state == androidx.work.WorkInfo.State.RUNNING }?.progress?.getString("progress_msg")

    val validResources = remember(resources) {
        resources.filter { resource ->
            if (resource.type == ResourceType.FOLDER) true
            else {
                val uriStr = resource.uri
                if (uriStr.isNullOrBlank()) false
                else {
                    try {
                        val uri = android.net.Uri.parse(uriStr)
                        if (uri.scheme == "content") {
                            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                                cursor.moveToFirst()
                            } ?: false
                        } else {
                            java.io.File(uri.path ?: "").exists()
                        }
                    } catch (e: Exception) {
                        false
                    }
                }
            }
        }
    }

    // Automatically remove invalid files from DB
    LaunchedEffect(resources) {
        val invalidResources = resources - validResources.toSet()
        invalidResources.forEach { viewModel.deleteResource(it) }
    }

    LaunchedEffect(collectionId, folderId) {
        viewModel.loadResources(collectionId, folderId)
    }

    // Launchers for SAF
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            // Persist permissions
            context.contentResolver.takePersistableUriPermission(
                it,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            val name = getFileName(context, it)
            viewModel.addPdfResource(context, collectionId, folderId, name, it.toString())
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(
                it,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            
            viewModel.addExternalFolder(context, collectionId, folderId, it)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(currentFolder?.name ?: "Resources", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isUserGroupAdmin) {
                        TextButton(
                            onClick = { if (!isLinkerRunning) showLinkDialog = true },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = if (isLinked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            if (isLinkerRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(linkerProgressMsg ?: "Linking...")
                            } else if (isLinked) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Re-link")
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Link Sets")
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { showAddMenu = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Resource")
                }
                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Create Folder") },
                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                        onClick = {
                            showAddMenu = false
                            showCreateFolderDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Link PDF") },
                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                        onClick = {
                            showAddMenu = false
                            pdfPickerLauncher.launch(arrayOf("application/pdf"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Link Folder (External)") },
                        leadingIcon = { Icon(Icons.Rounded.FolderShared, contentDescription = null) },
                        onClick = {
                            showAddMenu = false
                            folderPickerLauncher.launch(null)
                        }
                    )
                }
            }
        }
    ) { padding ->
        if (validResources.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No resources found", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                items(validResources, key = { it.id }) { resource ->
                    ResourceItemRow(
                        resource = resource,
                        onClick = {
                            if (resource.type == ResourceType.FOLDER) {
                                onNavigateToFolder(resource.id)
                            } else {
                                val safeUri = resource.uri ?: ""
                                onNavigateToPdfViewer(safeUri, resource.name)
                            }
                        },
                        onDelete = { viewModel.deleteResource(resource) },
                        onMove = { resourceToMove = resource }
                    )
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (folderName.isNotBlank()) {
                        viewModel.createFolder(collectionId, folderId, folderName)
                        showCreateFolderDialog = false
                    }
                }) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (resourceToMove != null) {
        AlertDialog(
            onDismissRequest = { resourceToMove = null },
            title = { Text("Move Resource") },
            text = {
                LazyColumn {
                    item {
                        ListItem(
                            headlineContent = { Text("Collection Root") },
                            modifier = Modifier.clickable {
                                viewModel.moveResource(resourceToMove!!, collectionId, null)
                                resourceToMove = null
                            }
                        )
                    }
                    items(folders.filter { it.id != resourceToMove?.id }, key = { it.id }) { folder ->
                        ListItem(
                            headlineContent = { Text(folder.name) },
                            leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.clickable {
                                viewModel.moveResource(resourceToMove!!, collectionId, folder.id)
                                resourceToMove = null
                            }
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { resourceToMove = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title = { Text("Link Resources to Sets") },
            text = {
                Column {
                    Text("This will run a background AI process to map resources to subcollections/sets.")
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = userHint,
                        onValueChange = { userHint = it },
                        label = { Text("Ideas / Hints (Optional)") },
                        placeholder = { Text("e.g., Look for cardiology guidelines") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLinkDialog = false
                        val request = androidx.work.OneTimeWorkRequestBuilder<com.algorithmx.q_base.feature.explore.workers.CollectionResourceLinkerWorker>()
                            .setInputData(androidx.work.workDataOf(
                                com.algorithmx.q_base.feature.explore.workers.CollectionResourceLinkerWorker.KEY_COLLECTION_ID to collectionId,
                                "user_hint" to userHint
                            ))
                            .build()
                        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                            workName,
                            androidx.work.ExistingWorkPolicy.REPLACE,
                            request
                        )
                    }
                ) {
                    Text("Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun ResourceItemRow(
    resource: CollectionResource,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ListItem(
        headlineContent = { Text(resource.name, fontWeight = FontWeight.SemiBold) },
        leadingContent = {
            Icon(
                imageVector = if (resource.type == ResourceType.FOLDER) Icons.Rounded.Folder else Icons.Rounded.PictureAsPdf,
                contentDescription = null,
                tint = if (resource.type == ResourceType.FOLDER) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        },
        trailingContent = {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Move") },
                    leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onMove()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        expanded = false
                        onDelete()
                    }
                )
            }
        },
        modifier = Modifier.clickable(onClick = onClick)
    )
}

fun getFileName(context: Context, uri: Uri): String {
    var result: String? = null
    if (uri.scheme == "content") {
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) {
                        result = cursor.getString(index)
                    }
                }
            }
        } catch (e: Exception) {
            // Ignore and fallback
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result ?: "Imported Resource"
}
