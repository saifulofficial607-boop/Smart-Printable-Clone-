package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "converted_pdfs")
data class ConvertedPdfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val filePath: String,
    val thumbnailPath: String?,
    val sourcePageCount: Int,
    val outputSheetCount: Int,
    val layoutLabel: String,
    val cleanModeLabel: String,
    val colorModeLabel: String,
    val fileSizeBytes: Long,
    val paperSavedPercent: Int,
    val inkSavedPercent: Int,
    val createdAt: Long = System.currentTimeMillis()
)
