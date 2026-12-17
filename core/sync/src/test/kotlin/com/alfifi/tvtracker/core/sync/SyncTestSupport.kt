package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudSession

/** Fixed synthetic key/salt for tests that exercise the repository without registering first. */
internal val TEST_KEY: ByteArray = ByteArray(32) { 7 }
internal val TEST_SALT: ByteArray = ByteArray(16) { 3 }

internal fun testCloudSession(
    username: String = "ammar",
    syncCode: Long,
    profileImage: String? = null,
    profileImageSet: Boolean = profileImage != null,
): CloudSession = CloudSession(
    username = username,
    encryptionKey = CloudBackupCrypto.encode(TEST_KEY),
    syncCode = syncCode,
    keySalt = CloudBackupCrypto.encode(TEST_SALT),
    profileImage = profileImage,
    profileImageSet = profileImageSet,
)
