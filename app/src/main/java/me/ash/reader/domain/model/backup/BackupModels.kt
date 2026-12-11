package me.ash.reader.domain.model.backup

import java.util.Date
import kotlinx.serialization.Serializable

const val BACKUP_SCHEMA_VERSION = 1

@Serializable
data class BackupDocument(
    val schemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val appVersion: String,
    val exportedAtMillis: Long,
    val payload: BackupPayload,
    val payloadSha256: String,
)

@Serializable
data class BackupPayload(
    val sourceAccount: BackupAccount,
    val groups: List<BackupGroup>,
    val feeds: List<BackupFeed>,
    val articleStates: List<BackupArticleState>,
    val preferencesJson: String? = null,
)

@Serializable
data class BackupAccount(
    val name: String,
    val typeId: Int,
)

@Serializable
data class BackupGroup(
    val id: String,
    val name: String,
    val isDefault: Boolean,
)

@Serializable
data class BackupFeed(
    val id: String,
    val groupId: String,
    val name: String,
    val icon: String?,
    val url: String,
    val isNotification: Boolean,
    val isFullContent: Boolean,
    val isBrowser: Boolean,
)

@Serializable
data class BackupArticleState(
    val feedUrl: String,
    val articleLink: String,
    val title: String,
    val isUnread: Boolean,
    val isStarred: Boolean,
    val isReadLater: Boolean,
    val updateAtMillis: Long?,
)

data class ArticleBackupProjection(
    val feedUrl: String,
    val articleLink: String,
    val title: String,
    val isUnread: Boolean,
    val isStarred: Boolean,
    val isReadLater: Boolean,
    val updateAt: Date?,
)

data class BackupDataSummary(
    val accountName: String,
    val accountTypeId: Int,
    val groupCount: Int,
    val feedCount: Int,
    val articleStateCount: Int,
)

data class BackupPreview(
    val sourceAccountName: String,
    val exportedAtMillis: Long,
    val groupCount: Int,
    val feedCount: Int,
    val articleStateCount: Int,
    val hasPreferences: Boolean,
)

data class BackupExportResult(
    val json: String,
    val summary: BackupDataSummary,
)

data class BackupImportResult(
    val groupsCreated: Int,
    val feedsCreated: Int,
    val feedsUpdated: Int,
    val articleStatesRestored: Int,
    val articleStatesSkipped: Int,
    val preferencesJson: String?,
)
