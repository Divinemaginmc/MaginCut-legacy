package com.absolute.magincut.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** Full timeline state snapshot used for multi-step Undo / Redo. */
data class TimelineSnapshot(
    val project: ProjectEntity,
    val clips: List<ClipEntity>,
    val overlays: List<OverlayLayerEntity>
)

class CutRepository(private val db: CutDatabase) {
    private val dao = db.dao()

    val projectSummaries: Flow<List<ProjectSummaryRow>> = dao.projectSummaries()

    fun observeProject(projectId: String): Flow<ProjectEntity?> = dao.observeProject(projectId)
    fun observeClips(projectId: String): Flow<List<ClipEntity>> = dao.observeClips(projectId)
    fun observeOverlays(projectId: String): Flow<List<OverlayLayerEntity>> = dao.observeOverlays(projectId)

    suspend fun getProject(projectId: String): ProjectEntity? = dao.project(projectId)
    suspend fun getClips(projectId: String): List<ClipEntity> = dao.clips(projectId)
    suspend fun getOverlays(projectId: String): List<OverlayLayerEntity> = dao.overlays(projectId)

    suspend fun captureSnapshot(projectId: String): TimelineSnapshot? {
        val project = dao.project(projectId) ?: return null
        return TimelineSnapshot(project, dao.clips(projectId), dao.overlays(projectId))
    }

    suspend fun restoreSnapshot(snapshot: TimelineSnapshot) {
        db.withTransaction {
            dao.insertProject(snapshot.project.copy(updatedAt = System.currentTimeMillis()))
            dao.deleteClipsForProject(snapshot.project.id)
            dao.deleteOverlaysForProject(snapshot.project.id)
            dao.insertClips(snapshot.clips)
            dao.insertOverlays(snapshot.overlays)
        }
    }

    suspend fun createProject(
        project: ProjectEntity,
        initialIntro: OverlayLayerEntity? = null
    ) {
        db.withTransaction {
            dao.insertProject(project)
            if (initialIntro != null) dao.insertOverlay(initialIntro)
        }
    }

    suspend fun duplicateProject(projectId: String): ProjectEntity? {
        return db.withTransaction {
            val src = dao.project(projectId) ?: return@withTransaction null
            val newProjectId = UUID.randomUUID().toString()
            val copy = src.copy(
                id = newProjectId,
                name = "${src.name} (Copy)",
                updatedAt = System.currentTimeMillis()
            )
            dao.insertProject(copy)
            val clips = dao.clips(projectId).map {
                it.copy(id = UUID.randomUUID().toString(), projectId = newProjectId)
            }
            val overlays = dao.overlays(projectId).map {
                it.copy(id = UUID.randomUUID().toString(), projectId = newProjectId)
            }
            dao.insertClips(clips)
            dao.insertOverlays(overlays)
            copy
        }
    }

