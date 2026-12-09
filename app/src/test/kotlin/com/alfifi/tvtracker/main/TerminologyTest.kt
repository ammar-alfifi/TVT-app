package com.alfifi.tvtracker.main

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * Enforces `docs/TERMS.md` on every user-visible string in the app.
 *
 * The glossary is the single source of truth: its «محظور» columns and its banned-word paragraph are
 * parsed here, so changing a term means editing the document, not this test. A violation is a hard
 * failure with the file, key and value, because a user reads the string and a translated-looking
 * term is exactly what this guard exists to stop.
 */
class TerminologyTest {

    @Test
    fun `every user-visible string follows the glossary`() {
        val glossary = Glossary.parse(doc("docs/TERMS.md"))
        val modules = modules()
        val violations = buildList {
            addAll(tag("R1", checkBannedTerms(modules, glossary)))
            addAll(tag("R8", checkLatinOnlyDefaults(modules, glossary)))
            addAll(tag("R8b", checkLocaleParity(modules)))
            addAll(tag("R8c", checkPlaceholderParity(modules)))
            addAll(tag("R8d", checkQuantityParity(modules)))
            addAll(tag("R1b", checkDuplicateNames(modules)))
            addAll(tag("R5", checkArabicIndicDigits(modules)))
            addAll(tag("R4", checkNumberBeforeSingular(modules)))
            addAll(tag("R6", checkTanween(modules)))
            addAll(tag("R2", checkToggleLabels(modules)))
            addAll(tag("R13", checkTamCalque(modules)))
            addAll(tag("R14", checkQumBi(modules)))
            addAll(tag("R15", checkArabicPunctuation(modules)))
        }

        val summary = violations.groupingBy { it.substringBefore(" ") }.eachCount()
            .entries.joinToString("\n") { (rule, count) -> "$rule: $count" }
        assertWithMessage(summary + "\n" + violations.joinToString("\n"))
            .that(violations)
            .isEmpty()
    }

    /** A banned term is a whole word: «ميديا» must not fire inside «كوميديا». */
    private fun bannedWord(term: String): Regex =
        Regex("(?<![\\u0621-\\u064A])" + Regex.escape(term) + "(?![\\u0621-\\u064A])")

    private fun tag(rule: String, violations: List<String>): List<String> =
        violations.map { "$rule $it" }

    // ---- rules -------------------------------------------------------------------------------

    private fun checkBannedTerms(modules: List<Module>, glossary: Glossary): List<String> =
        modules.flatMap { module ->
            module.resources.flatMap { resource ->
                glossary.banned
                    .filter { banned -> bannedWord(banned).containsMatchIn(resource.value) }
                    .map { banned -> module.file(resource) + ": «" + banned + "» in «" + resource.value + "»" }
            }
        }

