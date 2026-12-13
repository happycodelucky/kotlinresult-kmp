/*
 * kotlinresult — root build script.
 *
 * Plugins are declared here with `apply false`; they're applied in :kotlinresult and
 * :kotlinresult-testing (mostly via the `kotlinresult.kmp-library` convention
 * plugin). This keeps `gradle/libs.versions.toml` as the single source of truth
 * for versions (CLAUDE.md §3).
 */

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.skie) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false

    // Dokka v2: Kotlin API doc generator. Produces HTML for the public API of
    // every source set. The HTML is copied into docs/api/ for mkdocs to bundle.
    alias(libs.plugins.dokka)
}

allprojects {
    group = "com.happycodelucky.kotlinresult"
    // `version` lives in gradle.properties: the last version released from
    // main, bumped only by the release PR (scripts/changeset.py). CI stamps
    // non-release builds with `-Pversion=…-ci.N`; a pre-release passes its own
    // `-Pversion`. Nothing ever writes an override back.
    version = providers.gradleProperty("version").get()
}

subprojects {
    // ktlint + detekt wire onto the library convention plugin — i.e. onto the
    // published library modules only (CLAUDE.md §3). The sample apps
    // (`:androidApp`, `:jvm-cli`, `:apple-consumer`) are demo scaffolding, not
    // shipped code, and are intentionally excluded from Kotlin lint and from
    // CI's check task.
    pluginManager.withPlugin("kotlinresult.kmp-library") {
        apply(plugin = "org.jlleitschuh.gradle.ktlint")
        apply(plugin = "io.gitlab.arturbosch.detekt")
    }

    plugins.withId("org.jlleitschuh.gradle.ktlint") {
        configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
            version.set(libs.versions.ktlint.cli.get())
            android.set(false)
            outputToConsole.set(true)
            ignoreFailures.set(false)
            filter {
                exclude { element -> element.file.path.contains("/build/generated/") }
                exclude("**/build/**")
                exclude("**/generated/**")
            }
        }

        tasks.withType<org.jlleitschuh.gradle.ktlint.tasks.BaseKtLintCheckTask>().configureEach {
            exclude { element -> element.file.path.contains("/build/generated/") }
        }
    }

    plugins.withId("io.gitlab.arturbosch.detekt") {
        configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
            buildUponDefaultConfig = true
            // Project overrides layered on the defaults live in config/detekt.
            config.setFrom(rootProject.files("config/detekt/detekt.yml"))
            // detekt's default source resolution only knows JVM layouts
            // (src/main/kotlin); point it at the module root so every KMP source
            // set (commonMain, appleMain, jvmMain, androidHostTest, …) is
            // scanned. The task filters to *.kt, and build/ output is excluded.
            source.setFrom(files("src"))
        }
    }
}

// Apply Dokka to the published modules and aggregate into docs/api/.
dokka {
    moduleName.set("KotlinResult")
}

dependencies {
    // Aggregate Dokka HTML from the published modules into the root build
    // (Dokka v2 pattern). `:kotlinresult-testing` is a public-API module too — consumers
    // writing tests want its fakes documented next to the main library.
    dokka(project(":kotlinresult"))
    dokka(project(":kotlinresult-testing"))
}

/**
 * Copies Dokka v2 HTML output into docs/api/, where mkdocs picks it up.
 *
 * The aggregated HTML lives at build/dokka/html after
 * dokkaGeneratePublicationHtml. mkdocs looks at docs/api/ when it builds the
 * site; CI runs Dokka before mkdocs.
 */
tasks.register<Copy>("copyDokkaToDocs") {
    group = "documentation"
    description = "Copies aggregated Dokka HTML into docs/api/ for mkdocs."

    dependsOn("dokkaGeneratePublicationHtml")
    from(layout.buildDirectory.dir("dokka/html"))
    into(layout.projectDirectory.dir("docs/api"))
}
