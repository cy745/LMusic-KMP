"""LMusic release notes and cross-platform metadata. Python 3.11+, offline."""
import argparse
from datetime import date, datetime, timedelta, timezone
import json
import os
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
BUILD_ZONE = timezone(timedelta(hours=8))
TITLE = "# 更新日志"
PENDING = "## [Unreleased]"
SUMMARY = "### 更新简报"
PLATFORMS = ("Windows", "macOS", "Linux", "Android", "iOS", "Web")
GROUPS = {"Desktop": PLATFORMS[:3], "Mobile": PLATFORMS[3:5], "All": PLATFORMS}
FIELDS = {"新功能": "features", "调整": "changes", "问题修复": "fixes"}
NUMBER = r"(?:0|[1-9][0-9]*)"
VERSION = rf"{NUMBER}\.{NUMBER}\.{NUMBER}(?:-beta\.[1-9][0-9]*)?"
HEADER = re.compile(rf"## \[({VERSION})\] - ([0-9]{{4}}-[0-9]{{2}}-[0-9]{{2}}) \(([1-9][0-9]{{9}})\)")


class ReleaseError(ValueError):
    pass


def order(version):
    core, _, beta = version.partition("-beta.")
    return (*map(int, core.split(".")), not beta, int(beta or 0))


def dump_json(data):
    return json.dumps(data, ensure_ascii=False, separators=(",", ":"))


def platforms(tags):
    chosen = set()
    for tag in tags.split(", "):
        if tag not in PLATFORMS and tag not in GROUPS:
            raise ReleaseError(f"未知平台或分隔符错误 {tag!r}")
        group = GROUPS.get(tag, (tag,))
        if chosen.intersection(group):
            raise ReleaseError(f"平台范围重复 {tag}")
        chosen.update(group)
    return [name.lower() for name in PLATFORMS if name in chosen]


def parse(text, *, require_summary=False):
    """Validate the entire file, including the unpublished section."""
    lines = text.splitlines()
    if lines[:3] != [TITLE, "", PENDING]:
        raise ReleaseError("文件应以 # 更新日志、空行和 ## [Unreleased] 开头")
    entries = {}
    notes = {}
    field = None
    previous = None
    summary = None
    for line_no, line in enumerate(lines[3:] + [None], 4):
        if line == "":
            continue
        where = f"CHANGELOG.md:{line_no}"
        if line is None or line.startswith("#"):
            if summary == "":
                raise ReleaseError(f"{where} 更新简报不能为空")
            if field and not notes[field]:
                raise ReleaseError(f"{where} 上一分类无内容")
            if line == SUMMARY:
                if notes or summary is not None:
                    raise ReleaseError(f"{where} 更新简报只能在分类前出现一次")
                summary = ""
                continue
            if line is not None and line.startswith("### "):
                field = FIELDS.get(line[4:])
                if not field or field in notes:
                    raise ReleaseError(f"{where} 分类错误或重复")
                notes[field] = []
                continue
            if (previous or summary is not None) and not notes:
                raise ReleaseError(f"{where} 上一版本没有条目")
            if require_summary and not previous and notes and summary is None:
                raise ReleaseError(f"{where} 请在 Unreleased 分类前添加 {SUMMARY}")
            if line is None:
                break
            match = HEADER.fullmatch(line)
            if not match:
                raise ReleaseError(f"{where} 版本标题或格式错误")
            version, day, number = match.groups()
            build = int(number)
            if (len(version) > 48 or build > 2147483647 or number.endswith("00")
                    or day.replace("-", "") != number[:8]):
                raise ReleaseError(f"{where} 版本号、日期或构建号错误")
            try:
                date.fromisoformat(day)
            except ValueError as exc:
                raise ReleaseError(f"{where} 无效日期") from exc
            if previous and (order(version) >= order(previous) or build >= entries[previous]["build"]):
                raise ReleaseError(f"{where} 版本号与构建号必须严格降序")
            notes = {}
            entries[version] = dict(version=version, date=day, build=build, changelog=notes)
            previous, field, summary = version, None, None
            continue
        if summary == "":
            if line != line.strip() or line.startswith(("- ", "* ", "+ ", "> ")) or len(line.encode("utf-16-le")) > 320:
                raise ReleaseError(f"{where} 更新简报应为一段纯文本，最多 160 个 UTF-16 单元")
            summary = line
            if previous:
                entries[previous]["summary"] = summary
            continue
        match = re.fullmatch(r"- \[([^\]]+)\] (\S(?:.*\S)?)", line)
        if not field or not match:
            raise ReleaseError(f"{where} 请在分类内按 - [平台] 用户可见的变化 填写")
        tags, message = match.groups()
        if len(notes[field]) >= 50 or len(message.encode("utf-16-le")) > 1000:
            raise ReleaseError(f"{where} 每类最多 50 条，每条最多 500 个 UTF-16 单元")
        try:
            scope = platforms(tags)
        except ReleaseError as exc:
            raise ReleaseError(f"{where} {exc}") from exc
        notes[field].append(dict(platforms=scope, text=message))
    if not entries:
        raise ReleaseError("至少保留一个发布版本")
    return entries