    private fun checkLatinOnlyDefaults(modules: List<Module>, glossary: Glossary): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { it.isDefault }
                .filter { resource ->
                    val words = latinWords(resource.value)
                    words.isNotEmpty() && words.any { word -> word !in glossary.allowedLatin }
                }
                .map { "${module.file(it)}: Latin text in the Arabic default «${it.value}»" }
        }

    private fun checkLocaleParity(modules: List<Module>): List<String> = modules.flatMap { module ->
        val arabic = module.resources.filter { it.isDefault }.map { it.name }.toSet()
        val english = module.resources.filterNot { it.isDefault }.map { it.name }.toSet()
        val missingEnglish = (arabic - english).sorted().map { "${module.path}: $it has no values-en" }
        val missingArabic = (english - arabic).sorted().map { "${module.path}: $it has no Arabic value" }
        missingEnglish + missingArabic
    }

    /**
     * A plural's Arabic `one` often omits the number the English `one` keeps, so each quantity is
     * checked as part of the name's whole set of format slots, not item by item.
     */
    private fun checkPlaceholderParity(modules: List<Module>): List<String> = modules.flatMap { module ->
        val arabic = placeholders(module, default = true)
        val english = placeholders(module, default = false)
        (arabic.keys + english.keys).distinct().sorted().mapNotNull { name ->
            val a = arabic[name].orEmpty()
            val b = english[name].orEmpty()
            if (a == b) {
                null
            } else {
                "${module.path}: $name placeholders ${a.sorted()} / values-en ${b.sorted()}"
            }
        }
    }

    /** Android needs `other` in both locales and `one` in English; other Arabic forms are optional. */
    private fun checkQuantityParity(modules: List<Module>): List<String> = modules.flatMap { module ->
        val arabic = categories(module, default = true)
        val english = categories(module, default = false)
        (arabic.keys + english.keys).distinct().sorted().flatMap { name ->
            val a = arabic[name].orEmpty()
            val b = english[name].orEmpty()
            buildList {
                if ("other" !in a) add("${module.path}: $name has no values «other»")
                if ("other" !in b) add("${module.path}: $name has no values-en «other»")
                if (b.isNotEmpty() && "one" !in b) add("${module.path}: $name has no values-en «one»")
            }
        }
    }

    private fun placeholders(module: Module, default: Boolean): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        module.resources.filter { it.isDefault == default }.forEach { resource ->
            result.getOrPut(resource.name) { mutableSetOf() }.addAll(resource.placeholders)
        }
        return result
    }

    private fun categories(module: Module, default: Boolean): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        module.resources.filter { it.isPlural && it.isDefault == default }.forEach { resource ->
            resource.quantity?.let { result.getOrPut(resource.name) { mutableSetOf() }.add(it) }
        }
        return result
    }

    private fun checkDuplicateNames(modules: List<Module>): List<String> {
        val owners = mutableMapOf<String, MutableList<String>>()
        modules.forEach { module ->
            module.resources.filter { it.isDefault }.map { it.name }.distinct().forEach { name ->
                owners.getOrPut(name) { mutableListOf() } += module.path
            }
        }
        return owners.filterValues { it.size > 1 }
            .map { (name, paths) -> "$name is defined in ${paths.distinct().joinToString(" and ")}" }
    }

    private fun checkArabicIndicDigits(modules: List<Module>): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { resource -> resource.value.any { it in '\u0660'..'\u0669' } }
                .map { "${module.file(it)}: Arabic-Indic digits in «${it.value}»" }
        }

    private fun checkNumberBeforeSingular(modules: List<Module>): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { !it.isPlural && NUMBER_BEFORE_SINGULAR.containsMatchIn(it.value) }
                .map { "${module.file(it)}: singular noun after a number in «${it.value}»" }
        }

    private fun checkTanween(modules: List<Module>): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { it.value.contains("ًا") }
                .map { "${module.file(it)}: tanween typed before its alef in «${it.value}»" }
        }

    /** A control that shows two states keeps one label; a menu action is always an imperative. */
    private fun checkToggleLabels(modules: List<Module>): List<String> {
        val byName = modules.flatMap { module -> module.resources.filter { it.isDefault } }.associateBy { it.name }
        return TOGGLE_LABELS.mapNotNull { (name, expected) ->
            val actual = byName[name]
            when {
                actual == null -> "$name: missing"
                actual.value != expected -> "$name: «${actual.value}», glossary says «$expected»"
                else -> null
            }
        }
    }

    /**
     * «تم» + مصدر is the English passive dressed in Arabic (ux-araby, docs/TERMS.md R13): a light
     * passive, a direct verb, or a nominal sentence says it natively. The one exemption is the
     * approved concept name «تمت المشاهدة» itself (TERMS §3), never a sentence
     * («تم الحفظ», «تم الاستيراد») — those keys are listed in [TAM_TERM_KEYS].
     */
    private fun checkTamCalque(modules: List<Module>): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { it.isDefault && it.name !in TAM_TERM_KEYS }
                .filter { TAM_CALQUE.containsMatchIn(it.value) }
                .map { "${module.file(it)}: «تم» calque in «${it.value}»" }
        }

    /** «قم بـ» + مصدر is filler around a verb Arabic says directly (R14). */
    private fun checkQumBi(modules: List<Module>): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { it.isDefault }
                .filter { QUM_BI.containsMatchIn(it.value) }
                .map { "${module.file(it)}: «قم بـ» calque in «${it.value}»" }
        }

    /**
     * Arabic defaults carry no em dash and no ellipsis (R15); a comma, a period, or a colon does
     * the job. The lone exemption is the dash shown in a rating cell with no rating.
     */
    private fun checkArabicPunctuation(modules: List<Module>): List<String> =
        modules.flatMap { module ->
            module.resources
                .filter { it.isDefault && it.name !in EM_DASH_PLACEHOLDER_KEYS }
                .filter { it.value.contains('—') || it.value.contains('…') || it.value.contains("...") }
                .map { "${module.file(it)}: em dash or ellipsis in «${it.value}»" }
        }

    // ---- reading -----------------------------------------------------------------------------

    private fun modules(): List<Module> = repoRoot().walkTopDown()
        .filter { it.isFile && it.parentFile?.name == "values" && it.name == "strings.xml" }
        .filter { file -> file.path.contains("/src/main/res/values/") }
        .map { file ->
            val path = file.path.removePrefix(repoRoot().path).trimStart('/').substringBefore("/src/")
            Module(
                path = path,
                resources = parse(file, isDefault = true) + parse(
                    File(file.parentFile?.parentFile, "values-en/strings.xml"),
                    isDefault = false,
                ).takeIf { file.parentFile?.parentFile?.resolve("values-en/strings.xml")?.exists() == true }
                    .orEmpty(),
            )
        }
        .sortedBy { it.path }
        .toList()

    private fun parse(file: File, isDefault: Boolean): List<Resource> {
        if (!file.exists()) return emptyList()
        val text = file.readText()
            .replace(COMMENT, "")
            .replace("\\'", "'")
            .replace("\\\"", "\"")
        val strings = STRING.findAll(text).map { match ->
            Resource(match.groupValues[1], match.groupValues[2].trim(), isDefault, isPlural = false)
        }
        val plurals = PLURALS.findAll(text).flatMap { block ->
            ITEM.findAll(block.value).map { item ->
                Resource(
                    block.groupValues[1],
                    item.groupValues[2].trim(),
                    isDefault,
                    isPlural = true,
                    quantity = item.groupValues[1],
                )
            }
        }
        return (strings + plurals).toList()
    }

    private fun doc(path: String): String = File(repoRoot(), path).readText()

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("settings.gradle.kts not found above ${File("").absolutePath}")
    }

    /** Latin words left once placeholders and punctuation are gone. */
    private fun latinWords(value: String): List<String> =
        PLACEHOLDER.replace(value, " ")
            .split(' ', '\n', '\t', '،', '·', '|', '/', '(', ')', '（', '）', '—', '–')
            .map { it.trim(' ', '.', ',', ':', ';', '!', '?', '«', '»', '"', '\'', '≥', '+', '-', '_') }
            .filter { word -> word.isNotEmpty() && word.none { it in '\u0621'..'\u064A' } }
            .filter { word -> word.any { it in 'a'..'z' || it in 'A'..'Z' } }

    private data class Module(val path: String, val resources: List<Resource>) {
        fun file(resource: Resource) = "$path ${if (resource.isDefault) "values" else "values-en"}: ${resource.name}"
    }

    private data class Resource(
        val name: String,
        val value: String,
        val isDefault: Boolean,
        val isPlural: Boolean,
        val quantity: String? = null,
    ) {
        /** Format specifiers with their positions removed: `%1$s` and `%s` are the same slot. */
        val placeholders: Set<String> get() = PLACEHOLDER.findAll(value)
            .map { it.value.replace(Regex("%\\d+\\$"), "%") }
            .toSet()
    }

    private class Glossary(val banned: List<String>, val allowedLatin: List<String>) {
        companion object {
            fun parse(markdown: String): Glossary {
                val banned = linkedSetOf<String>()
                var bannedColumn = -1
                markdown.lineSequence()
                    .takeWhile { !it.startsWith("## 7)") }
                    .forEach { line ->
                        val cells = line.split('|').map { it.trim() }
                        bannedColumn = when {
                            line.startsWith("|") && cells.any { it == "محظور" } -> cells.indexOf("محظور")
                            line.startsWith("|") && bannedColumn > 0 && cells.size > bannedColumn -> {
                                cells[bannedColumn]
                                    .split("،")
                                    .map { it.trim().trim('«', '»', '`') }
                                    .filter { it.isNotEmpty() && it != "—" && it != "محظور" }
                                    .forEach(banned::add)
                                bannedColumn
                            }
                            else -> -1
                        }
                    }
                val bannedParagraph = markdown.lineSequence()
                    .firstOrNull { it.startsWith("**ممنوع في أي نص موجّه للمستخدم**") }
                    .orEmpty()
                BACKTICK.findAll(bannedParagraph).forEach { banned += it.groupValues[1] }

                val allowedLine = markdown.lineSequence()
                    .firstOrNull { it.startsWith("**الأعلام التي تُبقى**") }
                    .orEmpty()
                val allowed = BACKTICK.findAll(allowedLine).map { it.groupValues[1] }.toList()

                return Glossary(banned.sortedByDescending { it.length }, allowed)
            }
        }
    }

    private companion object {
        val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        val STRING = Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
        val PLURALS = Regex("<plurals name=\"([^\"]+)\"[^>]*>(.*?)</plurals>", RegexOption.DOT_MATCHES_ALL)
        val ITEM = Regex("<item quantity=\"([^\"]+)\">(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
        val BACKTICK = Regex("`([^`]+)`")
        val PLACEHOLDER = Regex("%(?:\\d+\\$)?[a-zA-Z]")

        /** A number placeholder followed by a noun that only fits 11+ — Arabic needs the plural form. */
        val NUMBER_BEFORE_SINGULAR = Regex(
            "%(?:\\d+\\$)?[ds]\\s*" +
                "(حلقة|فيلم|مسلسل|موسم|صوت|قائمة|مجلد|عنصر|شارة|ساعة|دقيقة|يوم|صورة|تقييم|" +
                "عنوان|إشعار|مشاهدة|شخصية|منصة|تصنيف|سنة)(?![\\u0621-\\u064A])",
        )

        /** Keys whose value is (or quotes) the approved concept name «تمت المشاهدة» (TERMS §3). */
        val TAM_TERM_KEYS = setOf(
            "library_tab_watched",
            "details_share_watched_badge",
            "library_empty_watched_title",
            "library_row_dated_watched",
            "profile_log_remove_title_desc",
        )

        /** «تم»/«تمت» (+ optional shadda) followed by a masdar — the passive calque (R13). */
        val TAM_CALQUE = Regex(
            "(?<![\\u0621-\\u064A])(تم|تمت|سيتم|يتم|تتم)(ّ|ّت)?(?![\\u0621-\\u064A])\\s+",
        )

        /** «قم بـ» / «القيام بـ» / «لقد قمت» around a direct Arabic verb (R14). */
        val QUM_BI = Regex("(قم|قام|تقوم|يقوم)\\s+ب|القيام\\s+ب|لقد قمت")

        /** A rating cell with no rating shows a bare dash; it is data, not punctuation. */
        val EM_DASH_PLACEHOLDER_KEYS = setOf("details_ratings_unrated_short")

        /**
         * Controls whose label is the concept's noun in both states; the icon and its tint carry
         * whether the state is on. A label that flips between an imperative and a state reads as
         * two different buttons.
         */
        val TOGGLE_LABELS = mapOf(
            "details_watchlist_add" to "قائمة الانتظار",
            "details_watchlist_remove" to "قائمة الانتظار",
            "details_watched_add" to "المشاهدة",
            "details_watched_remove" to "المشاهدة",
            "details_notify_add" to "الإشعارات",
            "details_notify_remove" to "الإشعارات",
            "person_follow_add" to "متابعة",
            "person_follow_remove" to "متابعة",
        )
    }
}
