"""Check the Windows packaging task and the published SetupKit runtime."""
import subprocess
import sys
import tomllib
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


@unittest.skipUnless(sys.platform == "win32", "Windows native build")
class WindowsBuildTest(unittest.TestCase):
    def test_maven_setupkit(self):
        with (ROOT / "gradle/libs.versions.toml").open("rb") as catalog:
            version = tomllib.load(catalog)["versions"]["setupkit"]
        cmd = [
            str(ROOT / "gradlew.bat"), "--no-configuration-cache", "--max-workers=2",
            "-Plalilu.enable.native.desktop=true", "-Plalilu.disable.ios.targets=true",
            "-Plmusic.windows.version=1.1.0",
            "help", "--task", ":windowsSetup:packageWindowsInstaller",
            ":composeApp:dependencyInsight", "--configuration", "mingwX64CompileKlibraries",
            "--dependency", "setupkit-runtime",
        ]
        result = subprocess.run(cmd, cwd=ROOT, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, timeout=600)
        log = result.stdout.decode("utf-8", errors="replace")
        self.assertEqual(result.returncode, 0, log[-2500:])
        self.assertIn(":windowsSetup:packageWindowsInstaller", log)
        self.assertIn(f"io.github.cy745.setupkit:setupkit-runtime-mingwx64:{version}", log)
        self.assertNotIn("FAILED", log)
        self.assertNotIn("project :windowsSdk", log)


if __name__ == "__main__":
    unittest.main()
