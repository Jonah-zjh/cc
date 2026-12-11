package me.ash.reader.domain.service

import me.ash.reader.domain.model.backup.BackupAccount
import me.ash.reader.domain.model.backup.BackupArticleState
import me.ash.reader.domain.model.backup.BackupFeed
import me.ash.reader.domain.model.backup.BackupGroup
import me.ash.reader.domain.model.backup.BackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private val payload = BackupPayload(
        sourceAccount = BackupAccount(name = "Local", typeId = 1),
        groups = listOf(
            BackupGroup(id = "1\$default", name = "Default", isDefault = true)
        ),
        feeds = listOf(
            BackupFeed(
                id = "1\$feed",
                groupId = "1\$default",
                name = "Example",
                icon = null,
                url = "https://example.com/feed.xml",
                isNotification = false,
                isFullContent = true,
                isBrowser = false,
            )
        ),
        articleStates = listOf(
            BackupArticleState(
                feedUrl = "https://example.com/feed.xml",
                articleLink = "https://example.com/article/1",
                title = "Hello",
                isUnread = false,
                isStarred = true,
                isReadLater = false,
                updateAtMillis = 1_700_000_000_000,
            )
        ),
        preferencesJson = "{\"theme\":1}",
    )

    @Test
    fun roundTripPreservesPayloadAndChecksum() {
        val encoded = BackupCodec.encode(
            appVersion = "0.16.2",
            exportedAtMillis = 1_700_000_000_000,
            payload = payload,
        )

        val decoded = BackupCodec.decode(encoded)

        assertEquals(payload, decoded.payload)
        assertEquals(64, decoded.payloadSha256.length)
    }

    @Test(expected = BackupFormatException::class)
    fun rejectsTamperedPayload() {
        val encoded = BackupCodec.encode(
            appVersion = "0.16.2",
            exportedAtMillis = 1_700_000_000_000,
            payload = payload,
        )

        BackupCodec.decode(encoded.replace("\"isStarred\": true", "\"isStarred\": false"))
    }

    @Test
    fun checksumIsDeterministic() {
        val first = BackupCodec.payloadChecksum(payload)
        val second = BackupCodec.payloadChecksum(payload.copy())
        assertEquals(first, second)
        assertTrue(first.matches(Regex("[0-9a-f]{64}")))
    }
}
