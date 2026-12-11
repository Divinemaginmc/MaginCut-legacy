package com.absolute.magincut.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val updatedAt: Long,
    val aspectRatio: String = "RATIO_9_16",
    val canvasMode: String = "FIT",
    val canvasColorHex: Long = 0xFF000000L,
    val exportHeight: Int = 1080,
    val exportFps: Int = 30,
    val bgAudioUri: String? = null,
    val bgAudioName: String? = null,
    val bgAudioDurationUs: Long = 0L,
    val bgAudioVolume: Float = 0.8f,
    val bgAudioLoop: Boolean = true,
    val bgAudioFadeIn: Boolean = false,
    val bgAudioFadeOut: Boolean = true,
    val muteVideoAudio: Boolean = false,
    val templateName: String? = null
)

@Entity(
    tableName = "clips",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class ClipEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val uri: String,
    val name: String,
    val mediaType: String = "VIDEO",
    val sourceDurationUs: Long,
    val inUs: Long,
    val outUs: Long,
    val position: Int,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val muted: Boolean = false,
    val rotationDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val zoomScale: Float = 1.0f,
    val filterPreset: String = "NONE",
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val transitionIn: String = "NONE",
    val transitionDurationUs: Long = 500_000L
)

@Entity(
    tableName = "overlay_layers",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class OverlayLayerEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val kind: String = "TEXT",
    val text: String,
    val preset: String = "RISE",
    val placement: String = "CENTER",
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val colorHex: Long = 0xFFFFFFFFL,
    val bgColorHex: Long = 0x80000000L,
    val scale: Float = 1.0f,
    val startUs: Long,
    val endUs: Long,
    val zIndex: Int
)

data class ProjectSummaryRow(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val aspectRatio: String,
    val templateName: String?,
    val clipCount: Int,
    val firstClipUri: String?,
    val firstClipMediaType: String?,
    val firstClipInUs: Long?,
    val totalDurationUs: Long
)

@Dao
interface CutDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun projects(): Flow<List<ProjectEntity>>

    @Query(
        """
        SELECT p.id, p.name, p.updatedAt, p.aspectRatio, p.templateName,
               (SELECT COUNT(*) FROM clips c WHERE c.projectId = p.id) AS clipCount,
               (SELECT c.uri FROM clips c WHERE c.projectId = p.id ORDER BY c.position, c.id LIMIT 1) AS firstClipUri,
               (SELECT c.mediaType FROM clips c WHERE c.projectId = p.id ORDER BY c.position, c.id LIMIT 1) AS firstClipMediaType,
               (SELECT c.inUs FROM clips c WHERE c.projectId = p.id ORDER BY c.position, c.id LIMIT 1) AS firstClipInUs,
               COALESCE((SELECT SUM(CAST((c.outUs - c.inUs) / MAX(0.25, MIN(4.0, c.speed)) AS INTEGER)) FROM clips c WHERE c.projectId = p.id), 0) AS totalDurationUs
        FROM projects p
        ORDER BY p.updatedAt DESC
        """
    )
    fun projectSummaries(): Flow<List<ProjectSummaryRow>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observeProject(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun project(id: String): ProjectEntity?

    @Query("SELECT * FROM clips WHERE projectId = :projectId ORDER BY position, id")
    fun observeClips(projectId: String): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips WHERE projectId = :projectId ORDER BY position, id")
    suspend fun clips(projectId: String): List<ClipEntity>

    @Query("SELECT * FROM clips WHERE id = :id")
    suspend fun clip(id: String): ClipEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM clips WHERE projectId = :projectId")
    suspend fun maxPosition(projectId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity)

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClip(clip: ClipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClips(clips: List<ClipEntity>)

    @Update
    suspend fun updateClip(clip: ClipEntity)

    @Query("UPDATE clips SET position = position + 1 WHERE projectId = :projectId AND position > :position")
    suspend fun shiftAfter(projectId: String, position: Int)

    @Query("DELETE FROM clips WHERE id = :clipId")
    suspend fun deleteClip(clipId: String)

    @Query("DELETE FROM clips WHERE projectId = :projectId")
    suspend fun deleteClipsForProject(projectId: String)

    @Query("UPDATE projects SET updatedAt = :time WHERE id = :id")
    suspend fun touch(id: String, time: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: String)

    @Query("SELECT * FROM overlay_layers WHERE projectId = :projectId ORDER BY zIndex, id")
    fun observeOverlays(projectId: String): Flow<List<OverlayLayerEntity>>

    @Query("SELECT * FROM overlay_layers WHERE projectId = :projectId ORDER BY zIndex, id")
    suspend fun overlays(projectId: String): List<OverlayLayerEntity>

    @Query("SELECT * FROM overlay_layers WHERE id = :id")
    suspend fun overlay(id: String): OverlayLayerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverlay(layer: OverlayLayerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverlays(layers: List<OverlayLayerEntity>)

    @Update
    suspend fun updateOverlay(layer: OverlayLayerEntity)

    @Query("DELETE FROM overlay_layers WHERE id = :id")
    suspend fun deleteOverlay(id: String)

    @Query("DELETE FROM overlay_layers WHERE projectId = :projectId")
    suspend fun deleteOverlaysForProject(projectId: String)
}

@Database(
    entities = [ProjectEntity::class, ClipEntity::class, OverlayLayerEntity::class],
    version = 1,
    exportSchema = false
)
abstract class CutDatabase : RoomDatabase() {
    abstract fun dao(): CutDao

    companion object {
        @Volatile
        private var instance: CutDatabase? = null

        fun get(context: Context): CutDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                CutDatabase::class.java,
                "magin-cut-studio.db"
            ).build().also { instance = it }
        }
    }
}
