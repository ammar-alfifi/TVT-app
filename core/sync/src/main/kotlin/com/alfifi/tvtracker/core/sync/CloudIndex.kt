package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import javax.inject.Inject
import javax.inject.Singleton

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
        val path = (file as? CloudResult.Success)?.value?.filePath
            ?: return CloudResult.Success(CloudIndexSnapshot(pinned.messageId, emptyMap()))
        val text = (gateway.download(path) as? CloudResult.Success)?.value.orEmpty()
        return CloudResult.Success(
            CloudIndexSnapshot(pinned.messageId, WebIndexCodec.decode(text)),
        )
    }

    suspend fun write(entries: Map<String, List<Long>>, previousMessageId: Long?): CloudResult<Long> {
        val body = WebIndexCodec.encode(entries)
        val upload = gateway.upload(INDEX_FILE_NAME, body.toByteArray(), INDEX_CAPTION)
        val message = (upload as? CloudResult.Success)?.value ?: return upload.asFailure()
        val pinned = gateway.pin(message.messageId)
        if (pinned is CloudResult.Failure) {
            gateway.delete(message.messageId)
            return pinned
        }
        previousMessageId?.let { old -> gateway.delete(old) }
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
