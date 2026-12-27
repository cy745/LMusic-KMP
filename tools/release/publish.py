"""Prepare a GitHub draft or publish the files verified by an earlier Release run."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

from changelog import ROOT, ReleaseError, VERSION, order
from distribution import PACKAGES, REPO, latest, notes, package_name, sha256


def gh(*args):
    return subprocess.check_output(["gh", *args], encoding="utf8")


def check_previous(info):
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    releases = [item for page in pages for item in page]
    versions = [item["tag_name"][1:] for item in releases
                if not item["draft"] and re.fullmatch("v" + VERSION, item["tag_name"])]
    if versions:
        previous = max(versions, key=order)
        if order(previous) >= order(info["version"]):
            raise ReleaseError("不能重复发布或回退已发布版本")
        manifest = json.loads(gh("release", "download", "v" + previous, "--pattern", "latest.json", "--output", "-"))
        if manifest["version"] != previous or manifest["build"] >= info["build"]:
            raise ReleaseError("已发布清单不匹配或构建号未递增")
    tag = "v" + info["version"]
    drafts = [item for item in releases if item["tag_name"] == tag]
    if len(drafts) > 1:
        raise ReleaseError("同版本存在多个草稿，请先核对")
    return drafts[0] if drafts else None


def download_preview(run_id, sha, folder):
    if not re.fullmatch(r"[1-9][0-9]*", run_id):
        raise ReleaseError("请填写草稿的 Actions 运行 ID")
    run = json.loads(gh("api", f"repos/{REPO}/actions/runs/{run_id}"))
    if (run["path"] != ".github/workflows/release.yml" or run["event"] != "workflow_dispatch"
            or run["head_branch"] != "main" or run["head_sha"] != sha or run["conclusion"] != "success"):
        raise ReleaseError("只允许使用 main 同一提交上成功的 Release 运行")
    gh("run", "download", run_id, "--name", "release-preview", "--dir", str(folder))


def distribute(folder, info, sha, *, confirm):
    manifest = json.loads((folder / "latest.json").read_bytes())
    assets = manifest["assets"]
    version = info["version"]
    if (manifest != dict(info, assets=assets) or assets.keys() != PACKAGES.keys()
            or any(assets[key]["name"] != package_name(version, suffix)
                   for key, (_, suffix) in PACKAGES.items())):
        raise ReleaseError("清单与归档版本或发行文件不匹配")
    files = {asset["name"]: (asset["size"], "sha256:" + asset["sha256"]) for asset in assets.values()}
    files["latest.json"] = ((folder / "latest.json").stat().st_size, "sha256:" + sha256(folder / "latest.json"))
    tag = "v" + version
    beta = info["channel"] == "beta"
    release = check_previous(info)
    if not release:
        if confirm:
            raise ReleaseError("未找到已验收的草稿")
        release = json.loads(gh("api", f"repos/{REPO}/releases", "-f", f"tag_name={tag}",
                                "-f", f"target_commitish={sha}", "-f", f"name=LMusic {version}",
                                "-F", f"body=@{folder / 'notes.md'}", "-F", "draft=true",
                                "-F", "prerelease=true" if beta else "prerelease=false"))
    draft_id = folder / "draft-id.txt"
    if confirm and (not draft_id.is_file() or draft_id.read_text().strip() != str(release["id"])):
        raise ReleaseError("草稿 ID 与验收记录不匹配")
    if (not release["draft"] or release["target_commitish"] != sha or release["prerelease"] != beta
            or release["name"] != f"LMusic {version}"
            or (release["body"] or "").replace("\r\n", "\n").strip() != notes(manifest).strip()):
        raise ReleaseError("草稿状态、提交、渠道、标题或说明不匹配")
    endpoint = f"repos/{REPO}/releases/{release['id']}"

    def missing():
        remaining = set(files)
        for item in json.loads(gh("api", endpoint + "/assets?per_page=100")):
            name = item["name"]
            if (name not in remaining or item["state"] != "uploaded"
                    or (item["size"], item["digest"]) != files[name]):
                raise ReleaseError(f"GitHub 已有其他内容，停止发布 {name}")
            remaining.remove(name)
        return remaining

    pending = missing()
    if pending and not confirm:
        gh("release", "upload", tag, *(str(folder / name) for name in sorted(pending)))
        pending = missing()
    if pending:
        raise ReleaseError(f"GitHub 文件不完整 {sorted(pending)}")
    if not confirm:
        draft_id.write_text(str(release["id"]), encoding="ascii")
        return
    # Existing tags override target_commitish. Reruns also retain the original GITHUB_SHA.
    refs = json.loads(gh("api", f"repos/{REPO}/git/matching-refs/tags/{tag}"))
    if any(ref["ref"] == f"refs/tags/{tag}" for ref in refs):
        raise ReleaseError(f"版本标签 {tag} 已存在，停止发布")
    if gh("api", f"repos/{REPO}/git/ref/heads/main", "--jq", ".object.sha").strip() != sha:
        raise ReleaseError("main 已更新，停止发布")
    gh("api", "--method", "PATCH", endpoint, "-F", "draft=false",
       "-f", "make_latest=false" if beta else "make_latest=true")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--draft", type=Path)
    mode.add_argument("--publish-run")
    args = parser.parse_args()
    if (os.getenv("GITHUB_EVENT_NAME") != "workflow_dispatch" or os.getenv("GITHUB_REF") != "refs/heads/main"
            or os.getenv("GITHUB_REPOSITORY") != REPO):
        parser.error("只允许在主仓库 main 手动运行 Release")
    sha = os.environ["GITHUB_SHA"]
    info = latest((ROOT / "CHANGELOG.md").read_text(encoding="utf8"), release=True)
    if args.draft:
        distribute(args.draft, info, sha, confirm=False)
    else:
        with tempfile.TemporaryDirectory() as temp:
            download_preview(args.publish_run, sha, Path(temp))
            distribute(Path(temp), info, sha, confirm=True)


if __name__ == "__main__":
    main()
