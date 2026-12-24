"""Exercise the real Gradle tasks with an absent native-desktop checkout."""
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


@unittest.skipUnless(sys.platform == "win32", "Windows native build")
class WindowsBuildTest(unittest.TestCase):
    def test_missing_checkout_only_blocks_windows_tasks(self):
        with tempfile.TemporaryDirectory() as temp:
            cmd = [
                str(ROOT / "gradlew.bat"), "--offline", "--no-configuration-cache",
                "--max-workers=2", "-Plalilu.enable.native.desktop=true",
                "-Plalilu.disable.ios.targets=true", f"-PnativeDesktopDir={temp}",
            ]
            for task, required in [
                (["help"], None),
                ([":composeApp:compileKotlinMingwX64"], "windows/sdk"),
                (["-Plmusic.windows.version=1.0.0", ":windowsSetup:packageWindowsInstaller"], "packaging-plugin"),
            ]:
                with self.subTest(task=task):
                    result = subprocess.run(cmd + task, cwd=ROOT, stdout=subprocess.PIPE,
                                            stderr=subprocess.STDOUT, timeout=360)
                    log = result.stdout.decode("utf-8", errors="replace")
                    if required is None:
                        self.assertEqual(result.returncode, 0, log[-2500:])
                    else:
                        self.assertNotEqual(result.returncode, 0)
                        self.assertIn("native-desktop/" + required, log, log[-2500:])
                        self.assertIn("-PnativeDesktopDir=", log)
                        self.assertNotIn("Unresolved reference", log)


if __name__ == "__main__":
    unittest.main()
