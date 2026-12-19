// Immediate, read-only MSI checks. No scripts, file writes or cleanup run on the user's machine.
#define UNICODE
#define _UNICODE
#include <windows.h>
#include <msiquery.h>
#include <string>
#include <stdexcept>

namespace {
using std::wstring;
constexpr wchar_t family[] = L"{D393693D-932A-368F-8F60-496253A4A739}";
constexpr wchar_t legacyFamily[] = L"{65B349C7-43D5-3CD8-A072-57E4811AB896}";

void require(bool valid) {
    if (!valid) throw std::runtime_error("Invalid or inaccessible installation path");
}

UINT reject(MSIHANDLE session, const wchar_t* message) {
    PMSIHANDLE record = MsiCreateRecord(0);
    MsiRecordSetString(record, 0, message);
    MsiProcessMessage(session, INSTALLMESSAGE_ERROR, record);
    return ERROR_INSTALL_FAILURE;
}

bool same(const wstring& a, const wstring& b) {
    return CompareStringOrdinal(a.c_str(), -1, b.c_str(), -1, TRUE) == CSTR_EQUAL;
}

wstring registeredLocation(const wchar_t* product) {
    wchar_t buffer[32768]{};
    DWORD size = ARRAYSIZE(buffer);
    require(MsiGetProductInfo(product, INSTALLPROPERTY_INSTALLLOCATION, buffer, &size) == ERROR_SUCCESS && size);
    return buffer;
}

// Trust only Windows Installer's registered location for this specific upgrade family.
// Command-line properties (including WIX_UPGRADE_DETECTED) are not proof of ownership.
wstring previousParent() {
    wchar_t product[39]{};
    UINT status = MsiEnumRelatedProducts(family, 0, 0, product);
    if (status == ERROR_NO_MORE_ITEMS) return {};
    require(status == ERROR_SUCCESS);
    auto path = registeredLocation(product);
    if (!path.empty() && path.back() == L'\\') path.pop_back();
    auto slash = path.rfind(L'\\');
    require(slash != wstring::npos && same(path.substr(slash + 1), L"LMusic"));
    return path.substr(0, slash + 1);
}

wstring target(MSIHANDLE session, const wchar_t* id) {
    wchar_t path[32768]{};
    DWORD size = ARRAYSIZE(path);
    require(MsiGetTargetPath(session, id, path, &size) == ERROR_SUCCESS && size > 3);
    return path;
}

bool missing(DWORD error) {
    return error == ERROR_FILE_NOT_FOUND || error == ERROR_PATH_NOT_FOUND;
}

// Resolve the deepest existing ancestor so aliases (including short names and
// drive mappings) cannot conceal an overlap. Keep missing descendants in the comparison.
wstring canonicalFolder(const wstring& input) {
    require(input.size() >= 3 && input[1] == L':' && input[2] == L'\\');
    wchar_t buffer[32768]{};
    DWORD size = GetFullPathName(input.c_str(), ARRAYSIZE(buffer), buffer, nullptr);
    require(size && size < ARRAYSIZE(buffer));
    wstring path(buffer), suffix;
    if (path.size() > 3 && path.back() == L'\\') path.pop_back();
    for (;;) {
        HANDLE dir = CreateFile(path.c_str(), 0, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                                nullptr, OPEN_EXISTING, FILE_FLAG_BACKUP_SEMANTICS, nullptr);
        if (dir != INVALID_HANDLE_VALUE) {
            size = GetFinalPathNameByHandle(dir, buffer, ARRAYSIZE(buffer), VOLUME_NAME_GUID);
            CloseHandle(dir);
            require(size && size < ARRAYSIZE(buffer));
            wstring resolved(buffer);
            if (resolved.back() != L'\\') resolved += L'\\';
            return resolved + suffix;
        }
        require(missing(GetLastError()) && path.size() > 3);
        auto slash = path.rfind(L'\\');
        require(slash != wstring::npos && slash >= 2);
        suffix = path.substr(slash + 1) + L"\\" + suffix;
        path.resize(slash == 2 ? 3 : slash);
    }
}

// An independently launched legacy uninstaller can still recursively delete its directory.
void checkLegacyOverlap(const wstring& root) {
    wchar_t product[39]{};
    for (DWORD i = 0; ; ++i) {
        UINT status = MsiEnumRelatedProducts(legacyFamily, 0, i, product);
        if (status == ERROR_NO_MORE_ITEMS) return;
        require(status == ERROR_SUCCESS);
        auto legacy = canonicalFolder(registeredLocation(product));
        auto current = canonicalFolder(root);
        require(!same(current.substr(0, legacy.size()), legacy) &&
                !same(legacy.substr(0, current.size()), current));
    }
}

bool emptyOrAbsent(const wstring& path) {
    WIN32_FIND_DATA data{};
    HANDLE search = FindFirstFile((path + L"*").c_str(), &data);
    if (search == INVALID_HANDLE_VALUE) return missing(GetLastError());
    do {
        if (wcscmp(data.cFileName, L".") && wcscmp(data.cFileName, L"..")) {
            FindClose(search);
            return false;
        }
    } while (FindNextFile(search, &data));
    DWORD error = GetLastError();
    FindClose(search);
    return error == ERROR_NO_MORE_FILES;
}

void checkFolder(const wstring& path) {
    DWORD attributes = GetFileAttributes(path.c_str());
    if (attributes == INVALID_FILE_ATTRIBUTES) require(missing(GetLastError()));
    else require((attributes & FILE_ATTRIBUTE_DIRECTORY) && !(attributes & FILE_ATTRIBUTE_REPARSE_POINT));
}

// Also check maintenance and uninstall. A junction replacing an owned subdirectory
// must never redirect MSI file removal into a different tree.
void checkTree(MSIHANDLE session, const wstring& root) {
    require(root.size() > 3 && root[1] == L':' && root[2] == L'\\');
    require(GetDriveType(root.substr(0, 3).c_str()) == DRIVE_FIXED);
    for (size_t i = 3; i < root.size(); ++i) {
        if (root[i] == L'\\') checkFolder(root.substr(0, i));
    }
    PMSIHANDLE db = MsiGetActiveDatabase(session);
    PMSIHANDLE view;
    require(MsiDatabaseOpenView(db, L"SELECT `Directory` FROM `Directory`", &view) == ERROR_SUCCESS);
    require(MsiViewExecute(view, 0) == ERROR_SUCCESS);
    for (;;) {
        PMSIHANDLE row;
        UINT status = MsiViewFetch(view, &row);
        if (status == ERROR_NO_MORE_ITEMS) break;
        require(status == ERROR_SUCCESS);
        wchar_t id[80]{};
        DWORD length = ARRAYSIZE(id);
        require(MsiRecordGetString(row, 1, id, &length) == ERROR_SUCCESS);
        if (wcsncmp(id, L"dir", 3) != 0) continue;
        auto path = target(session, id);
        require(same(path.substr(0, root.size()), root));
        checkFolder(path.substr(0, path.size() - 1));
    }
}
}

