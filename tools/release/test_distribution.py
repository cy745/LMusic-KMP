import json
from pathlib import Path
import os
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
        self.prepare(latest(LOG, "v1.2.0-beta.1"))

    def prepare(self, info):
        self.info = info
        version = info["version"]
        for key, (platform, suffix) in PACKAGES.items():
            path = self.source / platform / f"LMusic-{version}-{suffix}"
            path.parent.mkdir(exist_ok=True)
            if key == "windows-x64-update":
                self.update = path
                with zipfile.ZipFile(path, "w") as archive:
                    archive.writestr("nd-manifest", f"com.lalilu.lmusic|{info['build']}|{version}\n")
                self.write_metadata()
            else:
                path.write_bytes(key.encode())

    def write_metadata(self):
        win = dict(self.info, portable=True, size=self.update.stat().st_size, sha256=sha256(self.update))
        self.update.with_name("lmusic-windows-x64.json").write_bytes(json.dumps(win).encode())

    def bundle(self):
        return assemble(self.info, self.source, self.out, ORIGIN)

    def test_reject_legacy_update_only_archive(self):
        path = self.update.with_name("lmusic-windows-x64.json")
        data = json.loads(path.read_bytes())
        del data["portable"]
        path.write_bytes(json.dumps(data).encode())
        with self.assertRaises(ReleaseError):
            self.bundle()

    def test_summary_precedes_details_in_published_notes(self):
        summary = "可以从上次的位置继续播放。"
        self.prepare(latest(LOG.replace("### 调整", f"### 更新简报\n\n{summary}\n\n### 调整")))
        self.bundle()
        self.assertEqual(json.loads((self.out / "latest.json").read_bytes())["summary"], summary)
        notes = (self.out / "notes.md").read_text("utf8")
        self.assertLess(notes.index(summary), notes.index("### 调整"))

    def test_dual_downloads_and_scope(self):
        (self.source / "android/extra").write_bytes(b"ignored")
        info = self.bundle()
        self.assertEqual(json.loads((self.out / "latest.json").read_bytes()), info)
        self.assertEqual(len(list(self.out.iterdir())), len(PACKAGES) + 2)
        notes = (self.out / "notes.md").read_text("utf8")
        self.assertIn("[Android, Web] 保留播放位置。", notes)
        self.assertIn("全部解压后运行 `Player.exe`", notes)
        self.assertIs(info["assets"]["windows-x64-update"]["portable"], True)
        self.assertEqual(list(self.out.glob("*.zip")), [self.out / self.update.name])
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
        with self.assertRaisesRegex(ReleaseError, "Unreleased"):
            latest(log, release=True)

    def test_windows_digest_and_internal_version(self):
        with zipfile.ZipFile(self.update, "w") as archive:
            archive.writestr("nd-manifest", "com.lalilu.lmusic|2026122401|1.2.0\n")
        with self.assertRaisesRegex(ReleaseError, "构建清单"):
            self.bundle()
        self.write_metadata()
        with self.assertRaisesRegex(ReleaseError, "归档版本"):
            self.bundle()

    @patch("publish.gh")
    def test_no_version_or_build_rollback(self, gh):
        for version in ("1.2.0", "1.2.0-beta.1"):
            gh.return_value = json.dumps([[], [{"tag_name": "v" + version, "draft": False}]])
            with self.assertRaisesRegex(ReleaseError, "回退"):
                publish.check_previous(self.info)
        older = '[[{"tag_name":"v1.1.9","draft":false}]]'
        gh.side_effect = [older, '{"version":"1.1.9","build":2026122401}',
                          older, '{"version":"1.1.9","build":2026122301}']
        with self.assertRaisesRegex(ReleaseError, "构建号"):
            publish.check_previous(self.info)
        publish.check_previous(self.info)

    def draft(self, *, preview=True):
        info = self.bundle()
        draft = dict(id=42, tag_name="v" + info["version"], draft=True, target_commitish="abc",
                     name="LMusic " + info["version"],
                     body=(self.out / "notes.md").read_text("utf8"), prerelease=info["channel"] == "beta")
        assets = [dict(name=p.name, state="uploaded", size=p.stat().st_size, digest="sha256:" + sha256(p))
                  for p in self.out.iterdir() if p.name != "notes.md"]
        if preview:
            (self.out / "draft-id.txt").write_text(str(draft["id"]))
        return draft, assets

    @patch("publish.gh")
    def test_draft_uploads_only_missing_files_and_never_publishes(self, gh):
        draft, assets = self.draft(preview=False)
        gh.side_effect = ["[[]]", json.dumps(draft), "[]", "", json.dumps(assets)]
        publish.distribute(self.out, self.info, "abc", confirm=False)
        self.assertEqual((self.out / "draft-id.txt").read_text(), "42")
        create = gh.call_args_list[1].args
        self.assertIn("draft=true", create)
        self.assertIn("target_commitish=abc", create)
        self.assertIn("prerelease=true", create)
        self.assertEqual(len(gh.call_args_list[3].args[3:]), 6)
        gh.reset_mock()
        gh.side_effect = [json.dumps([[draft]]), json.dumps(assets[1:]), "", json.dumps(assets)]
        publish.distribute(self.out, self.info, "abc", confirm=False)
        self.assertEqual(gh.call_args_list[2].args, ("release", "upload", draft["tag_name"],
                                                    str(self.out / assets[0]["name"])))

    @patch("publish.gh")
    def test_confirm_uses_only_preview_and_publishes_the_same_draft(self, gh):
        draft, assets = self.draft()
        for item in assets:
            if item["name"] != "latest.json":
                (self.out / item["name"]).unlink()
        gh.side_effect = [json.dumps([[draft]]), json.dumps(assets), "[]", "abc\n", ""]
        publish.distribute(self.out, self.info, "abc", confirm=True)
        self.assertEqual(gh.call_args.args, ("api", "--method", "PATCH", "repos/cy745/LMusic-KMP/releases/42",
                                            "-F", "draft=false", "-f", "make_latest=false"))

    @patch("publish.gh")
    def test_stable_confirmation_marks_latest_and_rejects_wrong_manifest(self, gh):
        self.prepare(latest(LOG.replace("-beta.1", ""), release=True))
        draft, assets = self.draft()
        with self.assertRaisesRegex(ReleaseError, "清单"):
            publish.distribute(self.out, dict(self.info, build=2026122402), "abc", confirm=True)
        gh.assert_not_called()
        gh.side_effect = [json.dumps([[draft]]), json.dumps(assets), "[]", "abc", ""]
        publish.distribute(self.out, self.info, "abc", confirm=True)
        self.assertIn("make_latest=true", gh.call_args.args)

    @patch("publish.gh")
    def test_confirm_rejects_changed_draft_without_repairing_it(self, gh):
        draft, assets = self.draft()
        for changes in (dict(id=43), dict(target_commitish="other"), dict(prerelease=False),
                        dict(name="edited"), dict(body="edited")):
            gh.side_effect = [json.dumps([[dict(draft, **changes)]])]
            with self.assertRaisesRegex(ReleaseError, "草稿"):
                publish.distribute(self.out, self.info, "abc", confirm=True)
        gh.side_effect = ["[[]]"]
        with self.assertRaisesRegex(ReleaseError, "未找到"):
            publish.distribute(self.out, self.info, "abc", confirm=True)
        for changed in (assets[1:], assets + [dict(name="extra")],
                        [dict(assets[0], state="starter"), *assets[1:]],
                        [dict(assets[0], size=0), *assets[1:]],
                        [dict(item, digest="sha256:bad") if item["name"] == "latest.json" else item for item in assets],
                        [dict(assets[0], digest="sha256:bad"), *assets[1:]]):
            gh.side_effect = [json.dumps([[draft]]), json.dumps(changed)]
            with self.assertRaisesRegex(ReleaseError, "GitHub"):
                publish.distribute(self.out, self.info, "abc", confirm=True)
        gh.side_effect = [json.dumps([[draft]]), json.dumps(assets), '[{"ref":"refs/tags/v1.2.0-beta.1"}]']
        with self.assertRaisesRegex(ReleaseError, "标签"):
            publish.distribute(self.out, self.info, "abc", confirm=True)

    @patch("publish.gh")
    def test_confirm_rejects_stale_rerun(self, gh):
        draft, assets = self.draft()
        gh.side_effect = [json.dumps([[draft]]), json.dumps(assets), "[]", "new-commit"]
        with self.assertRaisesRegex(ReleaseError, "main 已更新"):
            publish.distribute(self.out, self.info, "abc", confirm=True)
        gh.assert_called_with("api", f"repos/{publish.REPO}/git/ref/heads/main", "--jq", ".object.sha")

    @patch("publish.gh")
    def test_confirm_requires_successful_release_run_on_same_main_commit(self, gh):
        run = dict(path=".github/workflows/release.yml", event="workflow_dispatch", head_branch="main",
                   head_sha="abc", conclusion="success")
        for value in ("", "0", "123/other"):
            with self.assertRaisesRegex(ReleaseError, "运行 ID"):
                publish.download_preview(value, "abc", self.out)
        gh.assert_not_called()
        for changes in (dict(path="other.yml"), dict(event="push"), dict(head_branch="dev"),
                        dict(head_sha="def"), dict(conclusion="failure")):
            gh.side_effect = [json.dumps(dict(run, **changes))]
            with self.assertRaisesRegex(ReleaseError, "同一提交"):
                publish.download_preview("123", "abc", self.out)
        gh.side_effect = [json.dumps(run), ""]
        publish.download_preview("123", "abc", self.out)
        gh.assert_called_with("run", "download", "123", "--name", "release-preview", "--dir", str(self.out))

    @patch("publish.gh")
    @patch("sys.argv", ["publish.py", "--publish-run", "123"])
    @patch("sys.stderr")
    def test_refuses_tag_trigger_or_fork(self, stderr, gh):
        env = dict(GITHUB_REF="refs/heads/main", GITHUB_EVENT_NAME="workflow_dispatch", GITHUB_REPOSITORY=publish.REPO)
        for changes in (dict(GITHUB_EVENT_NAME="push"), dict(GITHUB_REF="refs/tags/v1.2.0"),
                        dict(GITHUB_REPOSITORY="fork/LMusic-KMP")):
            with patch.dict(os.environ, dict(env, **changes)), self.assertRaises(SystemExit):
                publish.main()
        gh.assert_not_called()
