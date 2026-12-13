package com.algorithmx.q_base.data.collections

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "Extracted_Facts",
    foreignKeys = [
        ForeignKey(
            entity = QuestionSet::class,
            parentColumns = ["set_id"],
            childColumns = ["set_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["set_id"])]
)
data class ExtractedFact(
    @PrimaryKey
    @ColumnInfo(name = "fact_id")
    val factId: String, // UUID
    
    @ColumnInfo(name = "set_id")
    val setId: String,
    
    @ColumnInfo(name = "fact_content")
    val factContent: String,
    
    @ColumnInfo(name = "source_references")
    val sourceReferences: String? = null, // e.g. Book chapter or question IDs
    
    @ColumnInfo(name = "extracted_timestamp")
    val extractedTimestamp: Long = System.currentTimeMillis()
)
