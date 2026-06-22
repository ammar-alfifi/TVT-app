package com.ammar.tvtracker.sync

import android.content.Context
import androidx.work.*
import com.ammar.tvtracker.core.network.ApiConfig
import com.ammar.tvtracker.core.network.TelegramApi
import com.ammar.tvtracker.core.network.TelegramMessage
import com.ammar.tvtracker.core.network.TelegramResponse
import com.ammar.tvtracker.core.util.TVTrackerLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(FlowPreview::class)
class SyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val telegramApi: TelegramApi,
    private val backupRepository: BackupRepository,
) {
    private val prefs = context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)
    private val jsonMediaType = "application/json".toMediaType()

    private val backupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val backupMutex = Mutex()
    private val restoreMutex = Mutex()
    private val backupEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        backupScope.launch {
            backupEvent
                .debounce(3000)
                .collect {
                    backupMutex.withLock {
                        backup(silent = true)
                    }
                }
        }
        if (isAuthenticated()) {
            schedulePeriodicBackup()
        }
    }

    fun requestBackup() {
        if (getSyncCode() != null) {
            backupEvent.tryEmit(Unit)
        }
    }

    fun schedulePeriodicBackup() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<SyncWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                "telegram_backup",
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        TVTrackerLogger.i("Periodic backup scheduled every 12h")
    }

    fun cancelPeriodicBackup() {
        WorkManager.getInstance(context).cancelUniqueWork("telegram_backup")
        TVTrackerLogger.i("Periodic backup cancelled")
    }

    fun getSyncCode(): String? = prefs.getString("sync_code", null)

    fun saveSyncCode(code: String) = prefs.edit().putString("sync_code", code).apply()

    fun clearSyncCode() = prefs.edit().remove("sync_code").remove("sync_password_hash").apply()

    fun getUsername(): String? = prefs.getString("sync_username", null)

    fun saveUsername(name: String) = prefs.edit().putString("sync_username", name).apply()

    fun isAuthenticated(): Boolean = getSyncCode() != null

    fun getCachedPasswordHash(): String? = prefs.getString("sync_password_hash", null)

    fun cachePasswordHash(hash: String) = prefs.edit().putString("sync_password_hash", hash).apply()

    fun clearPasswordHash() = prefs.edit().remove("sync_password_hash").apply()

    fun hashPassword(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(password.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun downloadIndex(): JsonObject? = withContext(Dispatchers.IO) {
        try {
            val chatResponse = telegramApi.getChat()
            if (chatResponse.ok != true || chatResponse.result?.pinnedMessage?.document == null) {
                return@withContext null
            }
            val fileId = chatResponse.result.pinnedMessage.document.fileId
            val fileResponse = telegramApi.getFile(fileId)
            if (fileResponse.ok != true || fileResponse.result?.filePath == null) return@withContext null
            val downloadUrl = "${ApiConfig.PROXY_BASE}/${ApiConfig.TELEGRAM_FILE_PATH}/${fileResponse.result.filePath}"
            val downloadResponse = telegramApi.downloadFile(downloadUrl)
            if (!downloadResponse.isSuccessful) return@withContext null
            val jsonText = downloadResponse.body()?.string() ?: return@withContext null
            if (!jsonText.trimStart().startsWith("{")) return@withContext null
            json.parseToJsonElement(jsonText).jsonObject
        } catch (_: Exception) { null }
    }

    private suspend fun updateIndex(username: String, syncCode: String) {
        try {
            val currentIndex = downloadIndex() ?: json.parseToJsonElement("{}").jsonObject
            val existingEntry = currentIndex[username]?.jsonPrimitive?.contentOrNull
            val newValue = if (existingEntry != null) {
                val parts = existingEntry.split(",")
                if (parts[0] != syncCode) "$syncCode,$existingEntry" else existingEntry
            } else syncCode

            val newIndex = buildJsonObject {
                currentIndex.forEach { (k, v) -> put(k, v.jsonPrimitive.content) }
                put(username, newValue)
            }
            val indexJson = json.encodeToString(JsonObject.serializer(), newIndex)
            val indexBody = indexJson.toRequestBody(jsonMediaType)
            val indexPart = MultipartBody.Part.createFormData("document", "index.json", indexBody)
            val captionBody = "index".toRequestBody(jsonMediaType)

            val response = telegramApi.sendDocument(indexPart, captionBody)
            if (response.isSuccessful && response.body()?.ok == true) {
                val msgId = response.body()?.result?.messageId
                if (msgId != null) {
                    telegramApi.pinChatMessage(msgId)
                    TVTrackerLogger.i("Index updated: $username -> $syncCode")
                }
            }
        } catch (e: Exception) {
            TVTrackerLogger.w("Index update failed", e)
        }
    }

    suspend fun lookupSyncCode(username: String): String? = withContext(Dispatchers.IO) {
        try {
            val index = downloadIndex() ?: run {
                TVTrackerLogger.w("Index lookup: no pinned message")
                return@withContext null
            }
            for ((key, value) in index) {
                if (key.equals(username, ignoreCase = true)) {
                    val raw = value.jsonPrimitive.content
                    val syncCode = if (raw.contains(",")) raw.split(",")[0] else raw
                    TVTrackerLogger.i("Index lookup: found syncCode=$syncCode for username=$username")
                    return@withContext syncCode
                }
            }
            TVTrackerLogger.w("Index lookup: username '$username' not found in index")
            null
        } catch (e: Exception) {
            TVTrackerLogger.e("Index lookup error", e)
            null
        }
    }

    suspend fun register(username: String, password: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val passwordHash = hashPassword(password)
            val jsonString = backupRepository.exportLegacyFormat(
                cloudUsername = username,
                cloudPasswordHash = passwordHash,
            ) ?: run {
                TVTrackerLogger.w("Register skipped: export failed")
                return@withContext false
            }

            val fileName = "backup_${username}_${System.currentTimeMillis()}.json"
            val documentBody = jsonString.toRequestBody(jsonMediaType)
            val documentPart = MultipartBody.Part.createFormData("document", fileName, documentBody)
            val captionBody = "حساب: $username".toRequestBody(jsonMediaType)

            val response = telegramApi.sendDocument(documentPart, captionBody)
            if (response.isSuccessful) {
                val body = response.body()
                if (body?.ok == true && body.result != null) {
                    val newSyncCode = body.result.messageId.toString()
                    saveUsername(username)
                    saveSyncCode(newSyncCode)
                    cachePasswordHash(passwordHash)
                    updateIndex(username, newSyncCode)
                    TVTrackerLogger.i("Register success, syncCode=$newSyncCode")
                    return@withContext true
                }
            }
            val errorBody = response.errorBody()?.string()
            TVTrackerLogger.w("Register failed: ${response.code()} $errorBody")
            false
        } catch (e: Exception) {
            TVTrackerLogger.e("Register error", e)
            false
        }
    }

    suspend fun backup(silent: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        try {
            TVTrackerLogger.i("Backup requested (silent=$silent)")
            val username = getUsername() ?: run {
                TVTrackerLogger.w("Backup skipped: no username")
                return@withContext false
            }
            val jsonString = backupRepository.exportLegacyFormat() ?: run {
                TVTrackerLogger.w("Backup skipped: export failed")
                return@withContext false
            }
            if (jsonString.length < 50) {
                TVTrackerLogger.w("Backup skipped: data too small (${jsonString.length})")
                return@withContext false
            }

            val fileName = "backup_${username}_${System.currentTimeMillis()}.json"
            val documentBody = jsonString.toRequestBody(jsonMediaType)
            val documentPart = MultipartBody.Part.createFormData("document", fileName, documentBody)
            val captionBody = "حساب: $username".toRequestBody(jsonMediaType)

            val response = telegramApi.sendDocument(documentPart, captionBody)
            if (response.isSuccessful) {
                val body = response.body()
                if (body?.ok == true && body.result != null) {
                    val newSyncCode = body.result.messageId.toString()
                    saveSyncCode(newSyncCode)
                    updateIndex(username, newSyncCode)
                    TVTrackerLogger.i("Backup success, syncCode=$newSyncCode")
                    return@withContext true
                }
            }
            val errorBody = response.errorBody()?.string()
            TVTrackerLogger.w("Backup failed: ${response.code()} $errorBody")
            false
        } catch (e: Exception) {
            TVTrackerLogger.e("Backup error", e)
            false
        }
    }

    private suspend fun lookupAlternativeSyncCode(currentCode: String): TelegramResponse<TelegramMessage>? {
        val username = getUsername() ?: return null
        TVTrackerLogger.i("Looking up alternative sync codes from index for: $username")
        try {
            val index = downloadIndex() ?: return null
            for ((key, value) in index) {
                if (key.equals(username, ignoreCase = true)) {
                    val raw = value.jsonPrimitive.content
                    val codes = raw.split(",").map { it.trim() }
                    for (code in codes) {
                        if (code == currentCode) continue
                        TVTrackerLogger.i("Trying sync code from index: $code")
                        val altResp = telegramApi.forwardMessage(code)
                        if (altResp.isSuccessful) {
                            val altBody = altResp.body()
                            if (altBody?.ok == true && altBody.result?.document != null) {
                                TVTrackerLogger.i("Found valid backup with sync code: $code")
                                saveSyncCode(code)
                                return altBody
                            }
                        }
                    }
                }
            }
            TVTrackerLogger.w("No alternative sync code found in index")
        } catch (e: Exception) {
            TVTrackerLogger.w("Index lookup failed", e)
        }
        return null
    }

    private suspend fun verifyPassword(jsonString: String, password: String?): Boolean {
        val expectedHash = password?.let { hashPassword(it) }
        val cachedHash = getCachedPasswordHash()
        if (expectedHash == null && cachedHash == null) return true
        try {
            val root = json.parseToJsonElement(jsonString).jsonObject
            val profile = root["_profile"]?.jsonObject
            val storedHash = profile?.get("passwordHash")?.jsonPrimitive?.contentOrNull
                ?: root["cloud_password_hash"]?.jsonPrimitive?.contentOrNull
            if (storedHash == null) return true
            val matchHash = expectedHash ?: cachedHash
            return matchHash == storedHash
        } catch (_: Exception) { return true }
    }

    suspend fun restore(password: String? = null): Boolean = restoreMutex.withLock {
        withContext(Dispatchers.IO) {
        try {
            val syncCode = getSyncCode()
            if (syncCode == null) {
                TVTrackerLogger.w("Restore skipped: no sync code")
                return@withContext false
            }

            TVTrackerLogger.i("Restore requested (syncCode=$syncCode)")

            val fwResponse = telegramApi.forwardMessage(syncCode)
            val fwBody = if (fwResponse.isSuccessful) {
                fwResponse.body()
            } else {
                // Fallback: message not found, try to get recent messages
                val err = try { fwResponse.errorBody()?.string() } catch (_: Exception) { null }
                TVTrackerLogger.w("Restore forwardMessage failed (code=${fwResponse.code()}): ${err ?: ""}")
                
                if (err?.contains("not found") == true || err?.contains("invalid") == true || fwResponse.code() == 404 || fwResponse.code() == 400) {
                    TVTrackerLogger.i("Message not found. Attempting fallback to recent messages...")
                    
                    // Try getRecentMessages first (may not be supported by proxy)
                    var recentResp = TelegramResponse<List<TelegramMessage>>(ok = false)
                    try {
                        recentResp = telegramApi.getRecentMessages(20)
                    } catch (e: Exception) {
                        TVTrackerLogger.w("getRecentMessages threw: ${e.message}")
                    }

                    // If getRecentMessages fails (not supported), fall back to getUpdates
                    if (!recentResp.ok || recentResp.result.isNullOrEmpty()) {
                        TVTrackerLogger.w("getRecentMessages failed, trying getUpdates...")
                        val updatesResp = telegramApi.getUpdates(limit = 50)
                        if (updatesResp.ok && !updatesResp.result.isNullOrEmpty()) {
                            // Convert updates to messages
                            val messages = updatesResp.result
                                .mapNotNull { it.message ?: it.channelPost }
                                .filter { it.document != null }
                            recentResp = TelegramResponse(ok = true, result = messages)
                        }
                    }
                    
                    if (recentResp.ok == true && !recentResp.result.isNullOrEmpty()) {
                        // Find a message with a document that looks like a backup
                        val backupMsg = recentResp.result.find { msg ->
                            msg.document != null && (msg.caption?.contains("حساب:") == true || msg.caption?.contains("backup") == true || msg.caption?.contains("Backup") == true)
                        }
                        if (backupMsg != null) {
                            TVTrackerLogger.i("Found backup message in recent messages: id=${backupMsg.messageId}, caption=${backupMsg.caption}")
                            TelegramResponse(ok = true, result = backupMsg)
                        } else {
                            // If no caption match, try the latest message with a document
                            val lastDocMsg = recentResp.result.firstOrNull { it.document != null }
                            if (lastDocMsg != null) {
                                TVTrackerLogger.w("No caption match, using latest document message: id=${lastDocMsg.messageId}")
                                TelegramResponse(ok = true, result = lastDocMsg)
                            } else {
                                TVTrackerLogger.w("No backup message found in recent messages.")
                                null
                            }
                        }
                    } else {
                        TVTrackerLogger.w("Failed to fetch recent messages or result empty.")
                        // Try to find alternative sync code from index
                        lookupAlternativeSyncCode(syncCode)
                    }
                } else {
                    null
                }
            }
            
            if (fwBody == null || fwBody.ok != true || fwBody.result == null) {
                TVTrackerLogger.w("Restore failed: could not retrieve backup message")
                return@withContext false
            }
            val fwMsg = fwBody.result
            if (fwMsg.document == null) {
                TVTrackerLogger.w("Restore: forwarded message has no document")
                telegramApi.deleteMessage(fwMsg.messageId.toString())
                return@withContext false
            }

            val fileId = fwMsg.document.fileId
            // Only delete if we successfully forwarded the specific message (not fallback)
            if (fwBody.result.messageId == fwMsg.messageId && fwBody.result.messageId != 0) {
                // Optional: delete the forwarded message to clean up
                // telegramApi.deleteMessage(fwMsg.messageId.toString())
            }

            val fileResponse = telegramApi.getFile(fileId)
            if (fileResponse.ok != true || fileResponse.result?.filePath == null) {
                TVTrackerLogger.w("Restore getFile failed: ${fileResponse.description}")
                return@withContext false
            }
            val filePath = fileResponse.result.filePath

            val downloadUrl = "${ApiConfig.PROXY_BASE}/${ApiConfig.TELEGRAM_FILE_PATH}/$filePath"
            val downloadResponse = telegramApi.downloadFile(downloadUrl)
            if (!downloadResponse.isSuccessful) {
                val err = try { downloadResponse.body()?.string() } catch (_: Exception) { null }
                TVTrackerLogger.w("Restore download failed: ${downloadResponse.code()} ${err ?: ""}")
                return@withContext false
            }
            val jsonString = downloadResponse.body()?.string() ?: run {
                TVTrackerLogger.w("Restore: empty download body")
                return@withContext false
            }
            if (!jsonString.trimStart().startsWith("{")) {
                TVTrackerLogger.w("Restore: response is not JSON (${jsonString.take(50)})")
                return@withContext false
            }

            if (!verifyPassword(jsonString, password)) {
                TVTrackerLogger.w("Restore: password mismatch")
                return@withContext false
            }

            val imported = backupRepository.importDataFromString(jsonString)
            if (!imported) {
                TVTrackerLogger.w("Restore: importDataFromString failed")
                return@withContext false
            }

            if (password != null) {
                cachePasswordHash(hashPassword(password))
            }

            TVTrackerLogger.i("Restore completed")
            true
        } catch (e: Exception) {
            TVTrackerLogger.e("Restore error", e)
            false
        }
    }
    }
}