    suspend fun updateProject(project: ProjectEntity) {
        dao.updateProject(project.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteProject(projectId: String) {
        dao.deleteProject(projectId)
    }

    suspend fun appendClips(projectId: String, newClips: List<ClipEntity>) {
        if (newClips.isEmpty()) return
        db.withTransaction {
            var pos = dao.maxPosition(projectId) + 1
            val positioned = newClips.map { clip ->
                clip.copy(position = pos++)
            }
            dao.insertClips(positioned)
            dao.touch(projectId, System.currentTimeMillis())
        }
    }

    suspend fun updateClip(clip: ClipEntity) {
        db.withTransaction {
            dao.updateClip(clip)
            dao.touch(clip.projectId, System.currentTimeMillis())
        }
    }

    suspend fun splitClip(
        clipId: String,
        leftOutUs: Long,
        rightId: String
    ) {
        db.withTransaction {
            val clip = dao.clip(clipId) ?: return@withTransaction
            require(leftOutUs > clip.inUs && leftOutUs < clip.outUs) {
                "Move the playhead inside the clip to split."
            }
            dao.shiftAfter(clip.projectId, clip.position)
            dao.updateClip(clip.copy(outUs = leftOutUs))
            dao.insertClip(
                clip.copy(
                    id = rightId,
                    inUs = leftOutUs,
                    outUs = clip.outUs,
                    position = clip.position + 1,
                    transitionIn = "NONE"
                )
            )
            dao.touch(clip.projectId, System.currentTimeMillis())
        }
    }

    suspend fun duplicateClip(clipId: String, newId: String) {
        db.withTransaction {
            val clip = dao.clip(clipId) ?: return@withTransaction
            dao.shiftAfter(clip.projectId, clip.position)
            dao.insertClip(
                clip.copy(
                    id = newId,
                    position = clip.position + 1,
                    transitionIn = "NONE"
                )
            )
            dao.touch(clip.projectId, System.currentTimeMillis())
        }
    }

    suspend fun insertClipAfter(afterClipId: String, newClip: ClipEntity) {
        db.withTransaction {
            val anchor = dao.clip(afterClipId)
            if (anchor == null) {
                val nextPos = dao.maxPosition(newClip.projectId) + 1
                dao.insertClip(newClip.copy(position = nextPos))
            } else {
                dao.shiftAfter(anchor.projectId, anchor.position)
                dao.insertClip(newClip.copy(position = anchor.position + 1))
            }
            dao.touch(newClip.projectId, System.currentTimeMillis())
        }
    }

    suspend fun moveClip(projectId: String, clipId: String, delta: Int) {
        db.withTransaction {
            val list = dao.clips(projectId).toMutableList()
            val idx = list.indexOfFirst { it.id == clipId }
            val targetIdx = idx + delta
            if (idx < 0 || targetIdx !in list.indices) return@withTransaction
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            list.forEachIndexed { index, clip ->
                dao.updateClip(clip.copy(position = index))
            }
            dao.touch(projectId, System.currentTimeMillis())
        }
    }

    suspend fun reverseClipOrder(projectId: String) {
        db.withTransaction {
            val list = dao.clips(projectId).reversed()
            list.forEachIndexed { index, clip ->
                dao.updateClip(clip.copy(position = index))
            }
            dao.touch(projectId, System.currentTimeMillis())
        }
    }

    suspend fun deleteClip(clipId: String) {
        db.withTransaction {
            val clip = dao.clip(clipId) ?: return@withTransaction
            dao.deleteClip(clipId)
            val remaining = dao.clips(clip.projectId)
            remaining.forEachIndexed { index, c ->
                if (c.position != index) dao.updateClip(c.copy(position = index))
            }
            dao.touch(clip.projectId, System.currentTimeMillis())
        }
    }

    suspend fun saveOverlay(layer: OverlayLayerEntity) {
        db.withTransaction {
            dao.insertOverlay(layer)
            dao.touch(layer.projectId, System.currentTimeMillis())
        }
    }

    suspend fun deleteOverlay(projectId: String, layerId: String) {
        db.withTransaction {
            dao.deleteOverlay(layerId)
            dao.touch(projectId, System.currentTimeMillis())
        }
    }

    suspend fun applyFilterToAllClips(projectId: String, filterId: String) {
        db.withTransaction {
            dao.clips(projectId).forEach { clip ->
                dao.updateClip(clip.copy(filterPreset = filterId))
            }
            dao.touch(projectId, System.currentTimeMillis())
        }
    }

    suspend fun applyAdjustToAllClips(
        projectId: String,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        warmth: Float
    ) {
        db.withTransaction {
            dao.clips(projectId).forEach { clip ->
                dao.updateClip(
                    clip.copy(
                        brightness = brightness,
                        contrast = contrast,
                        saturation = saturation,
                        warmth = warmth
                    )
                )
            }
            dao.touch(projectId, System.currentTimeMillis())
        }
    }
}
