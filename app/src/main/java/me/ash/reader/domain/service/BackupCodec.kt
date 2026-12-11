package me.ash.reader.domain.service

import java.security.MessageDigest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.ash.reader.domain.model.backup.BACKUP_SCHEMA_VERSION
import me.ash.reader.domain.model.backup.BackupDocument
import me.ash.reader.domain.model.backup.BackupPayload

/**
 * Encodes and validates the self-contained JSON format used by account backups.
 *
 * The payload checksum deliberately covers only [BackupPayload]; metadata such as
 * the export timestamp can be inspected without affecting compatibility checks.
 */
object BackupCodec {

    private val compactJson = Json {
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
    }

    private val prettyJson = Json {
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
        prettyPrint = true
    }

    fun encode(
        appVersion: String,
        exportedAtMillis: Long,
        payload: BackupPayload,
    ): String {
        val document = BackupDocument(
            schemaVersion = BACKUP_SCHEMA_VERSION,
            appVersion = appVersion,
            exportedAtMillis = exportedAtMillis,
            payload = payload,
            payloadSha256 = payloadChecksum(payload),
        )
        return prettyJson.encodeToString(document)
    }

    @Throws(BackupFormatException::class)
    fun decode(raw: String): BackupDocument {
        val document = try {
            prettyJson.decodeFromString<BackupDocument>(raw)
        } catch (throwable: Throwable) {
            throw BackupFormatException("Cannot parse backup JSON", throwable)
        }

        if (document.schemaVersion != BACKUP_SCHEMA_VERSION) {
            throw BackupFormatException(
                "Unsupported backup schema ${document.schemaVersion}; expected $BACKUP_SCHEMA_VERSION"
            )
        }

        val actualChecksum = payloadChecksum(document.payload)
        if (!actualChecksum.equals(document.payloadSha256, ignoreCase = true)) {
            throw BackupFormatException("Backup checksum mismatch")
        }
        return document
    }

    internal fun payloadChecksum(payload: BackupPayload): String {
        val bytes = compactJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}

class BackupFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
