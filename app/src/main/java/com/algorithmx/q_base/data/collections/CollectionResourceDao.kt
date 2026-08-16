package com.algorithmx.q_base.data.collections

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionResourceDao {

    @Query("SELECT * FROM CollectionResources WHERE collection_id = :collectionId AND (parent_folder_id = :parentFolderId OR (parent_folder_id IS NULL AND :parentFolderId IS NULL)) ORDER BY type ASC, name ASC")
    fun getResources(collectionId: String, parentFolderId: String?): Flow<List<CollectionResource>>

    @Query("SELECT * FROM CollectionResources WHERE collection_id = :collectionId AND type = 'FOLDER' ORDER BY name ASC")
    fun getFoldersForCollection(collectionId: String): Flow<List<CollectionResource>>

    @Query("SELECT * FROM CollectionResources WHERE collection_id = :collectionId")
    suspend fun getResourcesByCollectionIdOnce(collectionId: String): List<CollectionResource>

    @Query("SELECT * FROM CollectionResources WHERE id = :id")
    suspend fun getResourceById(id: String): CollectionResource?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertResource(resource: CollectionResource)

    @Update
    suspend fun updateResource(resource: CollectionResource)

    @Delete
    suspend fun deleteResource(resource: CollectionResource)
    
    @Query("DELETE FROM CollectionResources WHERE collection_id = :collectionId")
    suspend fun deleteResourcesByCollection(collectionId: String)
}
