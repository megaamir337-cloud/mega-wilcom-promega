package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "designs")
data class DesignEntity(
    @PrimaryKey val id: String,
    val name: String,
    val hoopId: String,
    val totalStitches: Int,
    val colorStops: Int,
    val widthMm: Float,
    val heightMm: Float,
    val payloadJson: String,
    val updatedAt: Long
)
