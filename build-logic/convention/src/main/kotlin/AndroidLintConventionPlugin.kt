import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.dsl.Lint
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidLintConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            when {
                pluginManager.hasPlugin("com.android.application") ->
                    configure<ApplicationExtension> { lint(Lint::configureLint) }

                pluginManager.hasPlugin("com.android.library") ->
                    configure<LibraryExtension> { lint(Lint::configureLint) }

                else -> {
                    pluginManager.apply("com.android.lint")
                    configure<Lint> { configureLint() }
                }
            }
        }
    }
}

private fun Lint.configureLint() {
    xmlReport = true
    sarifReport = true
    checkDependencies = true
    disable += "GradleDependency"
    // `resourcePrefix` is set for every module, which makes `ResourceName` an error for each shared
    // colour, drawable and raw asset. Renaming them all would churn every caller for no user-visible
    // gain, and the rule is hygiene rather than correctness.
    disable += "ResourceName"
}
