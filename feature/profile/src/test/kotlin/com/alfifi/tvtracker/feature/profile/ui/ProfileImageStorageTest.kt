package com.alfifi.tvtracker.feature.profile.ui

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class ProfileImageStorageTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `a picked image is stored locally and encoded for cloud backup`() = runTest {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)

        val result = storeProfileImage(
            filesDir = temporaryFolder.root,
            input = ByteArrayInputStream(bytes),
            mimeType = "image/png",
        )

        assertThat(result).isInstanceOf(ProfileImageStoreResult.Ok::class.java)
        val stored = (result as ProfileImageStoreResult.Ok).image
        val local = File(stored.localUri.removePrefix("file://"))
        assertThat(local.exists()).isTrue()
        assertThat(local.readBytes()).isEqualTo(bytes)
        assertThat(stored.cloudDataUri).isEqualTo("data:image/png;base64,iVBORwECAw==")
    }

    @Test
    fun `a restored local avatar can be re-encoded for cloud after recreation`() = runTest {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val result = storeProfileImage(
            temporaryFolder.root,
            ByteArrayInputStream(bytes),
            "image/png",
        )
        val stored = (result as ProfileImageStoreResult.Ok).image

        val cloud = cloudDataUri(temporaryFolder.root, stored.localUri)

        assertThat(cloud).isEqualTo("data:image/png;base64,iVBORwECAw==")
        assertThat(cloudDataUri(temporaryFolder.root, "file://${temporaryFolder.root}/missing.png")).isNull()
    }

    @Test
    fun `an oversized image is refused without leaving a file`() = runTest {
        val bytes = ByteArray(2 * 1024 * 1024 + 1)

        val result = storeProfileImage(
            filesDir = temporaryFolder.root,
            input = ByteArrayInputStream(bytes),
            mimeType = "image/jpeg",
        )

        assertThat(result).isEqualTo(ProfileImageStoreResult.TooLarge)
        assertThat(File(temporaryFolder.root, "profile-images").listFiles()).isNull()
    }

    @Test
    fun `an empty image is refused`() = runTest {
        val result = storeProfileImage(
            filesDir = temporaryFolder.root,
            input = ByteArrayInputStream(byteArrayOf()),
            mimeType = "image/jpeg",
        )

        assertThat(result).isEqualTo(ProfileImageStoreResult.Failed)
    }

    @Test
    fun `a truncated RIFF header falls back to the provided mime instead of crashing`() = runTest {
        // 4-11 bytes: enough to start with RIFF, too few to hold the WEBP tag at offset 8.
        (4..11).forEach { size ->
            val bytes = ByteArray(size).also { "RIFF".toByteArray().copyInto(it) }

            val result = storeProfileImage(
                filesDir = temporaryFolder.root,
                input = ByteArrayInputStream(bytes),
                mimeType = "image/webp",
            )

            assertThat(result).isInstanceOf(ProfileImageStoreResult.Ok::class.java)
            val stored = (result as ProfileImageStoreResult.Ok).image
            assertThat(stored.cloudDataUri).startsWith("data:image/webp;base64,")
        }
    }

    @Test
    fun `delete removes only files owned by the profile image store`() {
        val owned = File(temporaryFolder.root, "profile-images/owned.jpg").apply {
            parentFile!!.mkdirs()
            writeText("owned")
        }
        val other = File(temporaryFolder.root, "other.jpg").apply { writeText("keep") }

        deleteProfileImage(temporaryFolder.root, "file://${owned.absolutePath}")
        deleteProfileImage(temporaryFolder.root, "file://${other.absolutePath}")

        assertThat(owned.exists()).isFalse()
        assertThat(other.exists()).isTrue()
    }

    @Test
    fun `a restored pending pick re-encodes instead of trusting a stale cloud value`() = runTest {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val picked = storeProfileImage(temporaryFolder.root, ByteArrayInputStream(bytes), "image/png")
            as ProfileImageStoreResult.Ok

        val outcome = resolveProfileSave(
            filesDir = temporaryFolder.root,
            imageUrl = "",
            localImage = picked.image.localUri,
            cloudImage = "data:image/png;base64,OLD",
            pickedPath = picked.image.localUri,
        )

        assertThat(outcome).isEqualTo(
            ProfileSaveOutcome.Local(local = picked.image.localUri, cloud = picked.image.cloudDataUri),
        )
    }

    @Test
    fun `an unchanged local file save refreshes a stale well-formed cloud value`() = runTest {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val picked = storeProfileImage(temporaryFolder.root, ByteArrayInputStream(bytes), "image/png")
            as ProfileImageStoreResult.Ok

        val outcome = resolveProfileSave(
            filesDir = temporaryFolder.root,
            imageUrl = "",
            localImage = picked.image.localUri,
            cloudImage = "data:image/png;base64,OLD",
            pickedPath = null,
        )

        assertThat(outcome).isEqualTo(
            ProfileSaveOutcome.Local(local = picked.image.localUri, cloud = picked.image.cloudDataUri),
        )
    }

    @Test
    fun `a URL save deletes the picked local file instead of orphaning it`() = runTest {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val picked = storeProfileImage(temporaryFolder.root, ByteArrayInputStream(bytes), "image/png")
            as ProfileImageStoreResult.Ok

        val outcome = resolveProfileSave(
            filesDir = temporaryFolder.root,
            imageUrl = " https://i.ibb.co/avatar.jpg ",
            localImage = picked.image.localUri,
            cloudImage = picked.image.cloudDataUri,
            pickedPath = picked.image.localUri,
        )

        assertThat(outcome).isEqualTo(ProfileSaveOutcome.Url("https://i.ibb.co/avatar.jpg"))
        assertThat(File(picked.image.localUri.removePrefix("file://")).exists()).isFalse()
    }

    @Test
    fun `a local save keeps the picked file and re-encodes the cloud value`() = runTest {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
        val picked = storeProfileImage(temporaryFolder.root, ByteArrayInputStream(bytes), "image/png")
            as ProfileImageStoreResult.Ok

        val outcome = resolveProfileSave(
            filesDir = temporaryFolder.root,
            imageUrl = "",
            localImage = picked.image.localUri,
            cloudImage = "",
            pickedPath = picked.image.localUri,
        )

        assertThat(outcome).isEqualTo(
            ProfileSaveOutcome.Local(local = picked.image.localUri, cloud = picked.image.cloudDataUri),
        )
        assertThat(File(picked.image.localUri.removePrefix("file://")).exists()).isTrue()
    }
}
