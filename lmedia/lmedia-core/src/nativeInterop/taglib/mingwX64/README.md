# Windows x64 TagLib

Imported from [cy745/taglib build 35352927590](https://github.com/cy745/taglib/actions/runs/35352927590), commit `cacc8bcf572d6e0f04aa0f38cb17f6c022593702`, Windows x64 MSVC build. Update the import library and all three DLLs from the same build. The Kotlin/Native executable calls the C ABI directly. The DLLs use the x64 Microsoft Visual C++ runtime.

The shared C declarations are in `../include/taglib/tag_c.h`. The file-descriptor adapter in `include/` uses Win32. Gradle embeds the import library in the cinterop KLIB and places the three runtime DLLs alongside the Windows app and media tests. The accompanying TagLib (LGPL or MPL) and zlib license texts are deployed under `licenses/taglib/`.
