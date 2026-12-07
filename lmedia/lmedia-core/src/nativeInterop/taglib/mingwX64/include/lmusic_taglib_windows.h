#pragma once

#include <windows.h>
#include <io.h>
#include <stdlib.h>
#include "tag_c.h"

/* The caller owns fd. TagLib opens and releases its own handle. */
static inline TagLib_File *lmusic_taglib_open_fd(int fd) {
    if (fd < 0) return NULL;
    HANDLE handle = (HANDLE)_get_osfhandle(fd);
    if (handle == INVALID_HANDLE_VALUE) return NULL;
    DWORD capacity = GetFinalPathNameByHandleW(handle, NULL, 0, FILE_NAME_NORMALIZED);
    if (!capacity) return NULL;
    wchar_t *path = (wchar_t *)calloc(capacity, sizeof(wchar_t));
    if (!path) return NULL;
    DWORD length = GetFinalPathNameByHandleW(handle, path, capacity, FILE_NAME_NORMALIZED);
    TagLib_File *file = length && length < capacity ? taglib_file_new_wchar(path) : NULL;
    free(path);
    return file;
}
