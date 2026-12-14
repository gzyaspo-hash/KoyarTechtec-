package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_records")
data class ScanRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val objectName: String,
    val category: String,
    val confidence: Int,
    val summary: String,
    val tagsCsv: String,
    val sceneCaption: String,
    val additionalNamesCsv: String,
    val thumbnailPath: String?,
    val timestampMillis: Long = System.currentTimeMillis()
)
