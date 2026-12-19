package com.lalilu.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter

class WindowsMsiPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.tasks.register("packageLMusicMsi", PackageLMusicMsi::class.java) {
            group = "compose desktop"
            description = "Build a Windows MSI that only uninstalls files owned by LMusic."
            dependsOn("createReleaseDistributable")
            image.set(project.layout.buildDirectory.dir("compose/binaries/main-release/app/com.lalilu.lmusic"))
            installer.set(project.layout.projectDirectory.dir("src/windowsInstaller"))
            license.set(project.rootProject.layout.projectDirectory.file("LICENSE"))
            msi.set(project.layout.buildDirectory.file(packageVersion.map { "compose/binaries/main-release/msi/LMusic-$it.msi" }))
        }
    }
}

@DisableCachingByDefault(because = "Each linked MSI has a unique product and package code")
abstract class PackageLMusicMsi @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Input abstract val packageVersion: Property<String>
    @get:InputDirectory abstract val image: DirectoryProperty
    @get:InputDirectory abstract val installer: DirectoryProperty
    @get:InputFile abstract val license: RegularFileProperty
    @get:OutputFile abstract val msi: RegularFileProperty

    @TaskAction
    fun build() {
        val root = image.get().asFile
        check(root.resolve("com.lalilu.lmusic.exe").isFile) { "Missing Windows launcher in $root" }
        val vlc = root.resolve("app/resources/vlc")
        for (name in listOf(
            "libvlc.dll", "libvlccore.dll", "plugins/access/libhttp_plugin.dll",
            "plugins/access/libhttps_plugin.dll", "plugins/access/libimem_plugin.dll"
        )) {
            val file = vlc.resolve(name)
            check(file.isFile && file.length() > 0) { "Missing $file. See docs/windows-installer.md" }
        }
        val manifest = temporaryDir.resolve("Payload.wxs")
        manifest.bufferedWriter().use { writer ->
            val xml = XMLOutputFactory.newFactory().createXMLStreamWriter(writer)
            xml.writeStartElement("Wix")
            xml.writeDefaultNamespace("http://schemas.microsoft.com/wix/2006/wi")
            xml.writeStartElement("Fragment")
            xml.writeStartElement("DirectoryRef")
            xml.writeAttribute("Id", "ApplicationFolder")
            val components = mutableListOf<String>()
            xml.harvest(root, root, components)
            xml.writeEndElement()
            xml.writeStartElement("ComponentGroup")
            xml.writeAttribute("Id", "Payload")
            components.forEach { id ->
                xml.writeEmptyElement("ComponentRef")
                xml.writeAttribute("Id", id)
            }
            xml.writeEndDocument()
            xml.close()
        }
        val rtf = license.get().asFile.readLines().joinToString("\\line\n") {
            it.replace("\\", "\\\\").replace("{", "\\{").replace("}", "\\}")
        }
        temporaryDir.resolve("License.rtf").writeText("{\\rtf1\\ansi\\fs18 $rtf}")
        exec.exec {
            workingDir(temporaryDir)
            commandLine("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-File", installer.file("build-msi.ps1").get().asFile, "-Image", root,
                "-Version", packageVersion.get(), "-Output", msi.get().asFile)
        }
    }

    // Stable component codes are based on the installed path, never the checkout location or build order.
    private fun XMLStreamWriter.harvest(folder: File, root: File, components: MutableList<String>) {
        for (entry in checkNotNull(folder.listFiles()).sortedBy { it.name }) {
            require(!java.nio.file.Files.isSymbolicLink(entry.toPath())) { "Unexpected link in app image: $entry" }
            val relative = entry.relativeTo(root)
            val path = relative.invariantSeparatorsPath.lowercase()
            val guid = UUID.nameUUIDFromBytes("LMusic/$path".toByteArray()).toString()
            val key = guid.replace("-", "")
            if (entry.isDirectory) {
                writeStartElement("Directory")
                writeAttribute("Id", "dir$key")
                writeAttribute("Name", entry.name)
                harvest(entry, root, components)
            } else {
                components += "c$key"
                writeStartElement("Component")
                writeAttribute("Id", "c$key")
                writeAttribute("Guid", guid)
                writeAttribute("Win64", "yes")
                writeEmptyElement("File")
                writeAttribute("Id", "f$key")
                writeAttribute("KeyPath", "yes")
                writeAttribute("Source", relative.path)
            }
            writeEndElement()
        }
    }
}
