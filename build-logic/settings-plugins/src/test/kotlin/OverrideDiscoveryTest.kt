import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OverrideDiscoveryTest {
    @get:Rule val fixture = TemporaryFolder()

    @Test fun discoversModuleAdditionsAndRemovalsWithConfigurationCaching() {
        val root = fixture.root
        root.resolve("settings.gradle.kts").writeText("""
            plugins { id("com.lalilu.target-overrides-discovery") }
            rootProject.name = "discovery-test"
            enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
        """.trimIndent())
        val runner = GradleRunner.create().withProjectDir(root).withPluginClasspath()
            .withArguments("projects", "--configuration-cache", "--offline")
        val projectEntry = Regex("""--- Project '(:override-[^']+)'""")
        fun modules(output: String) = projectEntry.findAll(output).map { it.groupValues[1] }.toSet()

        assertTrue(modules(runner.build().output).isEmpty())
        fun addScript(path: String): File = root.resolve("target-overrides/$path").apply {
            parentFile.mkdirs()
            writeText("")
        }
        addScript("dev.example/demo/1.0.0/build.gradle.kts")
        addScript("dev.example/demo/1.0.0/src/sample/build.gradle.kts")
        val second = addScript("dev-example/demo/1.0.0/build.gradle")
        val discovered = modules(runner.build().output)
        assertEquals(2, discovered.size)
        assertTrue(runner.build().output.contains("Configuration cache entry reused."))

        assertTrue(second.delete())
        val remaining = modules(runner.build().output)
        assertEquals(1, remaining.size)
        assertTrue(discovered.containsAll(remaining))
    }
}
