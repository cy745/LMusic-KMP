plugins { id("com.lalilu.native.desktop") }

val version = providers.gradleProperty("lmusic.windows.version")
val buildId = providers.exec {
    commandLine("python", "-X", "utf8", file("release.py"), version.get(), "--metadata", rootProject.file("CHANGELOG.md"))
}.standardOutput.asText.map { (groovy.json.JsonSlurper().parseText(it) as Map<*, *>)["build"].toString().toLong() }
val player = rootProject.layout.projectDirectory.dir("composeApp/build/bin/mingwX64/releaseExecutable")
nativeDesktop {
    application {
        id.set("com.lalilu.lmusic")
        displayName.set("LMusic")
        versionName.set(version)
        buildNumber.set(buildId)
        downloadPage.set("https://github.com/cy745/LMusic-KMP/releases")
    }
    windows {
        executable.set("LMusic.exe")
        icon.set(rootProject.file("androidApp/src/main/res/mipmap-xxxhdpi/ic_launcher.png"))
        banner.set(file("banner.png"))
        publisher.set("LMusic")
        folder.set("LMusic")
        installHint.set("仅为当前用户安装，已有曲库和设置会保留。")
        uninstallHint.set("曲库、歌单与个人设置会保留。")
        accent.set("#86D9E3")
        database.set("LMusic/db/native/com.lalilu.lmusic.impl.LMusicDatabase.db")
        runtimeDirectory.set(player)
        runtimeSha256.set("a5d516b4115f1c0ed6681bc6ca15a5c16c32f41cd5b48d42e036500b68e8c32f")
    }
    entryFile.set(player.file("composeApp.exe"))
}
tasks.named("packageWindowsInstaller") {
    dependsOn(
        ":composeApp:linkReleaseExecutableMingwX64",
        ":composeApp:packageReleaseComposeResourcesMingwX64",
        ":composeApp:stageTaglibForReleaseExecutable",
        ":composeApp:stageVlcForReleaseExecutable",
        ":composeApp:provisionSkikoIcuReleaseMingwX64",
        ":composeApp:provisionSkikoDllReleaseMingwX64"
    )
}
