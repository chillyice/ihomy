package top.ihomy.app.nativeclient.features.cinema

import kotlinx.serialization.Serializable
import java.util.Locale

// ---------- 媒体引擎数据模型(对应 Web MediaPlayer / Cinema.vue / CinemaDetail.vue) ----------

@Serializable
data class CinemaActor(
    val name: String? = null,
    val role: String? = null,
) {
    val displayText: String
        get() {
            val n = name?.trim().orEmpty()
            if (n.isEmpty()) return ""
            val r = role?.trim().orEmpty()
            return if (r.isEmpty()) n else "$n($r)"
        }
}

@Serializable
data class CinemaSeason(
    val id: String = "",
    val name: String? = null,
    val seasonNumber: Int? = null,
    val unplayedCount: Int? = null,
)

@Serializable
data class CinemaMediaWork(
    val id: String = "",
    val name: String? = null,
    val originalTitle: String? = null,
    val type: String? = null,
    val year: Int? = null,
    val premiereDate: String? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val overview: String? = null,
    val runtimeMinutes: Double? = null,
    val seasonCount: Int? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val episodeNumber: Int? = null,
    val seasonNumber: Int? = null,
    val imageUrl: String? = null,
    val played: Boolean? = null,
    val unplayedCount: Int? = null,
    val positionTicks: Long? = null,
    val playedPercentage: Double? = null,
    val officialRating: String? = null,
    val directors: List<String> = emptyList(),
    val actors: List<CinemaActor> = emptyList(),
    val seasons: List<CinemaSeason> = emptyList(),
    val episodes: List<CinemaMediaWork> = emptyList(),
) {
    val displayName: String
        get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: "未命名作品"
    val isSeries: Boolean get() = type == "Series"
    val episodeCode: String
        get() = String.format(Locale.US, "S%02dE%02d", seasonNumber ?: 1, episodeNumber ?: 1)
    val episodeOnlyCode: String
        get() = String.format(Locale.US, "E%02d", episodeNumber ?: 0)
    val runtimeText: String?
        get() {
            val minutes = runtimeMinutes?.takeIf { it > 0 } ?: return null
            return "${minutes.toInt()}分钟"
        }

    /** 媒体服务器给了百分比就用它,否则按位置/片长估算;看过的片子不再显示进度条。 */
    val progressPercent: Double
        get() {
            if (played == true) return 0.0
            playedPercentage?.takeIf { it > 0 }?.let { return minOf(99.0, it) }
            val ticks = positionTicks?.takeIf { it > 0 } ?: return 0.0
            val runtime = runtimeMinutes?.takeIf { it > 0 } ?: return 0.0
            val minutes = ticks / 10_000_000.0 / 60.0
            return minOf(99.0, minutes / runtime * 100.0)
        }
}

/** 仅定位当前作品内存在的分集。手动切季后刷新不能再跳回传入的季度。 */
internal fun CinemaMediaWork.resumeSeason(initialEpisodeId: String?, current: Int?): Int? {
    if (current != null &&
        (seasons.any { it.seasonNumber == current } || episodes.any { it.seasonNumber == current })
    ) return current
    val match = initialEpisodeId?.takeIf { it.isNotBlank() }?.let { id ->
        episodes.firstOrNull { it.id == id }?.seasonNumber
    }
    return match ?: seasons.firstOrNull()?.seasonNumber ?: episodes.firstOrNull()?.seasonNumber
}

@Serializable
data class CinemaPlaybackItem(
    val id: String = "",
    val name: String? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val positionTicks: Long? = null,
) {
    val displayName: String
        get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: "未命名作品"
    val episodeCode: String
        get() = String.format(Locale.US, "S%02dE%02d", seasonNumber ?: 1, episodeNumber ?: 1)
    val titleText: String
        get() {
            val series = seriesName?.trim().orEmpty()
            if (series.isEmpty()) return displayName
            val code = if (seasonNumber != null) episodeCode else ""
            return if (code.isEmpty()) series else "$series $code"
        }

    companion object {
        fun fromWork(work: CinemaMediaWork, seriesNameOverride: String? = null): CinemaPlaybackItem {
            val override = seriesNameOverride?.trim().orEmpty()
            return CinemaPlaybackItem(
                id = work.id,
                name = work.name,
                seriesId = work.seriesId,
                seriesName = if (override.isNotEmpty()) override else work.seriesName,
                seasonNumber = work.seasonNumber,
                episodeNumber = work.episodeNumber,
                positionTicks = work.positionTicks,
            )
        }
    }
}

@Serializable
data class CinemaMediaStatus(
    val configured: Boolean = false,
    val connected: Boolean = false,
    val enabled: Boolean? = null,
    val serverName: String? = null,
    val serverType: String? = null,
    val version: String? = null,
)

@Serializable
data class CinemaSubtitleTrack(
    val index: Int = 0,
    val language: String? = null,
    val title: String? = null,
    val codec: String? = null,
    val text: Boolean? = null,
    val burnIn: Boolean? = null,
    val isDefault: Boolean? = null,
    val isForced: Boolean? = null,
    val url: String? = null,
) {
    val label: String
        get() = cinemaSubtitleLabel(this)
}

@Serializable
data class CinemaMediaPlayResponse(
    val url: String? = null,
    val mode: String? = null,
    val hlsUrl: String? = null,
    val playable: Boolean? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val subtitles: List<CinemaSubtitleTrack> = emptyList(),
    val burnInSubtitle: Int? = null,
)

@Serializable
data class CinemaPlayedRequest(val played: Boolean)

@Serializable
data class CinemaProgressRequest(
    val positionTicks: Long,
    val played: Boolean? = null,
)

@Serializable
data class CinemaWishSaveRequest(
    val title: String,
    val reason: String? = null,
    val category: String? = null,
    val sourceType: String? = null,
    val sourceId: String? = null,
    val sourceTitle: String? = null,
)

@Serializable
data class CinemaStorageNode(
    val name: String,
    val path: String,
)

data class CinemaSyncRow(
    val node: CinemaStorageNode,
    val level: Int,
)

internal fun cinemaLanguageLabel(code: String?): String {
    val raw = code?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    val key = raw.lowercase(Locale.US)
    val mapped = when (key.substringBefore('-')) {
        "chi", "zho", "zh", "cmn", "yue" -> "中文"
        "eng", "en" -> "英语"
        "jpn", "ja" -> "日语"
        "kor", "ko" -> "韩语"
        "fra", "fre", "fr" -> "法语"
        "deu", "ger", "de" -> "德语"
        "spa", "es" -> "西班牙语"
        "ita", "it" -> "意大利语"
        "rus", "ru" -> "俄语"
        "por", "pt" -> "葡萄牙语"
        "tha", "th" -> "泰语"
        else -> ""
    }
    return mapped.ifEmpty { raw }
}

internal fun cinemaSubtitleLabel(track: CinemaSubtitleTrack?): String {
    val t = track ?: return "关闭字幕"
    val lang = t.language?.trim().orEmpty()
    val langLabel = if (lang.isNotEmpty()) cinemaLanguageLabel(lang) else ""
    val title = t.title?.trim().orEmpty()
    val name = langLabel.ifEmpty { title }
    val base = if (t.isForced == true) "$name (强制)" else name
    val out = base.ifEmpty { "字幕 ${t.index}" }
    return if (t.burnIn == true) "$out · 需转码" else out
}
