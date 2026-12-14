package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import com.example.domain.RecognizedObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ScanRepository(
    private val context: Context,
    private val scanDao: ScanDao
) {
    val allScans: Flow<List<ScanRecord>> = scanDao.getAllScans()

    suspend fun saveScan(
        primary: RecognizedObject,
        allObjects: List<RecognizedObject>,
        sceneCaption: String,
        bitmap: Bitmap?
    ) {
        val thumbnailPath = bitmap?.let { saveThumbnail(it) }
        val additionalNames = allObjects
            .drop(1)
            .joinToString(",") { it.name }

        val record = ScanRecord(
            objectName = primary.name,
            category = primary.category,
            confidence = primary.confidence,
            summary = primary.summary,
            tagsCsv = primary.attributes.joinToString(","),
            sceneCaption = sceneCaption,
            additionalNamesCsv = additionalNames,
            thumbnailPath = thumbnailPath,
            timestampMillis = System.currentTimeMillis()
        )
        scanDao.insertScan(record)
    }

    suspend fun deleteScan(record: ScanRecord) {
        scanDao.deleteScanById(record.id)
        record.thumbnailPath?.let { path ->
            withContext(Dispatchers.IO) {
                runCatching { File(path).delete() }
            }
        }
    }

    suspend fun clearAll() {
        scanDao.clearAll()
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "scans")
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private suspend fun saveThumbnail(bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "scans").apply { mkdirs() }
            val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
            val maxDim = 480f
            val scale = minOf(maxDim / bitmap.width, maxDim / bitmap.height, 1f)
            val thumb = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            FileOutputStream(file).use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (thumb !== bitmap) {
                thumb.recycle()
            }
            file.absolutePath
        }.getOrNull()
    }
}