def snapshot_build(release):
    """Number each descendant once, independent of CI retries and merge order."""
    def git(*args):
        return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()

    if git("rev-parse", "--is-shallow-repository") != "false":
        raise ReleaseError("计算构建号需要完整 Git 历史")
    base = git("log", "-1", "--format=%H", f"-S## [{release['version']}]", "--", "CHANGELOG.md")
    if not base:
        raise ReleaseError("找不到最新版本的归档提交")
    builds = {base: divmod(release["build"], 100)}
    history = git("rev-list", "--reverse", "--topo-order", "--timestamp", "--parents", f"{base}..HEAD")
    for line in history.splitlines():
        timestamp, commit, *parents = line.split()
        previous = max((builds[p] for p in parents if p in builds), default=None)
        if previous:  # Ignore unrelated history merged from before the archive.
            day = int(datetime.fromtimestamp(int(timestamp), BUILD_ZONE).strftime("%Y%m%d"))
            builds[commit] = max((previous[0], previous[1] + 1), (day, 1))
    day, sequence = builds[git("rev-parse", "HEAD")]
    if sequence > 99:
        raise ReleaseError("当天构建号已用完，请在次日提交后再打包")
    return day * 100 + sequence


def metadata(entries, version, snapshot=None):
    if version not in entries:
        raise ReleaseError(f"没有版本 {version}")
    if snapshot is not None:
        if snapshot <= entries[version]["build"] or snapshot % 100 == 0 or snapshot > 2_100_000_000:
            raise ReleaseError("Snapshot 构建号无效或已用完")
        day = date.fromisoformat(str(snapshot)[:8])
        entries = {**entries, version: dict(entries[version], build=snapshot, date=day.isoformat())}
    target = entries[version]
    last = dict.fromkeys((name.lower() for name in PLATFORMS), 0)
    for release in entries.values():
        if release["build"] > target["build"] or ("-" not in version and "-" in release["version"]):
            continue
        for items in release["changelog"].values():
            for item in items:
                for platform in item["platforms"]:
                    if not last[platform]:
                        last[platform] = release["build"]
    result = dict(schema=1, **target, channel="beta" if "-" in version else "stable",
                  affectedPlatforms=[p for p in last if last[p] == target["build"]],
                  lastAffectedBuild=last)
    result["changelog"] = {key: target["changelog"].get(key, []) for key in FIELDS.values()}
    if len(dump_json(result).encode("utf8")) + 1 > 65536:
        raise ReleaseError(f"{version} 版本信息超过 64 KiB")
    return result


