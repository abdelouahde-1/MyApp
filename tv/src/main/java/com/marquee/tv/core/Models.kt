package com.marquee.tv.core

import kotlinx.serialization.Serializable

@Serializable
enum class LibraryType { MOVIES, SERIES, AUTO }

@Serializable
enum class SourceKind { LOCAL, SMB }

/** A folder the user added: on the TV / a USB drive, or on a network share. */
@Serializable
data class Source(
    val id: String,
    val kind: SourceKind,
    val type: LibraryType,
    /** LOCAL: absolute folder path. SMB: folder inside the share ("" = the whole share). */
    val path: String,
    val label: String,
    val host: String? = null,
    val share: String? = null,
    val user: String? = null,
    val password: String? = null,
    val domain: String? = null,
) {
    val displayPath: String
        get() = if (kind == SourceKind.SMB) "\\\\$host\\$share" + (if (path.isBlank()) "" else "\\" + path.replace('/', '\\')) else path
}

@Serializable
data class Settings(
    val sources: List<Source> = emptyList(),
    val tmdbApiKey: String = "",
    val language: String = "en-US",
    /** true: only gaps inside seasons you have count as missing. */
    val missingOnlyOwnedSeasons: Boolean = false,
    val includeSpecials: Boolean = false,
)

@Serializable
data class SubtitleFile(val uri: String, val label: String, val format: String)

/** One video file somewhere in a source. */
@Serializable
data class MediaFile(
    val id: String,
    val sourceId: String,
    /** file:// content:// or smb://<sourceId>/<path> */
    val uri: String,
    /** Path relative to the source folder, with "/" separators. */
    val relPath: String,
    val size: Long,
    val modified: Long,
    val subtitles: List<SubtitleFile> = emptyList(),
    val itemId: String = "",
    val part: Int? = null,
) {
    val name: String get() = relPath.substringAfterLast('/')
}

@Serializable
data class CastMember(val name: String, val character: String = "", val photo: String? = null)

@Serializable
data class EpisodeMeta(
    val season: Int,
    val episode: Int,
    val title: String,
    val overview: String = "",
    val still: String? = null,
    val airDate: String? = null,
    val runtime: Int? = null,
)

@Serializable
data class SeasonMeta(
    val number: Int,
    val name: String,
    val overview: String = "",
    val poster: String? = null,
    val episodes: List<EpisodeMeta> = emptyList(),
)

/** Information downloaded from TMDB or TVmaze. */
@Serializable
data class Meta(
    val provider: String,
    val providerId: String,
    val title: String,
    val originalTitle: String? = null,
    val year: Int? = null,
    val endYear: Int? = null,
    val status: String? = null,
    val overview: String = "",
    val tagline: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val genres: List<String> = emptyList(),
    val rating: Double? = null,
    val runtime: Int? = null,
    val certification: String? = null,
    val director: String? = null,
    val creator: String? = null,
    val network: String? = null,
    val cast: List<CastMember> = emptyList(),
    val seasons: List<SeasonMeta> = emptyList(),
    val fetchedAt: Long = 0,
)

@Serializable
data class LocalEpisode(
    val fileId: String,
    val season: Int,
    val episode: Int?,
    val episodeEnd: Int?,
    val title: String? = null,
)

@Serializable
enum class ItemType { MOVIE, SHOW }

@Serializable
data class ParsedTitle(val title: String, val year: Int?)

/** A movie or a series in the library. */
@Serializable
data class Item(
    val id: String,
    val type: ItemType,
    val parsed: ParsedTitle,
    val fileIds: List<String> = emptyList(),
    val episodes: List<LocalEpisode> = emptyList(),
    val firstSeen: Long = 0,
    val meta: Meta? = null,
    val metaError: String? = null,
) {
    val title: String get() = meta?.title ?: parsed.title
    val year: Int? get() = meta?.year ?: parsed.year
}

@Serializable
data class Library(
    val items: List<Item> = emptyList(),
    val files: Map<String, MediaFile> = emptyMap(),
    val scannedAt: Long = 0,
)

@Serializable
data class Progress(val position: Long, val duration: Long, val watched: Boolean, val updatedAt: Long)

/** Manual "Fix match" choice for an item. */
@Serializable
data class Override(val provider: String? = null, val providerId: String? = null, val none: Boolean = false)