extern "C" __declspec(dllexport) UINT __stdcall RestoreParent(MSIHANDLE session) {
    try {
        auto prior = previousParent();
        if (!prior.empty()) {
            wchar_t empty[1]{};
            DWORD length = ARRAYSIZE(empty);
            UINT status = MsiGetProperty(session, L"INSTALLDIR", empty, &length);
            require(status == ERROR_SUCCESS || status == ERROR_MORE_DATA);
            if (status == ERROR_SUCCESS && !length)
                require(MsiSetProperty(session, L"INSTALLDIR", prior.c_str()) == ERROR_SUCCESS);
        }
        return ERROR_SUCCESS;
    } catch (...) {
        return reject(session, L"LMUSIC_UNSAFE_DIRECTORY: Cannot verify the existing LMusic installation.");
    }
}

extern "C" __declspec(dllexport) UINT __stdcall CheckDirectory(MSIHANDLE session) {
    try {
        const auto parent = target(session, L"INSTALLDIR");
        const auto root = target(session, L"ApplicationFolder");
        require(same(root, parent + L"LMusic\\"));
        checkTree(session, root);
        // A subsequently installed legacy product must not prevent removal of the safe MSI.
        if (!MsiGetMode(session, MSIRUNMODE_MAINTENANCE)) checkLegacyOverlap(root);
        const auto prior = previousParent();
        if (!prior.empty()) require(same(parent, prior));
        else {
            require(same(parent, target(session, L"ProgramFiles64Folder")) || emptyOrAbsent(parent));
            require(emptyOrAbsent(root));
        }
        return ERROR_SUCCESS;
    } catch (...) {
        return reject(session, L"LMUSIC_UNSAFE_DIRECTORY: Choose an empty local folder or the default location. "
                               L"Keep upgrades at the original path. Avoid linked folders and legacy installation trees.");
    }
}
