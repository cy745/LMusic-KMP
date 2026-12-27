@echo off
setlocal
for /f "tokens=*" %%i in ('"%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath') do set "VSROOT=%%i"
if not defined VSROOT exit /b 1
call "%VSROOT%\VC\Auxiliary\Build\vcvars64.bat" >nul || exit /b 1
rem MSVC STL headers otherwise inject a libcpmt pragma even with /Zl. MinGW supplies the CRT.
cl /nologo /D_USE_ANSI_CPP /std:c++17 /utf-8 /O1 /Zl /GR- /c "%~dp0media.cpp" /Fo"%~1"