def prepare(text, version, today, minimum=0):
    releases = parse(text, require_summary=True)
    if len(version) > 48 or not re.fullmatch(VERSION, version):
        raise ReleaseError("版本格式应为 1.2.3 或 1.2.3-beta.1")
    first = next(iter(releases.values()))
    start = int(today.strftime("%Y%m%d")) * 100
    number = max(first["build"], minimum, start) + 1
    if number > start + 99:
        raise ReleaseError("当天构建号已用完或日期早于上一构建")
    result = text.replace(PENDING, f"{PENDING}\n\n## [{version}] - {today} ({number})", 1)
    metadata(parse(result), version)
    return result


def product_path(path):
    if path.startswith(("build-logic/", "target-overrides/")):
        return False
    if path.startswith("tools/windows-native-setup/"):
        return not path.endswith((".md", ".py"))
    if path.startswith("iosApp/iosApp/"):
        return True
    source = re.search(r"(?:^|/)src/([^/]+)/", path)
    return bool(source and not source[1].lower().endswith("test"))


def check_changes(before, after, paths, reason=""):
    if before.startswith("## [1.0.0] - "):
        # Import the original Windows-only archive without allowing edits to its contents.
        before = f"{TITLE}\n\n{PENDING}\n\n" + re.sub(r"(?m)^- ", "- [Windows] ", before)
    old, new = parse(before) if before else {}, parse(after, require_summary=True)
    if any(new.get(v) != release for v, release in old.items()):
        raise ReleaseError("不能改写或删除已归档版本")
    if old and any(new[v]["build"] <= next(iter(old.values()))["build"] for v in new.keys() - old.keys()):
        raise ReleaseError("只能在最新版本之前归档")
    if not any(map(product_path, paths)):
        return

    def pending_items(text):
        section = text.partition(PENDING)[2].partition("\n## [")[0]
        return {line for line in section.splitlines() if line.startswith("- [")}

    if not old or pending_items(after) - pending_items(before):
        return
    if any(len(line.removeprefix("Changelog-Not-Needed:").strip()) >= 6
           for line in reason.splitlines() if line.startswith("Changelog-Not-Needed: ")):
        return
    raise ReleaseError("产品代码变动需要在 Unreleased 中新增或更新条目。内部变动须在 PR 中填写 Changelog-Not-Needed: 具体原因")


def check_base(base, text):
    def git(*args):
        return subprocess.check_output(["git", *args], cwd=ROOT).decode("utf8")
    revision = git("rev-parse", "--verify", "--end-of-options", base + "^{commit}").strip()
    before = git("show", revision + ":CHANGELOG.md") if git("ls-tree", revision, "--", "CHANGELOG.md") else ""
    paths = git("diff", "--name-only", "--no-renames", "-z", revision, "--")
    paths += git("ls-files", "--others", "--exclude-standard", "-z")
    check_changes(before, text, paths.split("\0"), os.getenv("PR_BODY", ""))


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--file", type=Path, default=ROOT / "CHANGELOG.md")
    action = cli.add_mutually_exclusive_group(required=True)
    action.add_argument("--check", action="store_true")
    cli.add_argument("--base", help="检查与指定 Git 基线的差异")
    action.add_argument("--metadata", metavar="VERSION")
    action.add_argument("--prepare", metavar="VERSION")
    args = cli.parse_args()
    if args.base and not args.check:
        cli.error("--base 只能配合 --check")
    text = args.file.read_text(encoding="utf8")
    if args.prepare:
        minimum = snapshot_build(next(iter(parse(text).values()))) if args.file.resolve() == ROOT / "CHANGELOG.md" else 0
        result = prepare(text, args.prepare, datetime.now(BUILD_ZONE).date(), minimum)
        args.file.write_text(result, encoding="utf8", newline="\n")
    elif args.metadata:
        print(dump_json(metadata(parse(text), args.metadata)))
    else:
        entries = parse(text, require_summary=True)
        for version in entries:
            metadata(entries, version)
        if args.base:
            check_base(args.base, text)
        print(f"CHANGELOG OK ({len(entries)})")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        sys.exit(str(exc))
