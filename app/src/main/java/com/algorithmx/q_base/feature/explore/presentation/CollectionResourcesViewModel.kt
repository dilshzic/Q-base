package com.algorithmx.q_base.feature.explore.presentation

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.algorithmx.q_base.data.collections.CollectionResource
import com.algorithmx.q_base.data.collections.CollectionResourceDao
import com.algorithmx.q_base.data.collections.CollectionDao
import com.algorithmx.q_base.data.collections.StudyCollection
import com.algorithmx.q_base.data.collections.ResourceType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class CollectionResourcesViewModel @Inject constructor(
    private val resourceDao: CollectionResourceDao,
    private val collectionDao: CollectionDao
) : ViewModel() {

    private val _resources = MutableStateFlow<List<CollectionResource>>(emptyList())
    val resources: StateFlow<List<CollectionResource>> = _resources.asStateFlow()

    private val _currentFolder = MutableStateFlow<CollectionResource?>(null)
    val currentFolder: StateFlow<CollectionResource?> = _currentFolder.asStateFlow()

    private val _folders = MutableStateFlow<List<CollectionResource>>(emptyList())
    val folders: StateFlow<List<CollectionResource>> = _folders.asStateFlow()

    private val _isLinked = MutableStateFlow(false)
    val isLinked: StateFlow<Boolean> = _isLinked.asStateFlow()

    private var resourcesJob: kotlinx.coroutines.Job? = null
    private var foldersJob: kotlinx.coroutines.Job? = null
    private var isLinkedJob: kotlinx.coroutines.Job? = null

    fun loadResources(collectionId: String, folderId: String?) {
        viewModelScope.launch {
            if (folderId != null) {
                _currentFolder.value = resourceDao.getResourceById(folderId)
            } else {
                _currentFolder.value = null
            }
        }
        
        resourcesJob?.cancel()
        resourcesJob = viewModelScope.launch {
            resourceDao.getResources(collectionId, folderId).collect { list ->
                _resources.value = list
            }
        }

        foldersJob?.cancel()
        foldersJob = viewModelScope.launch {
            resourceDao.getFoldersForCollection(collectionId).collect { list ->
                _folders.value = list
            }
        }
        
        isLinkedJob?.cancel()
        isLinkedJob = viewModelScope.launch {
            collectionDao.getLinkedResourceCountForCollection(collectionId).collect { count ->
                _isLinked.value = count > 0
            }
        }
    }

    fun createFolder(collectionId: String, folderId: String?, name: String) {
        viewModelScope.launch {
            val folder = CollectionResource(
                id = UUID.randomUUID().toString(),
                collectionId = collectionId,
                parentFolderId = folderId,
                name = name,
                type = ResourceType.FOLDER,
                uri = null
            )
            resourceDao.insertResource(folder)
        }
    }

    fun addPdfResource(context: Context, collectionId: String, folderId: String?, name: String, uri: String) {
        viewModelScope.launch {
            var tocString: String? = null
            try {
                val tocList = com.algorithmx.core.pdf.engine.AlxExtractionEngine(context).extractToc(Uri.parse(uri))
                if (tocList.isNotEmpty()) {
                    tocString = com.google.gson.Gson().toJson(tocList)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            val pdf = CollectionResource(
                id = UUID.randomUUID().toString(),
                collectionId = collectionId,
                parentFolderId = folderId,
                name = name,
                type = ResourceType.PDF,
                uri = uri,
                toc = tocString
            )
            resourceDao.insertResource(pdf)
        }
    }

    fun addExternalFolder(context: Context, collectionId: String, folderId: String?, uri: Uri) {
        viewModelScope.launch {
            val rootDoc = DocumentFile.fromTreeUri(context, uri) ?: return@launch
            val rootName = rootDoc.name ?: "Imported Folder"

            val newFolderId = UUID.randomUUID().toString()
            val folder = CollectionResource(
                id = newFolderId,
                collectionId = collectionId,
                parentFolderId = folderId,
                name = rootName,
                type = ResourceType.FOLDER,
                uri = uri.toString()
            )
            resourceDao.insertResource(folder)

            importFolderContents(context, rootDoc, collectionId, newFolderId)
        }
    }

    private suspend fun importFolderContents(context: Context, parentDoc: DocumentFile, collectionId: String, parentFolderId: String) {
        for (file in parentDoc.listFiles()) {
            if (file.isDirectory) {
                val newFolderId = UUID.randomUUID().toString()
                val folder = CollectionResource(
                    id = newFolderId,
                    collectionId = collectionId,
                    parentFolderId = parentFolderId,
                    name = file.name ?: "Unnamed Folder",
                    type = ResourceType.FOLDER,
                    uri = file.uri.toString()
                )
                resourceDao.insertResource(folder)
                importFolderContents(context, file, collectionId, newFolderId)
            } else if (file.type == "application/pdf" || file.name?.endsWith(".pdf", ignoreCase = true) == true) {
                var tocString: String? = null
                try {
                    val tocList = com.algorithmx.core.pdf.engine.AlxExtractionEngine(context).extractToc(file.uri)
                    if (tocList.isNotEmpty()) {
                        tocString = com.google.gson.Gson().toJson(tocList)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                val pdf = CollectionResource(
                    id = UUID.randomUUID().toString(),
                    collectionId = collectionId,
                    parentFolderId = parentFolderId,
                    name = file.name ?: "Unnamed PDF",
                    type = ResourceType.PDF,
                    uri = file.uri.toString(),
                    toc = tocString
                )
                resourceDao.insertResource(pdf)
            }
        }
    }

    fun deleteResource(resource: CollectionResource) {
        viewModelScope.launch {
            resourceDao.deleteResource(resource)
        }
    }

    fun moveResource(resource: CollectionResource, targetCollectionId: String, targetFolderId: String? = null) {
        viewModelScope.launch {
            val updatedResource = resource.copy(
                collectionId = targetCollectionId,
                parentFolderId = targetFolderId
            )
            resourceDao.updateResource(updatedResource)
        }
    }
}
