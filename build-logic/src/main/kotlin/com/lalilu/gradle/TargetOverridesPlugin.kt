package com.lalilu.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.*
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.presetName
import javax.inject.Inject

/** Each included project under target-overrides/<group>/<artifact>/<version> supplies native variants. */
class TargetOverridesPlugin : Plugin<Project> {
    override fun apply(root: Project) {
        require(root == root.rootProject) { "Apply com.lalilu.target-overrides to the root project once" }
        val directory = root.file("target-overrides")
        val rules = mutableListOf<OverrideRule>()
        val nativeTarget = Attribute.of("org.jetbrains.kotlin.native.target", String::class.java)
        for (provider in root.subprojects) {
            if (!provider.projectDir.startsWith(directory)) continue
            val parts = provider.projectDir.relativeTo(directory).invariantSeparatorsPath.split('/')
            require(parts.size == 3) { "Expected target-overrides/<group>/<artifact>/<version>: ${provider.projectDir}" }
            val coordinate = parts.joinToString(":")
            val targets = KonanTarget.predefinedTargets.values.filter { provider.file("src/${it.presetName}Main/kotlin").isDirectory }
            require(targets.isNotEmpty()) { "No native target directories for $coordinate" }
            for (target in targets) rules.add(OverrideRule(coordinate, target.name, provider.path))
            configureProvider(provider, coordinate)
        }

        if (rules.isEmpty()) return
        val groups = rules.map { it.coordinate.substringBefore(':') }.toSet()
        for (consumer in root.allprojects) {
            consumer.configurations.configureEach {
                // KGP sets target attributes after creating the configuration, also for tests and link tasks.
                val consumerAttributes = attributes
                resolutionStrategy.dependencySubstitution {
                    val substitutions = rules.associate { (coordinate, target, path) -> (coordinate to target) to project(path) }
                    all {
                        val selector = requested as? ModuleComponentSelector ?: return@all
                        if (selector.group !in groups) return@all
                        val target = consumerAttributes.getAttribute(nativeTarget) ?: return@all
                        substitutions["${selector.group}:${selector.module}:${selector.version}" to target]?.let {
                            useTarget(it, "Local sources for $target")
                        }
                    }
                }
            }
        }
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    private fun configureProvider(provider: Project, coordinate: String) {
        provider.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kotlin = provider.extensions.getByType<KotlinMultiplatformExtension>()
            val sources = provider.configurations.create("upstreamCommonSources") {
                isCanBeConsumed = false
                isCanBeResolved = true
                isTransitive = false
            }
            provider.dependencies.add(sources.name, "$coordinate:sources@jar")
            val extract = provider.tasks.register<ExtractCommonSources>("extractUpstreamCommonSources") {
                archive.set(provider.layout.file(sources.elements.map { it.single().asFile }))
                destination.set(provider.layout.buildDirectory.dir("upstream-sources"))
            }
            kotlin.sourceSets.getByName("commonMain").generatedKotlin.srcDir(extract.flatMap { it.destination.dir("commonMain") })
            provider.tasks.matching { it.name == "prepareKotlinIdeaImport" }.configureEach {
                dependsOn(extract)
            }
            kotlin.targets.withType<KotlinNativeTarget>().all {
                val localSources = provider.file("src/${konanTarget.presetName}Main/kotlin")
                require(localSources.isDirectory) { "Missing ${localSources.path} for $coordinate" }
                compilations.getByName("main").apply {
                    defaultSourceSet.kotlin.srcDir(localSources)
                    compileTaskProvider.configure {
                        compilerOptions.moduleName.set(coordinate.substringBeforeLast(':'))
                    }
                }
            }
        }
    }

    private data class OverrideRule(val coordinate: String, val target: String, val path: String)
}

/** Attach selected source sets from the pinned Maven sources JAR to a local source set. */
@OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
fun Project.includeUpstreamSources(destination: KotlinSourceSet, vararg names: String) {
    val extraction = tasks.named<ExtractCommonSources>("extractUpstreamCommonSources") {
        sourceSetNames.addAll(names.toList())
    }
    for (name in names) {
        destination.generatedKotlin.srcDir(extraction.flatMap { it.destination.dir(name) })
    }
}

@CacheableTask
abstract class ExtractCommonSources : DefaultTask() {
    @get:Input abstract val sourceSetNames: SetProperty<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val archive: RegularFileProperty
    @get:OutputDirectory abstract val destination: DirectoryProperty
    @get:Inject abstract val archives: ArchiveOperations
    @get:Inject abstract val files: FileSystemOperations

    init {
        sourceSetNames.add("commonMain")
    }

    @TaskAction
    fun extract() {
        val tree = archives.zipTree(archive)
        val sourceSets = sourceSetNames.get().map { name ->
            tree.matching { include("$name/**/*.kt") }.also {
                require(!it.isEmpty) { "No $name Kotlin sources in ${archive.get().asFile.name}" }
            }
        }
        files.sync {
            from(sourceSets)
            into(destination)
        }
    }
}
