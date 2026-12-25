"""Assemble the public downloads from one CI run. Offline unless --publish is set."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import zipfile

from changelog import ROOT, FIELDS, PENDING, PLATFORMS, ReleaseError, dump_json, metadata, parse, snapshot_build

REPO = "cy745/LMusic-KMP"
PACKAGES = {
    "windows-x64": ("windows", "Windows-x64-Setup.exe"),
    "windows-x64-update": ("windows", "Windows-x64.zip"),
    "android": ("android", "Android.apk"),
    "macos-arm64": ("macos", "macOS-arm64.dmg"),
    "linux-x64": ("linux", "Linux-x64.deb"),
}


def package_name(version, suffix):
    return f"LMusic-{version}-{suffix}"


def latest(text, tag, snapshot=False):
    entries = parse(text)
    version = next(iter(entries))
    if tag is not None and tag != f"v{version}":
        raise ReleaseError(f"标签必须与最新归档版本 v{version} 一致")
    if tag is not None and text.partition(PENDING)[2].partition("## [")[0].strip():
        raise ReleaseError("发布前需要归档 Unreleased 中的变化")
    info = metadata(entries, version, snapshot_build(entries[version]) if snapshot else None)
    if info["build"] > 2_100_000_000:
        raise ReleaseError("构建号超出 Android 发布上限")
    return info


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def notes(info):
    lines = [f"LMusic {info['version']} · {info['date']}"]
    for title, field in FIELDS.items():
        items = info["changelog"][field]
        if items:
            lines.extend(["", f"### {title}", ""])
            for item in items:
                scope = ", ".join(p for p in PLATFORMS if p.lower() in item["platforms"])
                lines.append(f"- [{scope}] {item['text']}")
    lines.extend(["", "### 下载", ""])
    for key, asset in info["assets"].items():
        if key != "windows-x64-update":
            lines.append(f"- {asset['name']} · [Cloudflare]({asset['cloudflare']}) · [GitHub]({asset['github']})")
    lines.extend(["", f"[Code signing policy](https://github.com/{REPO}/blob/v{info['version']}/CODE_SIGNING.md)"])
    return "\n".join(lines) + "\n"


def assemble(info, source, output, origin):
    origin = origin.rstrip("/")
    if not re.fullmatch(r"https://(?:[a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}", origin):
        raise ReleaseError("请提供 Cloudflare 下载域名，格式为 https://downloads.example.com")
    version = info["version"]
    assets = {}
    output.mkdir(parents=True, exist_ok=True)
    for key, (platform, suffix) in PACKAGES.items():
        name = package_name(version, suffix)
        path = source / platform / name
        if not path.is_file() or path.is_symlink() or not 0 < path.stat().st_size < 2**31:
            raise ReleaseError(f"发行文件缺失或大小异常 {path}")
        target = output / name
        shutil.copyfile(path, target)
        assets[key] = dict(name=name, size=target.stat().st_size, sha256=sha256(target),
                           cloudflare=f"{origin}/releases/{version}/{name}",
                           github=f"https://github.com/{REPO}/releases/download/v{version}/{name}")

    update = assets["windows-x64-update"]
    win = json.loads((source / "windows/lmusic-windows-x64.json").read_bytes())
    if (update["size"] > 512 * 1024 * 1024
            or any(win[k] != info[k] for k in ("version", "build", "date"))
            or any(win[k] != update[k] for k in ("size", "sha256"))):
        raise ReleaseError("Windows 更新包与构建清单不一致")
    with zipfile.ZipFile(output / update["name"]) as archive, archive.open("nd-manifest") as manifest:
        if manifest.readline(256) != f"com.lalilu.lmusic|{info['build']}|{version}\n".encode():
            raise ReleaseError("Windows 更新包与归档版本不一致")

    result = dict(info, assets=assets)
    data = (dump_json(result) + "\n").encode()
    if len(data) > 65536:
        raise ReleaseError("含下载地址的清单超过 64 KiB")
    (output / "latest.json").write_bytes(data)
    (output / "notes.md").write_text(notes(result), encoding="utf8", newline="\n")
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--tag")
    mode.add_argument("--snapshot", action="store_true")
    parser.add_argument("--input", type=Path)
    parser.add_argument("--output", type=Path, default=ROOT / "build/distribution")
    parser.add_argument("--origin", default=os.getenv("DOWNLOAD_ORIGIN", ""))
    parser.add_argument("--publish", action="store_true")
    args = parser.parse_args()
    info = latest((ROOT / "CHANGELOG.md").read_text(encoding="utf8"), args.tag, args.snapshot)
    if args.publish and (not args.input or not args.tag or os.getenv("GITHUB_EVENT_NAME") != "push"
                         or os.getenv("GITHUB_REF") != "refs/tags/" + args.tag
                         or os.getenv("GITHUB_REPOSITORY") != REPO):
        parser.error("只允许在主仓库推送对应版本标签时发布")
    if not args.input:
        for key in ("version", "build", "channel"):
            print(f"{key}={info[key]}")
        return
    result = assemble(info, args.input, args.output, args.origin)
    print(f"LMusic {info['version']} · {len(result['assets'])} 个下载文件 · {args.output}")
    if args.publish:
        from publish import publish
        publish(result, args.output)


if __name__ == "__main__":
    main()
