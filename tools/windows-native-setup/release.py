#!/usr/bin/env python3
"""LMusic Windows 发行资产打包/校验（仅标准库，不联网、不发布）。"""

from __future__ import annotations

import argparse
import datetime as _dt
import hashlib
import json
import re
import shutil
import sys
import zipfile
from pathlib import Path

# 顶层版本标题、分类标题与条目。
_NUMBER = r"(?:0|[1-9][0-9]*)"
_VERSION = rf"{_NUMBER}\.{_NUMBER}\.{_NUMBER}(?:-beta\.[1-9][0-9]*)?"
_HEADER_RE = re.compile(rf"^## \[({_VERSION})\] - ([0-9]{{4}}-[0-9]{{2}}-[0-9]{{2}}) \(([0-9]{{10}})\)$")
_CATEGORY_RE = re.compile(r"^### (新功能|调整|问题修复)$")
_FIELD_OF_CATEGORY = {
    "新功能": "features",
    "调整": "changes",
    "问题修复": "fixes",
}
_CATEGORY_ORDER = ("新功能", "调整", "问题修复")
_CHANGELOG_CANDIDATES = ("CHANGELOG.md",)


class ReleaseError(ValueError):
    """CHANGELOG 或发行输入不合法。"""


def order(version: str):
    core, _, beta = version.partition("-beta.")
    return (*map(int, core.split(".")), not beta, int(beta or 0))


def parse_changelog(text: str, target_version: str) -> dict:
    entities = text.splitlines()
    entries: dict[str, dict] = {}
    current: str | None = None
    category: str | None = None
    seen_categories: set[str] = set()
    last_version: str | None = None
    total_items = 0

    def close_category() -> None:
        if current and category and not entries[current][_FIELD_OF_CATEGORY[category]]:
            raise ReleaseError(f"版本 {current} 的 {category} 没有条目")

    def close_entry() -> None:
        close_category()
        if current is None:
            return
        data = entries[current]
        if not any(data[field] for field in _FIELD_OF_CATEGORY.values()):
            raise ReleaseError(f"版本 {current} 没有任何条目")

    for lineno, raw in enumerate(entities, 1):
        line = raw.rstrip("\r")
        where = f"CHANGELOG 第 {lineno} 行"
        header = _HEADER_RE.match(line)
        if header:
            close_entry()
            version, date, build_text = header.groups()
            build = int(build_text)
            if len(version) > 48 or build > 2147483647 or build_text.startswith("0"):
                raise ReleaseError(f"{where} 版本号过长或构建号超出范围")
            if _dt.date.fromisoformat(date).strftime("%Y%m%d") != build_text[:8]:
                raise ReleaseError(f"{where} 构建日期不符")
            if last_version and (order(version) >= order(last_version) or build >= entries[last_version]["build"]):
                raise ReleaseError(f"{where} 版本和构建号都必须严格降序")
            entries[version] = dict(version=version,build=build,date=date,size=0,sha256="",features=[],changes=[],fixes=[])
            last_version = version
            current = version
            category = None
            seen_categories = set()
            continue

        match = _CATEGORY_RE.match(line)
        if match:
            if current is None:
                raise ReleaseError(f"{where}: 分类标题必须位于版本标题之后")
            close_category()
            name = match.group(1)
            if name in seen_categories:
                raise ReleaseError(f"{where}: 版本 {current} 的分类重复: {name}")
            seen_categories.add(name)
            category = name
            continue

        if line.startswith("#"):
            raise ReleaseError(f"{where}: 不支持的标题: {line}")

        if line.strip():
            if current is None or category is None:
                raise ReleaseError(f"{where}: 条目必须平铺在版本下的 ### 分类中: {line}")
            if not line.startswith("- "):
                raise ReleaseError(f"{where}: 条目必须是 '- 文本': {line}")
            item = line[2:].strip()
            if not item:
                raise ReleaseError(f"{where}: 条目内容不能为空")
            items = entries[current][_FIELD_OF_CATEGORY[category]]
            if len(items) >= 50 or len(item.encode("utf-16-le")) > 1000:
                raise ReleaseError(f"{where} 每类最多 50 条，每条最多 500 字")
            items.append(item)
            total_items += 1

    close_entry()
    if total_items == 0:
        raise ReleaseError("CHANGELOG 为空")
    if target_version not in entries:
        raise ReleaseError(f"CHANGELOG 中没有版本 {target_version}")
    data = entries[target_version]
    if len(dump_json(data).encode("utf8")) + 80 > 65536:
        raise ReleaseError("版本信息超过 64 KiB")
    return data


def render_notes(metadata: dict) -> str:
    lines = [f"# LMusic {metadata['version']} ({metadata['date']})", ""]
    for category in _CATEGORY_ORDER:
        items = metadata[_FIELD_OF_CATEGORY[category]]
        if not items:
            continue
        lines.append(f"### {category}")
        lines.extend(f"- {item}" for item in items)
        lines.append("")
    return "\n".join(lines) + "\n"


def dump_json(data: dict) -> str:
    return json.dumps(data, ensure_ascii=False, separators=(",", ":"))


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def find_changelog(directory: Path) -> Path:
    for name in _CHANGELOG_CANDIDATES:
        candidate = directory / name
        if candidate.is_file():
            return candidate
    raise ReleaseError(f"输入目录中找不到 CHANGELOG.md: {directory}")


def build_release(version: str, input_dir: Path, output_dir: Path, changelog: Path | None = None) -> dict:
    changelog_path = changelog or find_changelog(input_dir)
    metadata = parse_changelog(changelog_path.read_text(encoding="utf-8"), version)

    installer = input_dir / "LMusic-Setup-x64.exe"
    update = input_dir / "update.zip"
    for required in (installer, update):
        if not required.is_file():
            raise ReleaseError(f"缺少输入文件: {required}")

    if not 0 < update.stat().st_size <= 512*1024*1024:
        raise ReleaseError("更新包超过 512 MiB")
    with zipfile.ZipFile(update) as bundle:
        with bundle.open("nd-manifest") as manifest:
            expected = f"com.lalilu.lmusic|{metadata['build']}|{version}\n"
            if manifest.readline(256) != expected.encode("ascii"):
                raise ReleaseError("更新包与应用、版本号或构建号不匹配")
    output_dir.mkdir(parents=True, exist_ok=True)
    exe_target = output_dir / f"LMusic-{version}-Windows-x64-Setup.exe"
    zip_target = output_dir / f"LMusic-{version}-Windows-x64.zip"
    for source, target in ((installer, exe_target), (update, zip_target)):
        if source.resolve() != target.resolve():
            if target.is_dir():
                raise ReleaseError(f"输出路径是目录: {target}")
            shutil.copyfile(source, target)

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
    parser.add_argument("--metadata", help="CHANGELOG.md 路径；仅输出本版内嵌信息 JSON 到标准输出")
    parser.add_argument("--changelog", type=Path)
    args = parser.parse_args(argv)

    try:
        version = args.version
        if args.metadata:
            text = Path(args.metadata).read_text(encoding="utf-8")
            sys.stdout.write(dump_json(parse_changelog(text, version)) + "\n")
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
