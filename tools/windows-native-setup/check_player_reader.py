# Adapted for LMusic from cy745/setupkit-kmp@54e58c4 (Apache-2.0).
"""Check the isolated reader edit and artifact gate without running a compiler."""
import hashlib
import io
import json
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

from player_okio import WINDOWS, build_reader, install_okio, reader_source

MODE = "dwShareMode = FILE_SHARE_WRITE.toUInt(),"
READ = "internal actual fun PosixFileSystem.variantOpenReadOnly(file: Path): FileHandle {\n    " + MODE + "\n}\n"
WRITE = READ.replace("OpenReadOnly", "OpenReadWrite")
SHARED = ('dwShareMode = if (file.name == "data.kres") '
          '(platform.windows.FILE_SHARE_READ or FILE_SHARE_WRITE).toUInt() else FILE_SHARE_WRITE.toUInt(),')


class PlayerReaderTest(unittest.TestCase):
    def test_changes_only_read_only_archive(self):
        self.assertEqual(reader_source(READ + WRITE), READ.replace(MODE, SHARED) + WRITE)
        for mode in ("", MODE + " + 0u", MODE + "\n    " + MODE, "dwShareMode = 0u,"):
            with self.subTest(mode=mode), self.assertRaises(ValueError):
                reader_source(READ.replace(MODE, mode) + WRITE)
        with self.assertRaises(ValueError):
            reader_source(WRITE)

    def test_wrong_digest_rejected_before_extract_compile_or_install(self):
        with tempfile.TemporaryDirectory() as root:
            base = Path(root)
            jar = base / "sources.jar"
            jar.write_bytes(b"wrong")
            with mock.patch("player_okio.zipfile.ZipFile") as extract, self.assertRaises(ValueError):
                build_reader(base, jar)
            extract.assert_not_called()
            self.assertEqual(list(base.iterdir()), [jar])

    def test_rebuild_replaces_existing_reader_and_its_digest(self):
        with tempfile.TemporaryDirectory() as root:
            base = Path(root)
            lib = base / "reader.klib"
            for data in (b"first", b"rebuilt"):
                lib.write_bytes(data)
                install_okio(base, lib, "3.18.2-kres")
                module, = base.rglob("*.module")
                artifact, = json.loads(module.read_text("utf8"))["variants"][0]["files"]
                self.assertEqual((module.parent / artifact["url"]).read_bytes(), data)
                self.assertEqual(artifact["sha256"], hashlib.sha256(data).hexdigest())

    def test_control_and_shared_inputs(self):
        with tempfile.TemporaryDirectory() as root:
            base = Path(root)
            jar = base / "sources.jar"
            with zipfile.ZipFile(jar, "w") as archive:
                archive.writestr(WINDOWS, READ + WRITE)
                archive.writestr("commonMain/okio/Other.kt", READ)
            data = jar.read_bytes()
            for control in (True, False):
                def compile_step(directory):
                    self.assertEqual(directory.parent.resolve(), base.resolve())
                    self.assertEqual((directory / WINDOWS).read_text("utf8"),
                                     (READ if control else READ.replace(MODE, SHARED)) + WRITE)
                    self.assertEqual((directory / "commonMain/okio/Other.kt").read_text("utf8"), READ)

                with mock.patch("player_okio.SOURCES", hashlib.sha256(data).hexdigest()), \
                        mock.patch("player_okio.compile_okio", side_effect=compile_step) as compiler, \
                        mock.patch("player_okio.install_okio") as install, mock.patch("sys.stdout", io.StringIO()):
                    build_reader(base, jar, control)
                compiler.assert_called_once()
                install.assert_called_once()
                self.assertEqual(install.call_args.args[-1], "3.18.2-control" if control else "3.18.2-kres")
                self.assertEqual(jar.read_bytes(), data)
                self.assertEqual(list(base.iterdir()), [jar])


if __name__ == "__main__":
    unittest.main()
