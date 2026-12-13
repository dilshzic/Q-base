package com.algorithmx.q_base.data.collections

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "Questions",
    indices = [
        Index(value = ["master_category"]),
        Index(value = ["category"]),
        Index(value = ["tags"])
    ]
)
data class Question(
    @PrimaryKey
    @ColumnInfo(name = "question_id")
    val questionId: String,
    
    @ColumnInfo(name = "master_category")
    val collection: String?,
    
    @ColumnInfo(name = "category")
    val category: String?,
    
    @ColumnInfo(name = "tags")
    val tags: String?,
    
    @ColumnInfo(name = "question_type")
    val questionType: String?,
    
    @ColumnInfo(name = "stem")
    val stem: String,

    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean = false,
    
    @ColumnInfo(name = "bookReference")
    val bookReference: String? = null,
    
    @ColumnInfo(name = "similarQuestionIds")
    val similarQuestionIds: String? = null
)