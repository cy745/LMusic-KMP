#!/usr/bin/env python3
"""LMusic Windows 发行资产打包/校验（仅标准库，不联网、不发布）。"""

from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "release"))
from changelog import FIELDS, ReleaseError, dump_json, metadata, order, parse


def parse_changelog(text: str, target_version: str, platform: str = "windows") -> dict:
    snapshot = os.getenv("LMUSIC_SNAPSHOT_BUILD")
    release = metadata(parse(text), target_version, int(snapshot) if snapshot else None)
    # Keep the Windows client's existing schema and unlabelled string lists.
    data = {key: release[key] for key in ("version", "build", "date")}
    if "summary" in release:
        data["summary"] = release["summary"]
    data.update(size=0, sha256="")
    for field, items in release["changelog"].items():
        data[field] = [item["text"] for item in items if platform in item["platforms"]]
    return data


def render_notes(metadata: dict) -> str:
    lines = [f"# LMusic {metadata['version']} ({metadata['date']})", ""]
    if metadata.get("summary"):
        lines.extend([metadata["summary"], ""])
    for category, field in FIELDS.items():
        items = metadata[field]
        if not items:
            continue
        lines.append(f"### {category}")
        lines.extend(f"- {item}" for item in items)
        lines.append("")
    return "\n".join(lines) + "\n"


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build_release(version: str, input_dir: Path, output_dir: Path, changelog: Path | None = None) -> dict:
    changelog_path = changelog or input_dir / "CHANGELOG.md"
    metadata = parse_changelog(changelog_path.read_text(encoding="utf-8"), version)

    installer = input_dir / "LMusic-Setup-x64.exe"
    update = input_dir / "update.zip"
    for required in (installer, update):
        if not required.is_file():
            raise ReleaseError(f"缺少输入文件: {required}")

    if not 0 < update.stat().st_size <= 512*1024*1024:
        raise ReleaseError("便携包大小异常或超过 512 MiB")
    with zipfile.ZipFile(update) as bundle:
        # SetupKit calls the full application image update.zip. The same bytes
        # must work standalone and pass installed clients' manifest checks.
        required = {"Player.exe", "data.kres", "icudtl.dat", "skiko-windows-x64.dll",
                    "tag.dll", "tag_c.dll", "z.dll", "vlc/libvlc.dll", "vlc/libvlccore.dll",
                    "msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll"}
        missing = required - {entry.filename for entry in bundle.infolist() if entry.file_size}
        if missing:
            raise ReleaseError(f"便携包缺少运行文件: {sorted(missing)}")
        for name in bundle.namelist():
            path = name.replace("\\", "/").lower()
            if path.startswith("data/") or path.endswith((".zip", "-setup.exe", "-setup-x64.exe")):
                raise ReleaseError(f"便携包不应包含 {name}")
        with bundle.open("nd-manifest") as manifest:
            expected = f"com.lalilu.lmusic|{metadata['build']}|{version}\n"
            if manifest.readline(256) != expected.encode("ascii"):
                raise ReleaseError("便携包与应用、版本号或构建号不匹配")
    output_dir.mkdir(parents=True, exist_ok=True)
    exe_target = output_dir / f"LMusic-{version}-Windows-x64-Setup.exe"
    zip_target = output_dir / f"LMusic-{version}-Windows-x64.zip"
    for source, target in ((installer, exe_target), (update, zip_target)):
        if source.resolve() != target.resolve():
            if target.is_dir():
                raise ReleaseError(f"输出路径是目录: {target}")
            shutil.copyfile(source, target)

    metadata["portable"] = True
    metadata["size"] = zip_target.stat().st_size
    metadata["sha256"] = _sha256(zip_target)
    (output_dir / "lmusic-windows-x64.json").write_text(
        dump_json(metadata) + "\n", encoding="utf-8", newline="\n"
    )
    (output_dir / "notes.md").write_text(render_notes(metadata), encoding="utf-8", newline="\n")
    return metadata


def _utf8_stdio() -> None:
    for stream in (sys.stdout, sys.stderr):
        reconfigure = getattr(stream, "reconfigure", None)
        if reconfigure is not None:
            reconfigure(encoding="utf-8")


def main(argv: list[str] | None = None) -> int:
    _utf8_stdio()
    parser = argparse.ArgumentParser(description="LMusic Windows 发行资产打包/校验（离线，不发布）")
    parser.add_argument("version", help="例如 1.0.0 或 1.1.0-beta.1")
    parser.add_argument("--input", help="输入目录（含 LMusic-Setup-x64.exe、update.zip、CHANGELOG.md）")
    parser.add_argument("--output", help="输出目录")
    parser.add_argument("--platform", choices=("windows", "macos", "linux"), default="windows")
    parser.add_argument("--metadata", help="CHANGELOG.md 路径；仅输出本版内嵌信息 JSON 到标准输出")
    parser.add_argument("--changelog", type=Path)
    args = parser.parse_args(argv)

    try:
        version = args.version
        if args.metadata:
            text = Path(args.metadata).read_text(encoding="utf-8")
            sys.stdout.write(dump_json(parse_changelog(text, version, args.platform)) + "\n")
            return 0
        if not args.input or not args.output:
            raise ReleaseError("打包需要 --input 和 --output（或使用 --metadata）")
        build_release(version, Path(args.input), Path(args.output), args.changelog)
        return 0
    except (ValueError, KeyError, zipfile.BadZipFile, ReleaseError, OSError) as exc:
        sys.stderr.write(f"release.py: {exc}\n")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
