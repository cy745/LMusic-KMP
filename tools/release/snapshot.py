"""Stage the signed or packaged output before uploading a Snapshot artifact."""
import argparse
import os
from pathlib import Path
import re
import shutil

from distribution import PACKAGES, ReleaseError, package_name


SUFFIXES = {
    "windows": PACKAGES["windows-x64"][1],
    "windows-portable": "Windows-x64-Portable.zip",
    "macos": PACKAGES["macos-arm64"][1],
    "linux": PACKAGES["linux-x64"][1],
    "android": PACKAGES["android"][1],
    "ios": "iOS.ipa",
}


def stage(platform, source, output, sha):
    if not re.fullmatch(r"[0-9a-f]{40}", sha):
        raise ReleaseError("Snapshot 需要完整的 Git 提交号")
    suffix = SUFFIXES[platform]
    extension = Path(suffix).suffix
    pattern = "LMusic-*-Windows-x64.zip" if platform == "windows-portable" else f"*{extension}"
    files = list(source.glob(pattern))
    if (len(files) != 1 or files[0].is_symlink() or not files[0].is_file()
            or not files[0].stat().st_size):
        raise ReleaseError(f"{source} 应包含唯一且非空的 {extension} 安装包")
    output.mkdir(parents=True, exist_ok=True)
    target = output / package_name(f"snapshot-{sha[:7]}", suffix)
    if target.exists() or target.is_symlink():
        raise ReleaseError(f"重复的 Snapshot 文件 {target}")
    shutil.copyfile(files[0], target)
    return target


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("platform", choices=SUFFIXES)
    parser.add_argument("source", type=Path)
    args = parser.parse_args()
    print(stage(args.platform, args.source, Path("outgoing"), os.environ["GITHUB_SHA"]))
