package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class PdfHistoryRepository(private val dao: ConvertedPdfDao) {

    val allConvertedPdfs: Flow<List<ConvertedPdfEntity>> = dao.getAll()

    suspend fun insert(entity: ConvertedPdfEntity): Long = dao.insert(entity)

    suspend fun getById(id: Long): ConvertedPdfEntity? = dao.getById(id)

    suspend fun rename(id: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isNotEmpty()) {
            dao.rename(id, trimmed)
        }
    }

    suspend fun delete(entity: ConvertedPdfEntity) {
        dao.deleteById(entity.id)
        withContext(Dispatchers.IO) {
            runCatching { File(entity.filePath).delete() }
            entity.thumbnailPath?.let { path -> runCatching { File(path).delete() } }
        }
    }
}
