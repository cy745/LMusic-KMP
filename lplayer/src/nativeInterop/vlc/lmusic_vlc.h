#pragma once
#ifdef _WIN32
#include <windows.h>
#define LM_SYMBOL GetProcAddress
#define LM_UNLOAD FreeLibrary
#else
#include <dlfcn.h>
#define LM_SYMBOL dlsym
#define LM_UNLOAD dlclose
#endif
#include <stdint.h>
#include <stddef.h>
#include <wchar.h>
#include <stdlib.h>

// Public libVLC 3 ABI. Load the private distribution alongside the executable.
typedef int (*lm_open_cb)(void *, void **, uint64_t *);
typedef ptrdiff_t (*lm_read_cb)(void *, unsigned char *, size_t);
typedef int (*lm_seek_cb)(void *, uint64_t);
typedef void (*lm_close_cb)(void *);

#define LM_VLC_FUNCTIONS(X) \
    X(void *, new, (int, const char *const *)) \
    X(void, release, (void *)) \
    X(void *, media_new_path, (void *, const char *)) \
    X(void *, media_new_location, (void *, const char *)) \
    X(void *, media_new_callbacks, (void *, lm_open_cb, lm_read_cb, lm_seek_cb, lm_close_cb, void *)) \
    X(void, media_add_option, (void *, const char *)) \
    X(void, media_release, (void *)) \
    X(void *, media_player_new_from_media, (void *)) \
    X(void, media_player_release, (void *)) \
    X(int, media_player_play, (void *)) \
    X(void, media_player_set_pause, (void *, int)) \
    X(void, media_player_stop, (void *)) \
    X(int, media_player_can_pause, (void *)) \
    X(int, media_player_is_seekable, (void *)) \
    X(int, media_player_get_state, (void *)) \
    X(int64_t, media_player_get_time, (void *)) \
    X(int64_t, media_player_get_length, (void *)) \
    X(void, media_player_set_time, (void *, int64_t)) \
    X(void, media_player_set_position, (void *, float)) \
    X(int, audio_get_track, (void *)) \
    X(int, audio_set_volume, (void *, int))

typedef struct {
    void *module;
#define LM_FIELD(ret, name, args) ret (*name##_fn) args;
    LM_VLC_FUNCTIONS(LM_FIELD)
#undef LM_FIELD
} lm_vlc_api;

static inline lm_vlc_api *lm_vlc_open(void) {
#ifdef _WIN32
    wchar_t path[32768];
    DWORD n = GetModuleFileNameW(NULL, path, 32768);
    if (!n || n >= 32768) return NULL;
    wchar_t *file = wcsrchr(path, L'\\');
    const wchar_t suffix[] = L"\\vlc\\libvlc.dll";
    if (!file || (size_t)(file - path) + sizeof(suffix) / sizeof(wchar_t) > 32768) return NULL;
    wcscpy(file, suffix);
    HMODULE module = LoadLibraryExW(path, NULL, LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32);
#elif defined(__APPLE__)
    void *module = dlopen("@executable_path/../Frameworks/libvlc.dylib", RTLD_NOW | RTLD_LOCAL);
#else
    void *module = dlopen("libvlc.so.5", RTLD_NOW | RTLD_LOCAL);
#endif
    if (!module) return NULL;
    lm_vlc_api *api = (lm_vlc_api *)calloc(1, sizeof(*api));
    if (api) {
        api->module = module;
#define LM_BIND(ret, name, args) \
        api->name##_fn = (ret (*) args)LM_SYMBOL(module, "libvlc_" #name); \
        if (!api->name##_fn) goto failed;
        LM_VLC_FUNCTIONS(LM_BIND)
#undef LM_BIND
        return api;
    }
failed:
    free(api);
    LM_UNLOAD(module);
    return NULL;
}

static inline void *lm_vlc_instance(lm_vlc_api *api) {
    const char *args[] = {"--no-video", "--no-spu", "--no-osd", "--no-media-library", "--ignore-config"};
    return api->new_fn(sizeof(args) / sizeof(args[0]), args);
}
