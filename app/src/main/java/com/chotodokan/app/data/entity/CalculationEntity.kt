package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One finished calculator result (হিসাব). The only table the user may clear. */
@Entity(
    tableName = "calculations",
    indices = [Index("created_at")],
)
data class CalculationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** For example "12 × 35", ASCII digits. */
    val expression: String,
    /** For example "420", ASCII digits. */
    @ColumnInfo(name = "result_text") val resultText: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
