package me.ash.reader.domain.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.ash.reader.BuildConfig
import me.ash.reader.domain.model.account.AccountType
import me.ash.reader.domain.model.backup.ArticleBackupProjection
import me.ash.reader.domain.model.backup.BACKUP_SCHEMA_VERSION
import me.ash.reader.domain.model.backup.BackupAccount
import me.ash.reader.domain.model.backup.BackupArticleState
import me.ash.reader.domain.model.backup.BackupDataSummary
import me.ash.reader.domain.model.backup.BackupExportResult
import me.ash.reader.domain.model.backup.BackupFeed
import me.ash.reader.domain.model.backup.BackupGroup
import me.ash.reader.domain.model.backup.BackupImportResult
import me.ash.reader.domain.model.backup.BackupPayload
import me.ash.reader.domain.model.backup.BackupPreview
import me.ash.reader.domain.model.feed.Feed
import me.ash.reader.domain.model.group.Group
import me.ash.reader.domain.repository.ArticleDao
import me.ash.reader.domain.repository.FeedDao
import me.ash.reader.domain.repository.GroupDao
import me.ash.reader.infrastructure.di.IODispatcher
import me.ash.reader.ui.ext.getDefaultGroupId
import me.ash.reader.ui.ext.spacerDollar

/**
 * Exports and restores the portable, non-secret part of an account.
 *
 * The backup intentionally excludes passwords, cookies, encryption keys, article
 * bodies and cached images. Article state is matched again by feed URL + article
 * link after the target account has synced its feeds.
 */
