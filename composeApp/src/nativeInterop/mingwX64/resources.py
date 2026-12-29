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
# Kotlin/Native passes UTF-8 paths to the narrow CRT calls in kotlinx.io.
# Keep the encoding local to Player.exe, including when launched without SetupKit.
Path("player.manifest").write_text("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0">
    <application xmlns="urn:schemas-microsoft-com:asm.v3">
        <windowsSettings>
            <activeCodePage xmlns="http://schemas.microsoft.com/SMI/2019/WindowsSettings">UTF-8</activeCodePage>
        </windowsSettings>
    </application>
</assembly>
""", encoding="ascii")
Path("player.rc").write_text(f"""
1 ICON "player.ico"
1 24 "player.manifest"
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
