package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns a backup message id into the payload it carries — the web's restore transport
 * (`js/database.js:740-796`).
 *
 * `forwardMessage` is used instead of a download because the channel's messages are not addressable
 * by id from a bot; the forward produces a temporary copy whose file can be fetched, and that copy
 * is deleted immediately — the web's only cleanup step.
 */
@Singleton
@Suppress("ReturnCount") // protocol answers, not exceptional states.
class CloudDocuments @Inject constructor(private val gateway: TelegramGateway) {

    suspend fun fetch(messageId: Long): CloudResult<String> {
        val forwarded = gateway.forward(messageId)
        val message = (forwarded as? CloudResult.Success)?.value ?: return forwarded.asFailure()
        val document = message.document
        if (document == null) {
            gateway.deleteLogged(message.messageId)
            return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD, "الرسالة لا تحتوي على ملف")
        }
        gateway.deleteLogged(message.messageId)
        // A network or rate-limit answer is not a corrupt document: pass the real failure on so
        // the UI can ask for a retry instead of telling the user their backup is broken.
        val file = gateway.file(document.fileId)
        val path = when (file) {
            is CloudResult.Failure -> return file
            is CloudResult.Success -> file.value.filePath
        } ?: return CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD, "تعذّر الحصول على مسار الملف")
        return gateway.download(path)
    }
}
