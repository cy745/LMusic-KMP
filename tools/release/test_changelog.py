from datetime import date
from pathlib import Path
import os
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

from changelog import ReleaseError, check_changes, metadata, parse, platforms, prepare, snapshot_build


BASE = """# 更新日志

## [Unreleased]

## [1.0.0] - 2026-12-24 (2026122401)

### 调整
- [All] 调整播放按钮
"""
DAY = date(2026, 12, 24)


def pending(text, tag="Windows"):
    return text.replace("[Unreleased]", f"[Unreleased]\n\n### 更新简报\n\n播放时可查看歌词。\n\n### 新功能\n- [{tag}] 显示歌词")


class ChangelogTest(unittest.TestCase):
    def test_summary_is_archived_per_version_and_cannot_replace_notes(self):
        first = prepare(pending(BASE), "1.0.1", DAY)
        entries = parse(pending(first).replace("播放时可查看歌词。", "歌词随播放滚动。", 1))
        self.assertEqual(metadata(entries, "1.0.1")["summary"], "播放时可查看歌词。")
        self.assertNotIn("summary", metadata(entries, "1.0.0"))
        with self.assertRaisesRegex(ReleaseError, "归档"):
            check_changes(first, first.replace("播放时", "暂停时"), ["CHANGELOG.md"])
        with self.assertRaisesRegex(ReleaseError, "产品代码"):
            check_changes(pending(BASE), pending(BASE).replace("播放时", "暂停时"), ["app/src/main/A.kt"])

    def test_summary_validation(self):
        summary = "### 更新简报\n\n播放时可查看歌词。"
        old = pending(BASE).replace(summary, "")
        check_changes(old, pending(BASE), ["CHANGELOG.md"])
        for invalid in ("", "### 更新简报", summary + "\n第二段", summary + "\n" + summary,
                        "### 更新简报\n- [All] 一条明细", "### 更新简报\n" + "歌" * 161):
            with self.subTest(invalid=invalid), self.assertRaises(ReleaseError):
                prepare(pending(BASE).replace(summary, invalid), "1.0.1", DAY)
        for text in (BASE.replace("[Unreleased]", "[Unreleased]\n\n" + summary),
                     old.replace("显示歌词", "显示歌词\n\n" + summary), old):
            with self.assertRaises(ReleaseError):
                check_changes(BASE, text, ["CHANGELOG.md"])

    def test_platforms(self):
        self.assertEqual(platforms("Android, Windows"), ["windows", "android"])
        self.assertEqual(platforms("Desktop, iOS"), ["windows", "macos", "linux", "ios"])
        self.assertEqual(platforms("Mobile, Web"), ["android", "ios", "web"])
        self.assertEqual(platforms("All"), platforms("Desktop, Mobile, Web"))
        for tags in ("mac", "windows", "Windows,Android", "iOS, iOS", "All, Web", "Linux, Desktop", ""):
            with self.subTest(tags=tags), self.assertRaises(ReleaseError):
                parse(pending(BASE, tags))

    def test_invalid_pending_and_archive(self):
        for text in (BASE.replace("2026-12-24 (20261224", "2026-02-30 (20260230"),
                     BASE.replace("## [Unreleased]", ""), BASE.replace("### 调整", "### 修复"),
                     BASE.replace("2026122401", "2026122400"),
                     BASE.replace("[All] ", ""), BASE.replace("1.0.0", "1.0.0-beta.01"),
                     pending(BASE).replace("### 新功能", "### 调整\n### 新功能")):
            with self.subTest(text=text), self.assertRaises(ReleaseError):
                parse(text)

    def test_skipped_versions(self):
        text = prepare(pending(BASE), "1.0.1", DAY)
        text = prepare(pending(text, "Mobile"), "1.0.2", DAY)
        text = prepare(pending(text, "Web"), "1.0.3", date(2026, 12, 25))
        entries = parse(pending(text, "All"))
        current = metadata(entries, "1.0.3")
        self.assertEqual(current["build"], 2026122501)
        self.assertEqual(current["affectedPlatforms"], ["web"])
        self.assertEqual(current["changelog"], dict(features=[dict(platforms=["web"], text="显示歌词")],
                                                    fixes=[], changes=[]))
        last = current["lastAffectedBuild"]
        self.assertEqual(last["windows"], entries["1.0.1"]["build"])
        self.assertGreater(last["windows"], entries["1.0.0"]["build"])
        self.assertEqual(last["android"], entries["1.0.2"]["build"])
        self.assertEqual(metadata(entries, "1.0.0"), metadata(parse(BASE), "1.0.0"))

    def test_stable_excludes_beta_only_changes(self):
        beta = prepare(pending(BASE, "Desktop"), "1.1.0-beta.1", DAY)
        entries = parse(prepare(pending(beta, "Android"), "1.1.0", DAY))
        preview = metadata(entries, "1.1.0-beta.1")
        self.assertEqual(preview["channel"], "beta")
        self.assertEqual(preview["lastAffectedBuild"]["linux"], 2026122402)
        stable = metadata(entries, "1.1.0")
        self.assertEqual(stable["channel"], "stable")
        self.assertEqual(stable["lastAffectedBuild"]["linux"], 2026122401)
        self.assertEqual(metadata(parse(BASE.replace("All", "Windows")), "1.0.0")["lastAffectedBuild"]["ios"], 0)

    def test_snapshot_upgrade_chain(self):
        with tempfile.TemporaryDirectory() as temp, patch("changelog.ROOT", Path(temp)):
            def git(*args, day="2026-12-24"):
                subprocess.run(["git", "-c", "user.name=Test", "-c", "user.email=test@example.org",
                                "-c", "commit.gpgsign=false", *args], cwd=temp, check=True,
                               capture_output=True, env=dict(os.environ, GIT_COMMITTER_DATE=day + "T10:00:00+08:00"))

            git("init", "-b", "main")
            Path(temp, "CHANGELOG.md").write_bytes(BASE.encode())
            git("add", "CHANGELOG.md")
            git("commit", "-m", "archive")
            release = parse(BASE)["1.0.0"]
            git("switch", "-c", "dev")
            git("commit", "--allow-empty", "-m", "first")
            self.assertEqual(snapshot_build(release), 2026122402)
            self.assertEqual(snapshot_build(release), 2026122402)
            git("commit", "--allow-empty", "-m", "second")
            self.assertEqual(snapshot_build(release), 2026122403)
            git("switch", "main")
            git("merge", "--no-ff", "dev", "-m", "merge")
            floor = snapshot_build(release)
            self.assertGreater(floor, 2026122403)
            stable = prepare(pending(BASE), "1.0.1", DAY, floor)
            self.assertGreater(parse(stable)["1.0.1"]["build"], floor)
            with self.assertRaises(ReleaseError):
                snapshot_build(dict(release, build=2026122499))
            git("commit", "--allow-empty", "-m", "tomorrow", day="2026-12-25")
            self.assertEqual(snapshot_build(release), 2026122501)

    def test_prepare_boundaries(self):
        for text, version in ((BASE, "1.0.1"), (pending(BASE), "1.0.0"), (pending(BASE), "1.0"),
                              (pending(BASE.replace("2401", "2499")), "1.0.1"),
                              (pending(BASE).replace("- [Windows] 显示歌词", ("- [All] " + "歌"*480 + "\n")*50), "1.0.1")):
            with self.subTest(version=version), self.assertRaises(ReleaseError):
                prepare(text, version, DAY)

    def test_failed_cli_preserves_file(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "notes.md"
            path.write_bytes(BASE.encode())
            result = subprocess.run([sys.executable, "-B", "-X", "utf8", Path(__file__).with_name("changelog.py"),
                                     "--file", path, "--prepare", "1.1.0"], capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("没有条目", result.stderr.decode("utf8"))
            self.assertEqual(path.read_bytes(), BASE.encode())

    def test_change_guard(self):
        for path in ("lplayer/src/commonMain/Player.kt", "iosApp/iosApp/Main.swift",
                     "androidApp/src/main/res/theme.xml", "tools/windows-native-setup/build.gradle.kts"):
            with self.subTest(path=path):
                with self.assertRaises(ReleaseError):
                    check_changes(BASE, BASE, [path], "Changelog-Not-Needed: 无   ")
                check_changes(BASE, pending(BASE), [path])
                check_changes(BASE, BASE, [path], "内部重构\r\nChangelog-Not-Needed: 仅提取内部工具函数\r\n")
        check_changes(BASE, BASE, ["lplayer/src/commonTest/Test.kt", "docs/readme.md", "tools/release/changelog.py"])
        check_changes(pending(BASE), prepare(pending(BASE), "1.0.1", DAY), ["CHANGELOG.md"])
        check_changes("", BASE, ["CHANGELOG.md"])
        legacy = BASE[BASE.index("## [1.0.0]"):].replace("[All] ", "")
        check_changes(legacy, BASE.replace("All", "Windows"), ["CHANGELOG.md"])
        for text in (BASE.replace("All", "Web"), BASE.replace("1.0.0", "1.0.1")):
            with self.assertRaises(ReleaseError):
                check_changes(BASE, text, ["CHANGELOG.md"])


if __name__ == "__main__":
    unittest.main()
