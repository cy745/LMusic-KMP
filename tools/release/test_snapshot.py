from pathlib import Path
import tempfile
import unittest

from snapshot import ReleaseError, stage


class SnapshotTest(unittest.TestCase):
    sha = "da7a0304a51531d0a954bd37ac7f814a3b6d336b"

    def test_downloads_keep_package_bytes_and_extension(self):
        cases = [
            ("windows", "LMusic-1.1.0-Windows-x64-Setup.exe", "Windows-x64-Setup.exe"),
            ("windows-portable", "LMusic-1.1.0-Windows-x64.zip", "Windows-x64-Portable.zip"),
            ("macos", "com.lalilu.lmusic-1.0.0.dmg", "macOS-arm64.dmg"),
            ("android", "androidApp-release.apk", "Android.apk"),
            ("linux", "com.lalilu.lmusic_1.0.0_amd64.deb", "Linux-x64.deb"),
            ("ios", "LMusic-KMP.ipa", "iOS.ipa"),
        ]
        for platform, original, suffix in cases:
            with self.subTest(platform=platform), tempfile.TemporaryDirectory() as directory:
                source = Path(directory)
                (source / original).write_bytes(b"signed package")
                (source / "metadata.json").write_bytes(b"{}")
                target = stage(platform, source, source / "outgoing", self.sha)
                self.assertEqual(target.name, f"LMusic-snapshot-da7a030-{suffix}")
                self.assertEqual(target.read_bytes(), (source / original).read_bytes())
                self.assertEqual(list(target.parent.iterdir()), [target])

    def test_shared_distribution_excludes_update_files_and_old_msi(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory)
            output = source / "outgoing"
            for ext in ("msi", "zip", "json", "md", "apk", "dmg", "deb"):
                (source / f"package.{ext}").write_bytes(b"data")
            with self.assertRaises(ReleaseError):
                stage("windows", source, output, self.sha)
            (source / "setup.exe").write_bytes(b"installer")
            (source / "update.zip").write_bytes(b"internal")
            with self.assertRaises(ReleaseError):
                stage("windows-portable", source, output, self.sha)
            for platform in ("windows", "android", "macos", "linux"):
                stage(platform, source, output, self.sha)
            self.assertEqual({p.suffix for p in output.iterdir()}, {".exe", ".apk", ".dmg", ".deb"})
            with self.assertRaises(ReleaseError):
                stage("windows", source, output, self.sha)

    def test_reject_missing_empty_ambiguous_or_unidentified_package(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory)
            output = source / "outgoing"
            with self.assertRaises(ReleaseError):
                stage("android", source, output, self.sha)
            apk = source / "release.apk"
            apk.touch()
            with self.assertRaises(ReleaseError):
                stage("android", source, output, self.sha)
            apk.write_bytes(b"apk")
            with self.assertRaises(ReleaseError):
                stage("android", source, output, "dev")
            (source / "debug.apk").write_bytes(b"debug")
            with self.assertRaises(ReleaseError):
                stage("android", source, output, self.sha)
            self.assertFalse(output.exists())
