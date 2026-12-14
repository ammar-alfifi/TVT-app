package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reason carried by the conflict failure [CloudIndex.write] returns when the pinned index changed
 * since the caller read it. Distinct from every other [CloudFailure.SERVER] failure so the caller
 * can recognise a *retryable* concurrent rotation specifically and merge on a fresh snapshot.
 */
internal const val INDEX_CHANGED_MESSAGE =
    "cloud index changed since it was read; refusing to overwrite a concurrent rotation"

/** The pinned `index.json` document plus the id of the message that carries it. */
data class CloudIndexSnapshot(
    val messageId: Long?,
    val entries: Map<String, List<Long>>,
)

/**
 * Reads and rewrites the pinned index (`js/database.js:240-305`).
 *
 * Reading tolerates a channel with no index at all (first user ever). Writing performs the exact
 * three steps the web performs — upload, pin, delete the previous index message — because a stale
 * pinned document would send every client to a deleted backup.
 */
@Singleton
@Suppress("ReturnCount") // protocol answers, not exceptional states.
class CloudIndex @Inject constructor(private val gateway: TelegramGateway) {

    suspend fun read(): CloudResult<CloudIndexSnapshot> {
        val chat = gateway.chat()
        val chatValue = (chat as? CloudResult.Success)?.value ?: return chat.asFailure()
        val pinned = chatValue.pinnedMessage
        val fileId = pinned?.document?.fileId ?: return CloudResult.Success(CloudIndexSnapshot(null, emptyMap()))
        val file = gateway.file(fileId)
        // A pinned index that cannot be read is *not* an empty index. Returning an empty map here
        // let the next rotation rewrite the document with this one account and delete the pinned
        // message that still named every other one — silently losing their sync codes.
        val path = (file as? CloudResult.Success)?.value?.filePath
            ?: return file.asFailure()
        val download = gateway.download(path)
        val text = (download as? CloudResult.Success)?.value ?: return download.asFailure()
        val entries = WebIndexCodec.decodeOrNull(text)
            ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD, "index is not a JSON object")
        return CloudResult.Success(CloudIndexSnapshot(pinned.messageId, entries))
    }

    /**
     * Uploads [entries] as the new index and pins it — unless the pinned index is no longer the
     * one the caller based [entries] on ([previousMessageId]; `null` means "expect no index yet").
     *
     * Telegram pin has no compare-and-swap, so the check happens here, immediately before pinning:
     * upload ours, re-read the channel, and only pin if the pinned message is still
     * [previousMessageId]. On mismatch the just-uploaded index is deleted and *not* pinned, and a
     * distinguishable conflict failure ([INDEX_CHANGED_MESSAGE], reason [CloudFailure.SERVER]) is
     * returned so the caller can merge onto the fresh snapshot and retry. If the re-read itself
     * fails, the upload is likewise deleted and that failure returned: never pin on unknown state.
     *
     * The residual race between this check and the pin is milliseconds wide and Telegram offers
     * nothing atomic to close it; it is narrowed to that window here and closed by the caller's
     * bounded merge-and-retry loop plus the post-pin previous-deletion guard below. This method
     * therefore never silently clobbers a concurrent rotation it can see, but it does not claim
     * atomicity Telegram does not offer.
     */
    suspend fun write(entries: Map<String, List<Long>>, previousMessageId: Long?): CloudResult<Long> {
        val body = WebIndexCodec.encode(entries)
        val upload = gateway.upload(INDEX_FILE_NAME, body.toByteArray(), INDEX_CAPTION)
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()
        val currentRead = read()
        val current = (currentRead as? CloudResult.Success)?.value
        if (current == null) {
            gateway.deleteLogged(message.messageId)
            return currentRead.asFailure()
        }
        if (current.messageId != previousMessageId) {
            gateway.deleteLogged(message.messageId)
            return CloudResult.Failure(CloudFailure.SERVER, INDEX_CHANGED_MESSAGE)
        }
        val pinned = gateway.pin(message.messageId)
        if (pinned is CloudResult.Failure) {
            gateway.deleteLogged(message.messageId)
            return pinned
        }
        previousMessageId?.let { old ->
            // Only delete the previous index while ours is still the pinned one: a
            // concurrent rotation may have pinned a newer index that still needs it.
            val current = (read() as? CloudResult.Success)?.value
            if (current?.messageId == message.messageId) {
                gateway.deleteLogged(old)
            }
        }
        return CloudResult.Success(message.messageId)
    }

    private companion object {
        const val INDEX_FILE_NAME = "index.json"
        const val INDEX_CAPTION = "CLOUD_INDEX"
    }
}

/** Narrows a failure out of a [CloudResult] without losing its typed reason. */
internal fun <T> CloudResult<T>.asFailure(): CloudResult.Failure = this as? CloudResult.Failure
    ?: CloudResult.Failure(CloudFailure.SERVER)
