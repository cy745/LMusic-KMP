# Adapted for LMusic from cy745/setupkit-kmp@54e58c4 (Apache-2.0).
"""Rebuild exactly Okio 3.18.2 from its published sources for Windows data.kres sharing."""
import hashlib
import io
import json
import subprocess
import tempfile
import tomllib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCES = "18b249cecb35b104bd8cfe79505e9bd8923dcb8bc47f0afe1b0c4850cada133a"
WINDOWS = "mingwX64Main/okio/WindowsPosixVariant.kt"


def reader_source(source):
    start = source.index("internal actual fun PosixFileSystem.variantOpenReadOnly(")
    end = source.index("\n}", start) + 1
    mode = "\n    dwShareMode = FILE_SHARE_WRITE.toUInt(),\n"
    if source[start:end].count("dwShareMode") != 1 or mode not in source[start:end]:
        raise ValueError("unexpected read-only sharing")
    return source[:start] + source[start:end].replace(
        mode, '\n    dwShareMode = if (file.name == "data.kres") '
              '(platform.windows.FILE_SHARE_READ or FILE_SHARE_WRITE).toUInt() else FILE_SHARE_WRITE.toUInt(),\n'
    ) + source[end:]


def build_reader(output, sources, control=False):
    data = sources.read_bytes()
    if hashlib.sha256(data).hexdigest() != SOURCES:
        raise ValueError("review Okio mingwx64 sources before rebuilding")
    with tempfile.TemporaryDirectory(dir=output) as tmp:
        directory = Path(tmp)
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            for path in archive.namelist():
                if path.endswith(".kt"):
                    archive.extract(path, directory)
        path = directory / WINDOWS
        if not control:
            path.write_text(reader_source(path.read_text("utf8")), encoding="utf8", newline="\n")
        print("Okio variant", "control" if control else "shared data.kres", hashlib.sha256(path.read_bytes()).hexdigest())
        compile_okio(directory)
        install_okio(output, directory / "okio.klib", "3.18.2-control" if control else "3.18.2-kres")


def compile_okio(directory):
    fragments = ["common", "nonJvm", "native", "windows"]
    options = ["-produce", "library", "-target", "mingw_x64", "-module-name", "com.squareup.okio:okio",
               "-Xshort-module-name=okio", "-Xmulti-platform", "-Xexpect-actual-classes", "-o", "okio",
               "-Xfragments=" + ",".join(fragments)]
    options += [f"-Xfragment-refines={b}:{a}" for a, b in zip(fragments, fragments[1:])]
    options += ["-opt-in=" + k for k in ("kotlinx.cinterop.ExperimentalForeignApi", "kotlin.experimental.ExperimentalNativeApi",
                                      "kotlinx.cinterop.BetaInteropApi", "kotlin.ExperimentalUnsignedTypes", "kotlin.contracts.ExperimentalContracts")]
    for source in sorted(directory.rglob("*.kt")):
        path = source.relative_to(directory)
        fragment = {"mingwX64Main": "windows", "nativeMain": "native", "nonJvmMain": "nonJvm",
                    "nonAppleMain": "native", "nonJsMain": "nonJvm", "hashFunctions": "nonJvm",
                    "commonMain": "common", "zlibMain": "common", "systemFileSystemMain": "common"}[path.parts[0]]
        options.extend([f"-Xfragment-sources={fragment}:{path.as_posix()}", path.as_posix()])
    (directory / "options.txt").write_text("\n".join(options), encoding="ascii")
    with (ROOT / "gradle/libs.versions.toml").open("rb") as catalog:
        kotlin = tomllib.load(catalog)["versions"]["kotlin"]
    compiler = Path.home() / f".konan/kotlin-native-prebuilt-windows-x86_64-{kotlin}/bin/kotlinc-native.bat"
    subprocess.run([compiler, "@options.txt"], cwd=directory, check=True, timeout=120)


def install_okio(output, lib, version):
    repo = output / "framework/dev/nativedesktop/player/okio" / version
    repo.mkdir(parents=True, exist_ok=True)
    meta = {"formatVersion":"1.1","component":{
        "group":"dev.nativedesktop.player","module":"okio","version":version
    },"variants":[{"name":"mingwX64ApiElements","attributes":{
        "org.gradle.category":"library","org.gradle.usage":"kotlin-api",
        "org.jetbrains.kotlin.platform.type":"native","org.jetbrains.kotlin.native.target":"mingw_x64"
    }}]}
    target = repo / f"okio-{version}.klib"
    data = lib.read_bytes()
    target.write_bytes(data)
    digest = hashlib.sha256(data).hexdigest()
    meta["variants"][0]["files"] = [dict(name=target.name, url=target.name, size=len(data), sha256=digest)]
    (repo / f"okio-{version}.module").write_text(json.dumps(meta, indent=2), encoding="utf8")
    print(version, digest)


if __name__ == "__main__":
    out = ROOT / "build/release/reader"
    out.mkdir(parents=True, exist_ok=True)
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1/com.squareup.okio/okio-mingwx64/3.18.2"
    build_reader(out, next(cache.rglob("*-sources.jar")))
