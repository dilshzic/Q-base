package com.algorithmx.q_base.data.collections

import androidx.room.ColumnInfo
import androidx.room.Entity
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "QuestionResourceCrossRef",
    primaryKeys = ["question_id", "resource_id"]
)
data class QuestionResourceCrossRef(
    @ColumnInfo(name = "question_id")
    val questionId: String,
    
    @ColumnInfo(name = "resource_id")
    val resourceId: String,

    @ColumnInfo(name = "linked_sections")
    val linkedSections: String? = null,

    @ColumnInfo(name = "order_index")
    val orderIndex: Int = 0
)
