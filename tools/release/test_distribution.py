import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile

from changelog import ReleaseError
from distribution import PACKAGES, assemble, latest, sha256
import publish

LOG = """# 更新日志

## [Unreleased]

## [1.2.0-beta.1] - 2026-12-24 (2026122401)

### 调整
- [Android, Web] 保留播放位置。
"""
ORIGIN = "https://downloads.example.com"


class DistributionTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.source = Path(temp.name)
        self.out = self.source / "out"
        self.info = latest(LOG, "v1.2.0-beta.1")
        for key, (platform, suffix) in PACKAGES.items():
            path = self.source / platform / f"LMusic-1.2.0-beta.1-{suffix}"
            path.parent.mkdir(exist_ok=True)
            if key == "windows-x64-update":
                self.update = path
                with zipfile.ZipFile(path, "w") as archive:
                    archive.writestr("nd-manifest", "com.lalilu.lmusic|2026122401|1.2.0-beta.1\n")
                self.write_metadata()
            else:
                path.write_bytes(key.encode())

    def write_metadata(self):
        win = dict(self.info, size=self.update.stat().st_size, sha256=sha256(self.update))
        self.update.with_name("lmusic-windows-x64.json").write_bytes(json.dumps(win).encode())

    def bundle(self):
        return assemble(self.info, self.source, self.out, ORIGIN)

    def test_dual_downloads_and_scope(self):
        (self.source / "android/extra").write_bytes(b"ignored")
        info = self.bundle()
        self.assertEqual(json.loads((self.out / "latest.json").read_bytes()), info)
        self.assertEqual(len(list(self.out.iterdir())), len(PACKAGES) + 2)
        notes = (self.out / "notes.md").read_text("utf8")
        self.assertIn("[Android, Web] 保留播放位置。", notes)
        self.assertIn("[Code signing policy](https://github.com/cy745/LMusic-KMP/blob/v1.2.0-beta.1/CODE_SIGNING.md)", notes)
        self.assertEqual(info["affectedPlatforms"], ["android", "web"])
        self.assertEqual(set(info["assets"]), {"windows-x64", "windows-x64-update", "android", "macos-arm64", "linux-x64"})
        for asset in info["assets"].values():
            self.assertEqual(asset["cloudflare"], f"{ORIGIN}/releases/1.2.0-beta.1/{asset['name']}")
            self.assertTrue(asset["github"].endswith("/releases/download/v1.2.0-beta.1/" + asset["name"]))
            self.assertEqual(asset["sha256"], sha256(self.out / asset["name"]))

    def test_snapshot_rejects_archived_windows_package(self):
        with patch("distribution.snapshot_build", return_value=2026122501):
            self.info = latest(LOG, None, snapshot=True)
        self.assertEqual(self.info["date"], "2026-12-25")
        self.assertEqual(self.info["build"], 2026122501)
        self.assertEqual(latest(LOG, None)["build"], 2026122401)
        with self.assertRaisesRegex(ReleaseError, "Windows"):
            self.bundle()

    def test_wrong_tag_or_missing_package(self):
        with self.assertRaises(ReleaseError):
            latest(LOG, "v1.2.0")
        self.update.unlink()
        with self.assertRaises(ReleaseError):
            self.bundle()

    def test_pending_changes_only_allow_preview(self):
        log = LOG.replace("[Unreleased]", "[Unreleased]\n\n### 调整\n- [Web] 调整间距。")
        self.assertEqual(latest(log, None), self.info)
        with self.assertRaisesRegex(ReleaseError, "Unreleased"):
            latest(log, "v1.2.0-beta.1")

    def test_windows_digest_and_internal_version(self):
        with zipfile.ZipFile(self.update, "w") as archive:
            archive.writestr("nd-manifest", "com.lalilu.lmusic|2026122401|1.2.0\n")
        with self.assertRaisesRegex(ReleaseError, "构建清单"):
            self.bundle()
        self.write_metadata()
        with self.assertRaisesRegex(ReleaseError, "归档版本"):
            self.bundle()

    @patch("publish.gh")
    @patch("publish.github")
    def test_only_github_including_manifest(self, github, gh):
        info = self.bundle()
        gh.return_value = '[[{"tag_name":"snapshot","draft":false},{"tag_name":"v2.0.0","draft":true}]]'
        publish.publish(info, self.out)
        files = {item["name"]: item["sha256"] for item in info["assets"].values()}
        files["latest.json"] = sha256(self.out / "latest.json")
        github.assert_called_once_with("v1.2.0-beta.1", files, self.out / "notes.md", True)

    @patch("publish.gh")
    def test_no_version_or_build_rollback(self, gh):
        gh.return_value = '[[],[{"tag_name":"v1.2.0","draft":false}]]'
        with self.assertRaisesRegex(ReleaseError, "回退"):
            publish.check_previous(self.info)
        older = '[[{"tag_name":"v1.1.9","draft":false}]]'
        gh.side_effect = [older, '{"version":"1.1.9","build":2026122401}',
                          older, '{"version":"1.1.9","build":2026122301}']
        with self.assertRaisesRegex(ReleaseError, "构建号"):
            publish.check_previous(self.info)
        publish.check_previous(self.info)

    @patch("publish.gh")
    def test_public_retry_never_overwrites(self, gh):
        view = '{"databaseId":1,"isDraft":false,"isPrerelease":true}'
        assets = '[{"name":"test","digest":"sha256:abc"}]'
        gh.side_effect = [view, assets, view, "[]"]
        publish.github("v1.2.0-beta.1", {"test": "abc"}, self.out / "notes.md", True)
        with self.assertRaisesRegex(ReleaseError, "不完整"):
            publish.github("v1.2.0-beta.1", {"test": "abc"}, self.out / "notes.md", True)
        self.assertEqual(gh.call_count, 4)

    @patch("publish.subprocess.check_output")
    def test_github_draft_and_digest(self, gh):
        view = '{"databaseId":1,"isDraft":true,"isPrerelease":false}'
        assets = '[{"name":"test","digest":"sha256:abc"}]'
        gh.side_effect = [subprocess.CalledProcessError(1, "gh"), "", view, "[]", "", assets, ""]
        publish.github("v1.0.0", {"test": "abc"}, self.out / "notes.md", False)
        self.assertIn("--latest", gh.call_args.args[0])
        gh.side_effect = [view, assets]
        with self.assertRaises(ReleaseError):
            publish.github("v1.0.0", {"test": "def"}, self.out / "notes.md", False)
