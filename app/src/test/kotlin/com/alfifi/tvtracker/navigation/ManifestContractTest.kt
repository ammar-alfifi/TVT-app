package com.alfifi.tvtracker.navigation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * The `https` filter in `AndroidManifest.xml` and the path table in `DeepLinks.kt` must stay
 * equal: Android delivers only the manifest's exact paths, and the parser understands the page
 * stems in both spellings (bare, `.html`, each with a trailing slash). A path added to one side
 * only is a link that opens the browser instead of the app — or reaches the app and dies.
 */
class ManifestContractTest {

    @Test
    fun `every manifest https path is a path the parser opens`() {
        declaredPaths().forEach { path ->
            val query = SAMPLE_QUERY.getValue(path)
            assertWithMessage("parser must open manifest path $path")
                .that(deepLinkTarget("https://shownow.pages.dev$path$query"))
                .isNotNull()
        }
    }

    @Test
    fun `the manifest declares exactly the parser's https paths`() {
        val declared = declaredPaths()
        assertThat(declared.toSet()).hasSize(declared.size)
        assertThat(declared).containsExactlyElementsIn(SAMPLE_QUERY.keys).inOrder()
    }

    private fun declaredPaths(): List<String> {
        val manifest = File(repoRoot(), "app/src/main/AndroidManifest.xml")
        assertThat(manifest.isFile).isTrue()
        return PATH_ENTRY.findAll(manifest.readText()).map { it.groupValues[1] }.toList()
    }

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    private companion object {
        val PATH_ENTRY = Regex("""android:path="([^"]+)\"""")

        /** One sample link per declared path, carrying just the parameters its page needs. */
        val SAMPLE_QUERY = linkedMapOf(
            "/details" to "?type=tv&id=1399",
            "/person" to "?id=31",
            "/profile" to "?data=abc",
            "/list" to "?data=abc",
            "/notifications" to "",
            "/settings" to "",
            "/details.html" to "?type=tv&id=1399",
            "/browse.html" to "",
            "/list.html" to "?data=abc",
            "/notifications.html" to "",
            "/settings.html" to "",
            "/" to "?cloudProfile=a&token=b",
            "/index.html" to "?cloudProfile=a&token=b",
            "/profile.html" to "?data=abc",
            "/person.html" to "?id=31",
            "/details/" to "?type=tv&id=1399",
            "/person/" to "?id=31",
            "/profile/" to "?data=abc",
            "/list/" to "?data=abc",
            "/notifications/" to "",
            "/settings/" to "",
            "/details.html/" to "?type=tv&id=1399",
            "/browse.html/" to "",
            "/list.html/" to "?data=abc",
            "/notifications.html/" to "",
            "/settings.html/" to "",
            "/index.html/" to "?cloudProfile=a&token=b",
            "/profile.html/" to "?data=abc",
            "/person.html/" to "?id=31",
        )
    }
}
