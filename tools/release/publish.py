"""Publish only to GitHub. The download Worker reads the same public release."""
import json
import re
import subprocess

from changelog import ReleaseError, VERSION, order
from distribution import REPO, sha256


def gh(*args):
    return subprocess.check_output(["gh", *args], encoding="utf8")


def check_previous(info):
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    versions = [item["tag_name"][1:] for page in pages for item in page
                if not item["draft"] and re.fullmatch("v" + VERSION, item["tag_name"])]
    if not versions:
        return
    previous = max(versions, key=order)
    if order(previous) > order(info["version"]):
        raise ReleaseError("不能回退已发布版本")
    if previous != info["version"]:
        manifest = json.loads(gh("release", "download", "v" + previous, "--pattern", "latest.json", "--output", "-"))
        if manifest["version"] != previous or manifest["build"] >= info["build"]:
            raise ReleaseError("已发布清单不匹配或构建号未递增")


def github(tag, files, notes, beta):
    def view():
        return json.loads(gh("release", "view", tag, "--json", "databaseId,isDraft,isPrerelease"))

    try:
        release = view()
    except subprocess.CalledProcessError:
        # Creation never replaces a release or creates a missing tag.
        gh("release", "create", tag, "--verify-tag", "--draft", "--title", f"LMusic {tag[1:]}",
           "--notes-file", str(notes), *(["--prerelease"] if beta else []))
        release = view()
    if release["isPrerelease"] != beta:
        raise ReleaseError("GitHub Release 渠道不匹配")
    endpoint = f"repos/{REPO}/releases/{release['databaseId']}/assets?per_page=100"

    def missing():
        remaining = set(files)
        for item in json.loads(gh("api", endpoint)):
            name = item["name"]
            if name not in remaining or item["digest"] != "sha256:" + files[name]:
                raise ReleaseError(f"GitHub 已有其他内容，停止发布 {name}")
            remaining.remove(name)
        return remaining

    pending = missing()
    if pending and release["isDraft"]:
        gh("release", "upload", tag, *(str(notes.parent / name) for name in sorted(pending)))
        pending = missing()
    if pending:
        raise ReleaseError(f"GitHub 文件不完整 {sorted(pending)}")
    if release["isDraft"]:
        gh("release", "edit", tag, "--draft=false", "--latest=false" if beta else "--latest")


def publish(info, folder):
    check_previous(info)
    files = {asset["name"]: asset["sha256"] for asset in info["assets"].values()}
    files["latest.json"] = sha256(folder / "latest.json")
    github("v" + info["version"], files, folder / "notes.md", info["channel"] == "beta")
