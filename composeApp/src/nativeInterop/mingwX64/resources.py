"""Embed the same app icon and product name in the player as in the SetupKit launcher."""

import os
from pathlib import Path
import re
from shutil import copyfile

icons = Path(__file__).resolve().parents[2] / "main/resources/icons"
copyfile(icons / "icon-windows.ico", "player.ico")

version = os.getenv("LMUSIC_FILE_VERSION") or "0.0.0"
if not re.fullmatch(r"\d+\.\d+\.\d+(?:-beta\.\d+)?", version):
    raise ValueError("Invalid Windows version")
numeric = version.split("-")[0].replace(".", ",") + ",0"
Path("player.rc").write_text(f"""
1 ICON "player.ico"
1 VERSIONINFO
FILEVERSION {numeric}
PRODUCTVERSION {numeric}
FILETYPE 1
BEGIN
    BLOCK "StringFileInfo"
    BEGIN
        BLOCK "040904B0"
        BEGIN
            VALUE "FileDescription", "LMusic"
            VALUE "FileVersion", "{version}"
            VALUE "ProductName", "LMusic"
            VALUE "ProductVersion", "{version}"
            VALUE "InternalName", "LMusic"
        END
    END
    BLOCK "VarFileInfo"
    BEGIN
        VALUE "Translation", 0x0409, 1200
    END
END
""", encoding="ascii")
