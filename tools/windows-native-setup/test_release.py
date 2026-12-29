"""Run with python -B -X utf8 tools/windows-native-setup/test_release.py."""
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

from release import build_release, order, parse_changelog, render_notes, ReleaseError


NOTES = """# 更新日志

## [Unreleased]

## [1.0.0] - 2026-12-24 (2026122401)

### 新功能
- [Windows] 示例
- [Mobile] 手机版的变化

## [1.0.0-beta.1] - 2026-12-23 (2026122301)

### 调整
- [Desktop] 调整封面
"""


class ReleaseTest(unittest.TestCase):
    def test_summary_in_embedded_metadata(self):
        notes = NOTES.replace("### 新功能", "### 更新简报\n\n播放体验更新。\n\n### 新功能")
        data = parse_changelog(notes, "1.0.0")
        self.assertEqual(data["summary"], "播放体验更新。")
        self.assertIn("播放体验更新。\n\n### 新功能", render_notes(data))
        self.assertNotIn("summary", parse_changelog(notes, "1.0.0-beta.1"))

    def test_stable_and_beta(self):
        self.assertEqual(parse_changelog(NOTES, "1.0.0")["features"], ["示例"])
        beta = parse_changelog(NOTES, "1.0.0-beta.1")
        self.assertEqual(beta["build"], 2026122301)
        self.assertEqual(beta["changes"], ["调整封面"])
        versions = ["1.0.0-beta.2", "1.0.0-beta.10", "1.0.0", "1.0.1", "1.1.0", "1.10.0"]
        self.assertEqual(sorted(reversed(versions), key=order), versions)

    def test_snapshot_metadata(self):
        with patch.dict("os.environ", LMUSIC_SNAPSHOT_BUILD="2026122501"):
            data = parse_changelog(NOTES, "1.0.0")
            self.assertEqual((data["build"], data["date"]), (2026122501, "2026-12-25"))
        for invalid in ("2026122401", "2026122500", "2026123201"):
            with patch.dict("os.environ", LMUSIC_SNAPSHOT_BUILD=invalid), self.assertRaises(ValueError):
                parse_changelog(NOTES, "1.0.0")

    def test_invalid_names(self):
        for name in ("2026122401", "1.0", "01.0.0", "1.0.0-beta.0", "1.0.0-alpha.1", "1.0.0-beta.01"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                parse_changelog(NOTES.replace("1.0.0]", name + "]"), name)

    def test_order_and_dates(self):
        for text in (NOTES.replace("-beta.1", ""), NOTES.replace("1.0.0-beta.1", "1.0.1"),
                     NOTES.replace("2026122301", "2026122401").replace("12-23", "12-24"),
                     NOTES.replace("2026122301", "2026122402").replace("12-23", "12-24"),
                     NOTES.replace("12-23", "12-24"), NOTES.replace("12-23", "02-30")):
            with self.subTest(text=text), self.assertRaises(ValueError):
                parse_changelog(text, "1.0.0")

    def test_notes_validation(self):
        for body in ("", "- ", "示例", "### 调整\n- [All] 示例", "- [All] 示例\n### 新功能\n- [All] 重复",
                     "- [All] 示例\n### 其他", "- [Windows] 🙂" + "字"*499, "- [All] 多\n"*51):
            with self.subTest(body=body[:20]), self.assertRaises(ReleaseError):
                parse_changelog(NOTES.replace("- [Windows] 示例\n- [Mobile] 手机版的变化", body), "1.0.0")

    def test_missing_version(self):
        with self.assertRaises(ReleaseError):
            parse_changelog(NOTES, "1.0.1")

    def test_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            out = base / "output"
            (base / "CHANGELOG.md").write_text(NOTES, encoding="utf8")
            (base / "LMusic-Setup-x64.exe").write_bytes(b"test")
            for header in ("other|2026122401|1.0.0", "com.lalilu.lmusic|2026122402|1.0.0",
                           "com.lalilu.lmusic|2026122401|1.0.1", "com.lalilu.lmusic|2026122401|1.0.0"):
                with zipfile.ZipFile(base / "update.zip", "w") as z:
                    z.writestr("nd-manifest", header + "\n")
                    for name in ("Player.exe", "data.kres", "icudtl.dat", "skiko-windows-x64.dll",
                                 "tag.dll", "tag_c.dll", "z.dll", "vlc/libvlc.dll", "vlc/libvlccore.dll",
                                 "msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll"):
                        z.writestr(name, b"test")
                if header != "com.lalilu.lmusic|2026122401|1.0.0":
                    with self.assertRaises(ReleaseError):
                        build_release("1.0.0", base, out)
                    self.assertFalse(out.exists())
            build_release("1.0.0", base, out)
            data = json.loads((out / "lmusic-windows-x64.json").read_text(encoding="utf8"))
            archive = (out / "LMusic-1.0.0-Windows-x64.zip").read_bytes()
            self.assertIs(data["portable"], True)
            self.assertEqual(len(list(out.glob("*.zip"))), 1)
            with zipfile.ZipFile(base / "update.zip", "a") as z:
                z.writestr("update.zip", b"nested")
            with self.assertRaisesRegex(ReleaseError, "update.zip"):
                build_release("1.0.0", base, out)
            with zipfile.ZipFile(base / "update.zip", "w") as z:
                z.writestr("nd-manifest", header + "\n")
            with self.assertRaisesRegex(ReleaseError, "Player.exe"):
                build_release("1.0.0", base, out)
            self.assertEqual(data["sha256"], hashlib.sha256(archive).hexdigest())
            self.assertEqual(data["size"], len(archive))
            self.assertEqual((out / "LMusic-1.0.0-Windows-x64-Setup.exe").read_bytes(), b"test")
            notes = (out / "notes.md").read_text(encoding="utf8")
            self.assertIn("示例", notes)
            self.assertNotIn("手机版", notes)
            self.assertNotIn("调整封面", notes)


if __name__ == "__main__":
    unittest.main()
