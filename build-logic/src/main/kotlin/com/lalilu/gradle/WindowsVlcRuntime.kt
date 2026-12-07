package com.lalilu.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.Exec
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import java.nio.file.Files

fun Project.stageWindowsVlcRuntime(target: KotlinNativeTarget) {
    val archive = rootProject.file("lplayer/src/nativeInterop/mingwX64/vlc/libvlc-3.0.21-windows-x64-audio.tar.gz")
    target.binaries.configureEach {
        val binaryDir = outputDirectory
        val stage = tasks.register<Exec>("stageVlcFor${name.replaceFirstChar { it.uppercase() }}") {
            inputs.file(archive)
            val installed = binaryDir.resolve("vlc")
            val extracted = temporaryDir.resolve("vlc")
            val previous = temporaryDir.resolve("previous")
            outputs.dir(installed)
            doFirst {
                binaryDir.mkdirs()
                if (previous.exists() && !installed.exists()) {
                    Files.move(previous.toPath(), installed.toPath())
                }
                check(extracted.deleteRecursively() && previous.deleteRecursively()) {
                    "Could not clear the temporary VLC staging directory"
                }
            }
            // plugins.dat records DLL modification times. Extract first and move the directory intact.
            commandLine("tar", "-xzf", archive.absolutePath, "-C", temporaryDir.absolutePath)
            doLast {
                if (installed.exists()) Files.move(installed.toPath(), previous.toPath())
                try {
                    Files.move(extracted.toPath(), installed.toPath())
                } catch (failure: Exception) {
                    if (previous.exists()) Files.move(previous.toPath(), installed.toPath())
                    throw failure
                }
                previous.deleteRecursively()
            }
        }
        linkTaskProvider.configure { dependsOn(stage) }
    }
}
