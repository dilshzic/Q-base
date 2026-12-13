package com.algorithmx.q_base.data.collections

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "Question_Set_Guides",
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
data class QuestionSetGuide(
    @PrimaryKey
    @ColumnInfo(name = "guide_id")
    val guideId: String, // UUID
    
    @ColumnInfo(name = "set_id")
    val setId: String,
    
    @ColumnInfo(name = "guide_content")
    val guideContent: String,
    
    @ColumnInfo(name = "generated_timestamp")
    val generatedTimestamp: Long = System.currentTimeMillis()
)
