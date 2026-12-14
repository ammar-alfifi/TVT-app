package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.network.api.TelegramApi
import com.alfifi.tvtracker.core.network.api.TelegramFileApi
import com.alfifi.tvtracker.core.network.model.TelegramChat
import com.alfifi.tvtracker.core.network.model.TelegramDocument
import com.alfifi.tvtracker.core.network.model.TelegramFile
import com.alfifi.tvtracker.core.network.model.TelegramMessage
import com.alfifi.tvtracker.core.network.model.TelegramResponse
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/**
 * The channel as a bot sees it: documents by message id, one pinned index, files by id.
 *
 * It also records the order of the calls, because the protocol's correctness is mostly ordering:
 * upload → index → delete, never the other way round.
 */
class FakeTelegramApi : TelegramApi, TelegramFileApi {

    data class Stored(val id: Long, val fileName: String, val caption: String?, val body: String)

    val documents = linkedMapOf<Long, Stored>()
    val files = mutableMapOf<String, String>()
    val calls = mutableListOf<String>()
    var pinnedMessageId: Long? = null
    var rateLimitOnce: Int? = null
    var failDownloads: Boolean = false
    var failPin: Boolean = false

    /** A pinned index whose file cannot be looked up: a definite 404, so no retry is attempted. */
    var failFileLookup: Boolean = false

    /**
     * Invoked in [sendDocument] after an index document is stored, when its caption is
     * [INDEX_CAPTION]. A test arms it to simulate a concurrent device pinning a different index
     * between our read and our pin-check (manipulating [documents]/[files]/[pinnedMessageId]
     * directly). Inert by default, so existing tests are unaffected.
     */
    var onIndexUpload: (() -> Unit)? = null

    /** Scripted envelopes for the next `getChat` calls, consumed in order before the normal answer. */
    val scriptedChatResponses = mutableListOf<TelegramResponse<TelegramChat>>()

    /** How many `getChat` calls die with an `IOException` before the channel recovers. */
    var failChatWithIoTimes: Int = 0

    private var nextId = 1L

    /**
     * The next free message id.
     *
     * A test may seed the channel with a hand-made document (`documents[1] = …`), and the real
     * channel's ids are far above any such fixture. Allocating from a bare counter made the first
     * forward overwrite that fixture and then delete it — the account document vanished, the
     * restore failed, and a test could pass while observing a path its name never described.
     */
    private fun allocateId(): Long {
        val id = maxOf(nextId, (documents.keys.maxOrNull() ?: 0L) + 1L)
        nextId = id + 1L
        return id
    }

    override suspend fun sendDocument(
        document: MultipartBody.Part,
        caption: RequestBody?,
    ): TelegramResponse<TelegramMessage> {
        val id = allocateId()
        val text = document.body.readText()
        val captionText = caption?.readText()
        val fileName = if (captionText == INDEX_CAPTION) "index.json" else "backup_$id.json"
        // Every attempt is recorded, including the one the rate limit turns away.
        calls += "sendDocument:$fileName"
        rateLimitOnce?.let { seconds ->
            rateLimitOnce = null
            throw httpError(
                429,
                """{"ok":false,"error_code":429,"description":"Too Many Requests",""" +
                    """"parameters":{"retry_after":$seconds}}""",
            )
        }
        documents[id] = Stored(id = id, fileName = fileName, caption = captionText, body = text)
        files["file-$id"] = text
        if (captionText == INDEX_CAPTION) {
            onIndexUpload?.invoke()
        }
        return ok(TelegramMessage(id, TelegramDocument("file-$id", fileName)))
    }

    override suspend fun forwardMessage(messageId: Long): TelegramResponse<TelegramMessage> {
        calls += "forwardMessage:$messageId"
        val stored = documents[messageId] ?: throw httpError(
            400,
            """{"ok":false,"error_code":400,"description":"Bad Request: message to forward not found"}""",
        )
        val id = allocateId()
        documents[id] = stored.copy(id = id)
        files["file-$id"] = stored.body
        return ok(TelegramMessage(id, TelegramDocument("file-$id", stored.fileName, JSON_MIME)))
    }

    override suspend fun deleteMessage(messageId: Long): TelegramResponse<Boolean> {
        calls += "deleteMessage:$messageId"
        val removed = documents.remove(messageId)
        return ok(removed != null)
    }

    override suspend fun pinChatMessage(messageId: Long): TelegramResponse<Boolean> {
        calls += "pinChatMessage:$messageId"
        if (failPin) {
            throw httpError(500, """{"ok":false,"error_code":500,"description":"Internal Server Error"}""")
        }
        pinnedMessageId = messageId
        return ok(true)
    }

    override suspend fun getChat(): TelegramResponse<TelegramChat> {
        calls += "getChat"
        scriptedChatResponses.removeFirstOrNull()?.let { scripted -> return scripted }
        if (failChatWithIoTimes > 0) {
            failChatWithIoTimes -= 1
            throw IOException("offline")
        }
        val pinned = pinnedMessageId?.let { id ->
            documents[id]?.let { stored ->
                TelegramMessage(id, TelegramDocument("file-$id", stored.fileName))
            }
        }
        return ok(TelegramChat(id = -100L, pinnedMessage = pinned))
    }

    override suspend fun getFile(fileId: String): TelegramResponse<TelegramFile> {
        calls += "getFile:$fileId"
        if (failFileLookup) {
            throw httpError(404, """{"ok":false,"error_code":404,"description":"Not Found"}""")
        }
        if (fileId !in files) return ok(TelegramFile(fileId, null))
        return ok(TelegramFile(fileId, "documents/$fileId.json"))
    }

    override suspend fun download(path: String): ResponseBody {
        calls += "download:$path"
        if (failDownloads) throw IOException("offline")
        val fileId = path.substringAfterLast('/').removeSuffix(".json")
        val body = files[fileId]
            ?: throw httpError(404, """{"ok":false,"error_code":404,"description":"Not Found"}""")
        return body.toResponseBody(JSON_MIME.toMediaType())
    }

    fun lastDocumentMatching(predicate: (Stored) -> Boolean): Stored? =
        documents.values.lastOrNull(predicate)

    fun indexDocument(): Stored? = documents.values.lastOrNull { it.caption == INDEX_CAPTION }

    private fun <T> ok(value: T): TelegramResponse<T> = TelegramResponse<T>(ok = true, result = value)

    private fun RequestBody.readText(): String = Buffer().also { writeTo(it) }.readUtf8()

    private fun httpError(code: Int, body: String): HttpException = HttpException(
        Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())),
    )

    private companion object {
        const val INDEX_CAPTION = "CLOUD_INDEX"
        const val JSON_MIME = "application/json"
    }
}
