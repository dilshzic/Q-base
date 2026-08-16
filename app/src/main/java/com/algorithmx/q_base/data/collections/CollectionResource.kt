package com.algorithmx.q_base.data.collections

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Embedded
import kotlinx.serialization.Serializable

@Serializable
enum class ResourceType {
    FOLDER,
    PDF
}

@Serializable
@Entity(tableName = "CollectionResources")
data class CollectionResource(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "collection_id")
    val collectionId: String,

    @ColumnInfo(name = "parent_folder_id")
    val parentFolderId: String? = null,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "type")
    val type: ResourceType,

    @ColumnInfo(name = "uri")
    val uri: String? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "toc")
    val toc: String? = null
)

data class ResourceWithSections(
    @Embedded val resource: CollectionResource,
    @ColumnInfo(name = "linked_sections") val linkedSections: String? = null,
    @ColumnInfo(name = "source_level") val sourceLevel: String? = null
)

@Serializable
data class LinkedSectionResponse(
    val title: String = "",
    val pageIndex: Int = 0
)

data class MergedResourceWithSections(
    val resource: CollectionResource,
    val parsedSections: List<LinkedSectionResponse>,
    val sourceLevels: List<String>,
    val primaryLevel: String
)

fun List<ResourceWithSections>.mergeHierarchicalResources(): List<MergedResourceWithSections> {
    val mergedMap = mutableMapOf<String, MergedResourceWithSections>()
    for (item in this) {
        val id = item.resource.id
        val existing = mergedMap[id]
        
        val newSections = if (item.linkedSections.isNullOrBlank()) {
            emptyList()
        } else {
            try {
                kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<List<LinkedSectionResponse>>(item.linkedSections)
            } catch (e: Exception) {
                emptyList()
            }
        }
        
        val level = item.sourceLevel ?: "UNKNOWN"

        if (existing != null) {
            val combinedSections = (existing.parsedSections + newSections).distinctBy { it.title }
            val combinedLevels = (existing.sourceLevels + level).distinct()
            
            // Keep the most specific level as primary (QUESTION > SET > COLLECTION)
            val primaryLevel = when {
                combinedLevels.contains("QUESTION") -> "QUESTION"
                combinedLevels.contains("SET") -> "SET"
                else -> "COLLECTION"
            }

            mergedMap[id] = existing.copy(
                parsedSections = combinedSections,
                sourceLevels = combinedLevels,
                primaryLevel = primaryLevel
            )
        } else {
            mergedMap[id] = MergedResourceWithSections(
                resource = item.resource,
                parsedSections = newSections,
                sourceLevels = listOf(level),
                primaryLevel = level
            )
        }
    }
    
    // Sort: QUESTION first, then SET, then COLLECTION
    return mergedMap.values.sortedBy { 
        when (it.primaryLevel) {
            "QUESTION" -> 0
            "SET" -> 1
            "COLLECTION" -> 2
            else -> 3
        }
    }
}

@Serializable
data class LinkedResourceResponse(
    val resourceId: String = "",
    val sections: List<LinkedSectionResponse> = emptyList()
)

@Serializable
data class TocNode(
    val title: String,
    val pageIndex: Int,
    val children: List<TocNode>? = null
)

fun flattenToc(nodes: List<TocNode>, prefix: String = "", depth: Int = 0, maxSize: Int = 2000): List<String> {
    val result = mutableListOf<String>()
    for (node in nodes) {
        if (result.size >= maxSize) break
        val currentTitle = if (prefix.isEmpty()) node.title else "$prefix > ${node.title}"
        result.add("$currentTitle (Page ${node.pageIndex})")
        if (!node.children.isNullOrEmpty() && depth < 5) { // limits to 6 levels deep
            val childrenFlat = flattenToc(node.children, currentTitle, depth + 1, maxSize - result.size)
            result.addAll(childrenFlat)
        }
    }
    return result
}