class BackupService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountService: AccountService,
    private val groupDao: GroupDao,
    private val feedDao: FeedDao,
    private val articleDao: ArticleDao,
    @IODispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val importMutex = Mutex()

    suspend fun getSummary(accountId: Int): BackupDataSummary = withContext(ioDispatcher) {
        val account = accountService.getAccountById(accountId)
            ?: throw BackupFormatException("Current account is unavailable")
        BackupDataSummary(
            accountName = account.name,
            accountTypeId = account.type.id,
            groupCount = groupDao.queryAll(accountId).size,
            feedCount = feedDao.queryAll(accountId).size,
            articleStateCount = articleDao.queryBackupArticleStates(accountId).size,
        )
    }

    suspend fun export(
        accountId: Int,
        preferencesJson: String?,
    ): BackupExportResult = withContext(ioDispatcher) {
        val account = accountService.getAccountById(accountId)
            ?: throw BackupFormatException("Current account is unavailable")
        val defaultGroupId = accountId.getDefaultGroupId()
        val groups = groupDao.queryAll(accountId)
        val feeds = feedDao.queryAll(accountId)
        val articleStates = articleDao.queryBackupArticleStates(accountId)

        val payload = BackupPayload(
            sourceAccount = BackupAccount(
                name = account.name,
                typeId = account.type.id,
            ),
            groups = groups.map { group ->
                BackupGroup(
                    id = group.id,
                    name = group.name,
                    isDefault = group.id == defaultGroupId,
                )
            },
            feeds = feeds.map { feed ->
                BackupFeed(
                    id = feed.id,
                    groupId = feed.groupId,
                    name = feed.name,
                    icon = feed.icon,
                    url = feed.url,
                    isNotification = feed.isNotification,
                    isFullContent = feed.isFullContent,
                    isBrowser = feed.isBrowser,
                )
            },
            articleStates = articleStates.map(::toBackupArticleState),
            preferencesJson = preferencesJson,
        )

        BackupExportResult(
            json = BackupCodec.encode(
                appVersion = BuildConfig.VERSION_NAME,
                exportedAtMillis = System.currentTimeMillis(),
                payload = payload,
            ),
            summary = BackupDataSummary(
                accountName = account.name,
                accountTypeId = account.type.id,
                groupCount = groups.size,
                feedCount = feeds.size,
                articleStateCount = articleStates.size,
            ),
        )
    }

    fun preview(raw: String): BackupPreview {
        val document = BackupCodec.decode(raw)
        return BackupPreview(
            sourceAccountName = document.payload.sourceAccount.name,
            exportedAtMillis = document.exportedAtMillis,
            groupCount = document.payload.groups.size,
            feedCount = document.payload.feeds.size,
            articleStateCount = document.payload.articleStates.size,
            hasPreferences = !document.payload.preferencesJson.isNullOrBlank(),
        )
    }

    suspend fun import(raw: String, targetAccountId: Int): BackupImportResult =
        importMutex.withLock {
            withContext(ioDispatcher) {
                val document = BackupCodec.decode(raw)
                val targetAccount = accountService.getAccountById(targetAccountId)
                    ?: throw BackupFormatException("Target account is unavailable")
                if (targetAccount.type.id != AccountType.Local.id) {
                    throw BackupFormatException("Backups can only be restored into a local account")
                }

                val targetDefaultGroupId = targetAccountId.getDefaultGroupId()
                val targetGroups = groupDao.queryAll(targetAccountId).toMutableList()
                val defaultGroup = targetGroups.firstOrNull { it.id == targetDefaultGroupId }
                    ?: Group(
                        id = targetDefaultGroupId,
                        name = document.payload.groups.firstOrNull { it.isDefault }?.name
                            ?: context.getString(me.ash.reader.R.string.defaults),
                        accountId = targetAccountId,
                    ).also {
                        groupDao.insert(it)
                        targetGroups += it
                    }

                val groupIds = mutableMapOf<String, String>()
                val groupsByName = targetGroups.associateBy { it.name }
                var groupsCreated = 0
                document.payload.groups.forEach { source ->
                    val targetId = when {
                        source.isDefault -> defaultGroup.id
                        else -> groupsByName[source.name]?.id
                            ?: targetAccountId.spacerDollar(UUID.randomUUID().toString()).also { id ->
                                val group = Group(
                                    id = id,
                                    name = source.name,
                                    accountId = targetAccountId,
                                )
                                groupDao.insert(group)
                                groupsCreated += 1
                            }
                    }
                    groupIds[source.id] = targetId
                }

                val existingFeeds = feedDao.queryAll(targetAccountId).associateBy { it.url }
                var feedsCreated = 0
                var feedsUpdated = 0
                document.payload.feeds.forEach { source ->
                    val targetGroupId = groupIds[source.groupId] ?: defaultGroup.id
                    val existing = existingFeeds[source.url]
                    if (existing == null) {
                        feedDao.insert(
                            Feed(
                                id = targetAccountId.spacerDollar(UUID.randomUUID().toString()),
                                name = source.name,
                                icon = source.icon,
                                url = source.url,
                                groupId = targetGroupId,
                                accountId = targetAccountId,
                                isNotification = source.isNotification,
                                isFullContent = source.isFullContent,
                                isBrowser = source.isBrowser,
                            )
                        )
                        feedsCreated += 1
                    } else {
                        val updated = existing.copy(
                            name = source.name,
                            icon = source.icon ?: existing.icon,
                            groupId = targetGroupId,
                            isNotification = source.isNotification,
                            isFullContent = source.isFullContent,
                            isBrowser = source.isBrowser,
                        )
                        if (updated != existing) {
                            feedDao.update(updated)
                            feedsUpdated += 1
                        }
                    }
                }

                var restored = 0
                var skipped = 0
                document.payload.articleStates.forEach { state ->
                    val localId = articleDao.queryArticleIdByFeedUrlAndLink(
                        accountId = targetAccountId,
                        feedUrl = state.feedUrl,
                        articleLink = state.articleLink,
                    )
                    if (localId == null) {
                        skipped += 1
                    } else {
                        restored += articleDao.restoreArticleState(
                            accountId = targetAccountId,
                            articleId = localId,
                            isUnread = state.isUnread,
                            isStarred = state.isStarred,
                            isReadLater = state.isReadLater,
                            updateAt = state.updateAtMillis?.let(::Date),
                        )
                    }
                }

                BackupImportResult(
                    groupsCreated = groupsCreated,
                    feedsCreated = feedsCreated,
                    feedsUpdated = feedsUpdated,
                    articleStatesRestored = restored,
                    articleStatesSkipped = skipped,
                    preferencesJson = document.payload.preferencesJson,
                )
            }
        }

    private fun toBackupArticleState(source: ArticleBackupProjection): BackupArticleState =
        BackupArticleState(
            feedUrl = source.feedUrl,
            articleLink = source.articleLink,
            title = source.title,
            isUnread = source.isUnread,
            isStarred = source.isStarred,
            isReadLater = source.isReadLater,
            updateAtMillis = source.updateAt?.time,
        )

    companion object {
        const val FORMAT_LABEL = "Read You account backup v$BACKUP_SCHEMA_VERSION"
    }
}
