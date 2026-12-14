package tech.annexflow.lvm.blueprint.publish

import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPom
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.tasks.GenerateMavenPom
import org.gradle.plugins.signing.Sign
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.plugin.KotlinPublicationFormat
import tech.annexflow.lvm.blueprint.common.LvmDefaults
import tech.annexflow.lvm.blueprint.common.LvmKeys
import tech.annexflow.lvm.blueprint.common.LvmValueParsing
import tech.annexflow.lvm.blueprint.common.LvmValues
import tech.annexflow.lvm.blueprint.common.lvm
import tech.annexflow.lvm.blueprint.common.lvmReport
import tech.annexflow.lvm.blueprint.common.reportModuleValue
import tech.annexflow.lvm.blueprint.common.reportPlugin
import tech.annexflow.lvm.blueprint.common.requireMinimumGradle

/**
 * Publishing to Maven Central with vanniktech's plugin: the artifact ID, the POM from `lvm { publish { } }`, signing
 * and Kotlin's ABI validation.
 */
class LvmPublishPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        requireMinimumGradle()
        val values = LvmValues(project)
        // vanniktech takes the artifact ID as a plain string, so its build-wide prefix is read when the plugin is applied.
        val artifactId = values.raw(LvmKeys.PUBLISH_ARTIFACT_ID_PREFIX)
            .getOrElse(LvmDefaults.PUBLISH_ARTIFACT_ID_PREFIX) + project.name
        val section = project.lvm.extensions.create("publish", PublishSection::class.java)
        section.applyConventions(project, values, artifactId)
        reportPublication(project, values, section, artifactId)

        project.pluginManager.apply("com.vanniktech.maven.publish")
        val publishing = project.extensions.getByType(MavenPublishBaseExtension::class.java)
        publishing.coordinates(artifactId = artifactId)
        // vanniktech's own Gradle properties may have set these up already, and it allows each only once.
        if ("publishToMavenCentral" !in project.tasks.names) publishing.publishToMavenCentral(automaticRelease = false)
        if (!project.pluginManager.hasPlugin("signing")) publishing.signAllPublications()
        val signing = section.signing
        project.tasks.withType(Sign::class.java).configureEach {
            onlyIf("lvm.publish.signing is true") { signing.get() }
        }
        publishing.pom { configure(section) }
        requirePomFields(project, section)

        // The klib of common code is named after archivesName, so it gets the artifact ID too.
        project.pluginManager.withPlugin("base") {
            project.extensions.getByType(BasePluginExtension::class.java).archivesName.set(artifactId)
        }
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            configureKotlinArchive(project, section.kotlinArchive)
        }
        // Kotlin turns ABI validation on when abiValidation is first configured, so the switch is read here.
        if (values.boolean(LvmKeys.PUBLISH_ABI_ENABLED, LvmDefaults.PUBLISH_ABI_ENABLED).get()) {
            project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") { configureAbi(project, values, section.abi) }
            project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") { configureAbi(project, values, section.abi) }
        }
    }

    /** Sets the build-wide values as conventions of the section, and adds each value to the module's report. */
    private fun PublishSection.applyConventions(project: Project, values: LvmValues, artifactId: String) {
        fun <T : Any> convention(key: String, property: Property<T>, buildWide: Provider<T>) {
            property.convention(buildWide)
            values.report(key, property, buildWide)
        }
        name.convention(artifactId)
        project.reportModuleValue("publish.name", name, project.provider { artifactId })
        convention(LvmKeys.PUBLISH_DESCRIPTION, description, values.raw(LvmKeys.PUBLISH_DESCRIPTION))
        convention(LvmKeys.PUBLISH_URL, url, values.raw(LvmKeys.PUBLISH_URL))
        convention(LvmKeys.PUBLISH_SIGNING, signing, values.boolean(LvmKeys.PUBLISH_SIGNING, LvmDefaults.PUBLISH_SIGNING))
        val nativeKotlinArchive = project.providers.gradleProperty("kotlin.publicationFormat")
            .map { it.trim() == "KOTLIN_ARCHIVE" }
        val buildWideKotlinArchive = values.raw(LvmKeys.PUBLISH_KOTLIN_ARCHIVE)
            .map { LvmValueParsing.boolean(LvmKeys.PUBLISH_KOTLIN_ARCHIVE, it) }
            .orElse(nativeKotlinArchive)
            .orElse(LvmDefaults.PUBLISH_KOTLIN_ARCHIVE)
        convention(LvmKeys.PUBLISH_KOTLIN_ARCHIVE, kotlinArchive, buildWideKotlinArchive)
        convention(LvmKeys.PUBLISH_LICENSE_NAME, license.name, values.raw(LvmKeys.PUBLISH_LICENSE_NAME))
        convention(LvmKeys.PUBLISH_LICENSE_URL, license.url, values.raw(LvmKeys.PUBLISH_LICENSE_URL))
        convention(LvmKeys.PUBLISH_DEVELOPER_ID, developer.id, values.raw(LvmKeys.PUBLISH_DEVELOPER_ID))
        convention(LvmKeys.PUBLISH_DEVELOPER_NAME, developer.name, values.raw(LvmKeys.PUBLISH_DEVELOPER_NAME))
        convention(LvmKeys.PUBLISH_DEVELOPER_URL, developer.url, values.raw(LvmKeys.PUBLISH_DEVELOPER_URL))
        convention(LvmKeys.PUBLISH_SCM_URL, scm.url, values.raw(LvmKeys.PUBLISH_SCM_URL).orElse(url))
        convention(
            LvmKeys.PUBLISH_SCM_CONNECTION,
            scm.connection,
            values.raw(LvmKeys.PUBLISH_SCM_CONNECTION).orElse(scm.url.map { "scm:git:$it.git" }),
        )
        convention(
            LvmKeys.PUBLISH_SCM_DEVELOPER_CONNECTION,
            scm.developerConnection,
            values.raw(LvmKeys.PUBLISH_SCM_DEVELOPER_CONNECTION).orElse(scm.connection),
        )
    }

    /** Adds the plugin, the build-wide values that only settings and Gradle properties set, and the coordinates to the report. */
    private fun reportPublication(project: Project, values: LvmValues, section: PublishSection, artifactId: String) {
        project.reportPlugin("tech.annexflow.lvm.publish")
        val prefix = values.raw(LvmKeys.PUBLISH_ARTIFACT_ID_PREFIX).orElse(LvmDefaults.PUBLISH_ARTIFACT_ID_PREFIX)
        values.report(LvmKeys.PUBLISH_ARTIFACT_ID_PREFIX, prefix, prefix)
        val abiEnabled = values.boolean(LvmKeys.PUBLISH_ABI_ENABLED, LvmDefaults.PUBLISH_ABI_ENABLED)
        values.report(LvmKeys.PUBLISH_ABI_ENABLED, abiEnabled, abiEnabled)
        val excludedNames = values.list(LvmKeys.PUBLISH_ABI_EXCLUDED_NAMES, LvmDefaults.PUBLISH_ABI_EXCLUDED_NAMES)
        values.report(
            LvmKeys.PUBLISH_ABI_EXCLUDED_NAMES,
            excludedNames.zip(section.abi.excludedNames) { buildWide, module -> buildWide + module },
            excludedNames,
        )
        val excludedAnnotations = values.list(LvmKeys.PUBLISH_ABI_EXCLUDED_ANNOTATIONS, LvmDefaults.PUBLISH_ABI_EXCLUDED_ANNOTATIONS)
        values.report(
            LvmKeys.PUBLISH_ABI_EXCLUDED_ANNOTATIONS,
            excludedAnnotations.zip(section.abi.excludedAnnotations) { buildWide, module -> buildWide + module },
            excludedAnnotations,
        )
        // vanniktech's plugin may take the group and version from its own Gradle properties rather than the project's,
        // and the build script sets them after the plugin is applied, so they come from a publication once it has run.
        val coordinates = project.provider {
            val publication = project.extensions.getByType(PublishingExtension::class.java)
                .publications.withType(MavenPublication::class.java).firstOrNull()
            linkedMapOf(
                "group" to (publication?.groupId ?: project.group.toString()),
                "artifactId" to artifactId,
                "version" to (publication?.version ?: project.version.toString()),
            )
        }
        project.lvmReport { fields.put("publication", coordinates) }
    }

    private fun MavenPom.configure(section: PublishSection) {
        name.set(section.name)
        description.set(section.description)
        url.set(section.url)
        licenses {
            license {
                name.set(section.license.name)
                url.set(section.license.url)
            }
        }
        developers {
            developer {
                id.set(section.developer.id)
                name.set(section.developer.name)
                url.set(section.developer.url)
            }
        }
        scm {
            url.set(section.scm.url)
            connection.set(section.scm.connection)
            developerConnection.set(section.scm.developerConnection)
        }
    }

    // Maven Central rejects a POM without these, but only after the upload; failing here says what to set.
    private fun requirePomFields(project: Project, section: PublishSection) {
        val required: List<Pair<String, Provider<String>>> = listOf(
            LvmKeys.PUBLISH_DESCRIPTION to section.description,
            LvmKeys.PUBLISH_URL to section.url,
            LvmKeys.PUBLISH_LICENSE_NAME to section.license.name,
            LvmKeys.PUBLISH_LICENSE_URL to section.license.url,
            LvmKeys.PUBLISH_DEVELOPER_ID to section.developer.id,
            LvmKeys.PUBLISH_DEVELOPER_NAME to section.developer.name,
        )
        val missing = project.providers.provider { required.filterNot { (_, value) -> value.isPresent }.map { it.first } }
        val path = project.path
        project.tasks.withType(GenerateMavenPom::class.java).configureEach {
            doFirst {
                val keys = missing.get()
                check(keys.isEmpty()) {
                    "The POM of $path needs ${keys.joinToString { "lvm.$it" }}: set them in lvm { publish { } } of " +
                        "settings.gradle.kts or of the module."
                }
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun configureKotlinArchive(project: Project, kotlinArchive: Property<Boolean>) {
        project.extensions.configure(KotlinMultiplatformExtension::class.java) {
            publishing.publicationFormat.convention(
                kotlinArchive.map { enabled ->
                    if (enabled) KotlinPublicationFormat.KOTLIN_ARCHIVE
                    else KotlinPublicationFormat.LEGACY_MULTIPLE_PUBLICATIONS
                },
            )
        }
    }

    @OptIn(ExperimentalAbiValidation::class)
    private fun configureAbi(project: Project, values: LvmValues, abi: AbiValidation) {
        val names = values.list(LvmKeys.PUBLISH_ABI_EXCLUDED_NAMES, LvmDefaults.PUBLISH_ABI_EXCLUDED_NAMES)
            .zip(abi.excludedNames) { buildWide, module -> buildWide + module }
        val annotations = values.list(LvmKeys.PUBLISH_ABI_EXCLUDED_ANNOTATIONS, LvmDefaults.PUBLISH_ABI_EXCLUDED_ANNOTATIONS)
            .zip(abi.excludedAnnotations) { buildWide, module -> buildWide + module }
        project.extensions.configure(KotlinProjectExtension::class.java) {
            abiValidation {
                filters {
                    exclude {
                        byNames.addAll(names)
                        annotatedWith.addAll(annotations)
                    }
                }
            }
        }
    }
}
