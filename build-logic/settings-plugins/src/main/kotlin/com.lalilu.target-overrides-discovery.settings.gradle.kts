import java.security.MessageDigest

val overrides = layout.settingsDirectory.dir("target-overrides")
val modules = providers.of(OverrideModulePaths::class) { parameters.directory.set(overrides) }

for (coordinate in modules.get()) {
    // Gradle's type-safe project accessors normalize punctuation. Keep distinct Maven coordinates distinct.
    val label = coordinate.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-')
    val suffix = MessageDigest.getInstance("SHA-256").digest(coordinate.toByteArray()).toHexString().take(12)
    val path = ":override-$label-$suffix"
    include(path)
    project(path).projectDir = overrides.dir(coordinate).asFile
}

// The set of module paths is a configuration input, even when the overrides directory is initially absent.
abstract class OverrideModulePaths : ValueSource<List<String>, OverrideModulePaths.Parameters> {
    interface Parameters : ValueSourceParameters {
        val directory: DirectoryProperty
    }

    override fun obtain(): List<String> {
        val directory = parameters.directory.get()
        val scripts = directory.asFileTree.matching { include("*/*/*/build.gradle.kts", "*/*/*/build.gradle") }
        return scripts.files.map { it.parentFile.relativeTo(directory.asFile).invariantSeparatorsPath }.distinct().sorted()
    }
}
