package com.example.data

import com.example.model.DesignDocument
import kotlinx.coroutines.flow.Flow

class DesignRepository(private val dao: DesignDao) {

    val savedDesigns: Flow<List<DesignEntity>> = dao.observeAllDesigns()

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
        val entity = dao.getById(id) ?: return null
        return DesignSerializer.fromJson(entity.payloadJson)
    }

    suspend fun deleteDesign(id: String) {
        dao.deleteById(id)
    }
}
