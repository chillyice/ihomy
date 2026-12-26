package top.ihomy.app.nativeclient.features.album

import kotlinx.serialization.Serializable
import top.ihomy.app.nativeclient.core.models.SharedFrom

/**
 * 相册模块内部 DTO。
 *
 * 后端 /album/list 与 /album/{id} 返回的字段比 core.models.AlbumItem 更完整:
 * sharedFrom 是 {familyId,familyName,alias} 对象,且包含 sourceDeviceId / syncStatus /
 * createdBy / shareToken / readOnly 等字段。core.models 由其他模块共用,不能改,
 * 因此在 album 目录内单独建模型,只在对外回调 onOpenAlbum 时转换回 core.models.AlbumItem。
 */

@Serializable
internal data class AlbumRow(
    val id: Long = 0,
    val name: String = "",
    val type: String? = null,
    val visibility: String? = null,
    val coverPhotoUrl: String? = null,
    val cover: String? = null,
    val coverUrl: String? = null,
    val photoCount: Int? = null,
    val totalPhotoCount: Int? = null,
    val childCount: Int? = null,
    val parentId: Long? = null,
    val sourceDeviceId: Long? = null,
    val sourceDeviceName: String? = null,
    val sourcePath: String? = null,
    val syncStatus: String? = null,
    val lastSyncedAt: String? = null,
    val createdBy: Long? = null,
    val createdAt: String? = null,
    val description: String? = null,
    val shareToken: String? = null,
    val backupKey: String? = null,
    val sharedFrom: SharedFrom? = null,
    val readOnly: Boolean = false,
)

@Serializable
internal data class PhotoRow(
    val id: Long = 0,
    val albumId: Long? = null,
    val url: String = "",
    val title: String? = null,
    val description: String? = null,
    val takenAt: String? = null,
    val location: String? = null,
    val likeCount: Int? = null,
    val authorId: Long? = null,
    val uploaderName: String? = null,
    val familyId: Long? = null,
    val visibility: String? = null,
    val liveVideoUrl: String? = null,
    val createdAt: String? = null,
    val sharedFrom: SharedFrom? = null,
    val readOnly: Boolean = false,
)

@Serializable
internal data class AlbumChildRow(
    val id: Long = 0,
    val name: String = "",
    val createdBy: Long? = null,
    val cover: String? = null,
    val coverPhotoUrl: String? = null,
    val coverUrl: String? = null,
    val photoCount: Int? = null,
    val childCount: Int? = null,
    val syncStatus: String? = null,
    val lastSyncedAt: String? = null,
    val sourceDeviceName: String? = null,
)

@Serializable
internal data class AlbumParentRow(
    val id: Long = 0,
    val name: String = "",
)

@Serializable
internal data class AlbumDetailDto(
    val album: AlbumRow = AlbumRow(),
    val photos: List<PhotoRow> = emptyList(),
    val children: List<AlbumChildRow> = emptyList(),
    val parents: List<AlbumParentRow> = emptyList(),
    val readOnly: Boolean = false,
    val sharedFrom: SharedFrom? = null,
)

@Serializable
internal data class AlbumUpsertPayload(
    val name: String,
    val visibility: String,
    val type: String,
)

@Serializable
internal data class CreatedAlbumResponse(
    val id: Long = 0,
)

@Serializable
internal data class PhotoUpdatePayload(
    val title: String = "",
    val description: String = "",
)

@Serializable
internal data class PhotoBatchMovePayload(
    val photoIds: List<Long>,
    val albumId: Long,
)

@Serializable
internal data class AiCaptionPreview(
    val title: String? = null,
    val description: String? = null,
)

@Serializable
internal data class AiCaptionStatus(
    val available: Boolean = false,
    val enabled: Boolean = false,
)

@Serializable
internal data class AiCaptionBatchPayload(
    val photoIds: List<Long>,
)

@Serializable
internal data class AiCaptionBatchResult(
    val updated: Int = 0,
    val failed: Int = 0,
)

// ---------- 存储设备同步(字段口径与 Web storageApi / SyncDialog 一致) ----------

@Serializable
internal data class AlbumStorageDevice(
    val id: Long = 0,
    val name: String = "",
    val deviceType: String = "",
    val rootPath: String? = null,
    val status: String? = null,
)

@Serializable
internal data class AlbumStorageEntry(
    val name: String = "",
    val isDir: Boolean = false,
    val size: Long? = null,
    val modified: Long? = null,
    val fsId: Long? = null,
    val signedUrl: String? = null,
)

@Serializable
internal data class AlbumSyncMapPayload(
    val deviceId: Long,
    val paths: List<String>,
)

@Serializable
internal data class AlbumSyncStart(
    val taskId: Long = 0,
)

@Serializable
internal data class AlbumSyncProgress(
    val status: String = "",
    val totalDirs: Int = 0,
    val doneDirs: Int = 0,
    val lastAlbum: String? = null,
    val message: String? = null,
)
