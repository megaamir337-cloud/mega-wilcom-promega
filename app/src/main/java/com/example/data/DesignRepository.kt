package com.example.data

import com.example.model.DesignDocument
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

class DesignRepository(private val dao: DesignDao) {

    val savedDesigns: Flow<List<DesignEntity>> = dao.observeAllDesigns()
        .catch { emit(emptyList()) }

    suspend fun saveDesign(doc: DesignDocument) {
        val b = doc.bounds
        val entity = DesignEntity(
            id = doc.id,
            name = doc.name,
            hoopId = doc.hoopId,
            totalStitches = doc.totalStitches,
            colorStops = doc.colorStops,
            widthMm = b.width,
            heightMm = b.height,
            payloadJson = DesignSerializer.toJson(doc),
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(entity)
    }

    suspend fun loadDesign(id: String): DesignDocument? {
        val entity = runCatching { dao.getById(id) }.getOrNull() ?: return null
        return runCatching { DesignSerializer.fromJson(entity.payloadJson) }.getOrNull()
    }

    suspend fun deleteDesign(id: String) {
        dao.deleteById(id)
    }
}
