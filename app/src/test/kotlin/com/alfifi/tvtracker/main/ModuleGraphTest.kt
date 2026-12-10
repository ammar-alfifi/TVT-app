package com.alfifi.tvtracker.main

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Reads the real Gradle files so a new project dependency cannot quietly invert the layering.
 * Dependencies injected by convention plugins are outside this check; every explicit
 * implementation/api project edge is inside it.
 */
class ModuleGraphTest {

    @Test
    fun `the production module graph is acyclic`() {
        val cycle = findCycle(graph())
        assertWithMessage("cycle: $cycle").that(cycle).isNull()
    }

    @Test
    fun `core modules never depend on feature modules`() {
        val leaks = mutableListOf<String>()
        graph().forEach { (name, dependencies) ->
            if (name.startsWith(":core:") && dependencies.any { it.startsWith(":feature:") }) {
                leaks.add(name)
            }
        }
        assertWithMessage("$leaks").that(leaks).isEmpty()
    }

    @Test
    fun `feature modules never depend on feature modules`() {
        val leaks = mutableListOf<String>()
        graph().forEach { (name, dependencies) ->
            if (name.startsWith(":feature:")) {
                dependencies.filter { it.startsWith(":feature:") }.forEach {
                    leaks.add("$name -> $it")
                }
            }
        }
        assertWithMessage("$leaks").that(leaks).isEmpty()
    }

    @Test
    fun `feature modules do not reach storage or network modules`() {
        val leaks = mutableListOf<String>()
        graph().forEach { (name, dependencies) ->
            if (name.startsWith(":feature:")) {
                dependencies.filter { it == ":core:database" || it == ":core:network" }.forEach {
                    leaks.add("$name -> $it")
                }
            }
        }
        assertWithMessage("$leaks").that(leaks).isEmpty()
    }

    private fun graph(): Map<String, List<String>> {
        val result = mutableMapOf<String, List<String>>()
        modules().forEach { name ->
            val path = name.replace(':', File.separatorChar).trimStart(File.separatorChar)
            val build = File(File(repoRoot(), path), "build.gradle.kts")
            if (build.isFile) {
                result[name] = dependenciesOf(build.readText())
            } else {
                result[name] = emptyList()
            }
        }
        return result
    }

    /**
     * Every explicit project edge, in both spellings this build uses: the string form
     * `implementation(project(":core:data"))` and the typesafe accessor form
     * `implementation(projects.core.data)` (the app module's own edges use the latter,
     * which the old string-only regex could not see at all).
     */
    private fun dependenciesOf(buildText: String): List<String> =
        DEPENDENCY.findAll(buildText).map { it.groupValues[1] }.toList() +
            ACCESSOR_DEPENDENCY.findAll(buildText).map { match ->
                ":" + match.groupValues[1].replace('.', ':')
            }.toList()

    private fun modules(): List<String> {
        val settings = File(repoRoot(), "settings.gradle.kts")
        return INCLUDE.findAll(settings.readText()).map { it.groupValues[1] }.toList()
    }

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above " + File("").absolutePath)
    }

    /** Iterative depth-first walk: a back edge to a node on the current chain is a cycle. */
    private fun findCycle(graph: Map<String, List<String>>): List<String>? {
        val done = mutableSetOf<String>()
        for (start in graph.keys) {
            if (start in done) continue
            val visiting = mutableSetOf<String>()
            val chain = mutableListOf<String>()
            val iterators = mutableListOf<Iterator<String>>()
            chain.add(start)
            visiting.add(start)
            iterators.add(graph[start].orEmpty().iterator())
            while (iterators.isNotEmpty()) {
                val current = iterators.last()
                if (!current.hasNext()) {
                    val removed = chain.removeAt(chain.lastIndex)
                    visiting.remove(removed)
                    iterators.removeAt(iterators.lastIndex)
                    done.add(removed)
                    continue
                }
                val next = current.next()
                if (next in graph && next !in done) {
                    if (next in visiting) {
                        val cycle = chain.subList(chain.indexOf(next), chain.size).toMutableList()
                        cycle.add(next)
                        return cycle
                    }
                    chain.add(next)
                    visiting.add(next)
                    iterators.add(graph[next].orEmpty().iterator())
                }
            }
        }
        return null
    }

    private companion object {
        val INCLUDE = Regex("include\\(\"([^\"]+)\"\\)")
        val DEPENDENCY = Regex(
            "^\\s*(?:api|implementation)\\(project\\(\"([^\"]+)\"\\)\\)",
            RegexOption.MULTILINE,
        )
        val ACCESSOR_DEPENDENCY = Regex(
            "^\\s*(?:api|implementation)\\(projects\\.((?:core|feature)(?:\\.[a-zA-Z]+)+)\\)",
            RegexOption.MULTILINE,
        )
    }
}
