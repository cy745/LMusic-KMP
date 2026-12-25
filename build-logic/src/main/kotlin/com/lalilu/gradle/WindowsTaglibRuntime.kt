package com.lalilu.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import java.io.File
import java.nio.file.Files

/** Track just the packaged files. The linker and graphics runtime share the output directory. */
abstract class StageWindowsTaglib : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val runtimeFiles: ConfigurableFileCollection

    @get:Internal abstract val binaryDirectory: DirectoryProperty

    private fun destination(file: File): File {
        val dir = binaryDirectory.get().asFile
        return if (file.extension == "dll") dir.resolve(file.name) else dir.resolve("licenses/taglib/${file.name}")
    }

    @get:OutputFiles val packagedFiles: List<File> get() = runtimeFiles.files.map(::destination)

    @TaskAction
    fun stage() {
        for (source in runtimeFiles) {
            val target = destination(source)
            if (target.isFile && Files.mismatch(source.toPath(), target.toPath()) == -1L) continue
            target.parentFile.mkdirs()
            source.copyTo(target, overwrite = true)
        }
    }
}

fun Project.stageWindowsTaglibRuntime(target: KotlinNativeTarget) {
    val runtime = rootProject.fileTree("lmedia/lmedia-core/src/nativeInterop/taglib/mingwX64") {
        include("bin/*.dll", "licenses/*.txt")
    }
    target.binaries.configureEach {
        val binaryDir = outputDirectory
        val stage = tasks.register<StageWindowsTaglib>("stageTaglibFor${name.replaceFirstChar { it.uppercase() }}") {
            runtimeFiles.from(runtime)
            binaryDirectory.set(binaryDir)
        }
        linkTaskProvider.configure { dependsOn(stage) }
    }
}
