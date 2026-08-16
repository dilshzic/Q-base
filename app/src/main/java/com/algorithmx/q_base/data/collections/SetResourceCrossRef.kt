package com.algorithmx.q_base.data.collections

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(
    tableName = "SetResourceCrossRef",
    primaryKeys = ["set_id", "resource_id"]
)
data class SetResourceCrossRef(
    @ColumnInfo(name = "set_id") val setId: String,
    @ColumnInfo(name = "resource_id") val resourceId: String,
    @ColumnInfo(name = "linked_sections") val linkedSections: String? = null,
    @ColumnInfo(name = "order_index") val orderIndex: Int = 0
)
