#include <windows.h>
#include <windows.media.h>
#include <windows.storage.streams.h>
#include <systemmediatransportcontrolsinterop.h>
#include <shcore.h>
#include <shlwapi.h>
#define NO_SHDOCVW_GUIDS // MinGW already provides CLSID_CUrlHistory via libuuid.
#include <shlobj.h>
#include <propkey.h>
#include <wrl/client.h>
#include <new>
#include "../media.h"

using namespace ABI::Windows::Media;
using namespace ABI::Windows::Storage::Streams;
using ABI::Windows::Foundation::ITypedEventHandler;
using ABI::Windows::Foundation::TimeSpan;
using Microsoft::WRL::ComPtr;

// SetupKit shortcuts point to LMusic.exe, while the process owning SMTC lives
// under versions/<build>/Player.exe. Use the Shell's existing ID for that exact
// launcher, including custom install paths. Never register or alter a shortcut.
static void useLauncherIdentity(const WCHAR *name, const WCHAR *launcher) {
    ComPtr<IShellItem2> item;
    if (FAILED(SHCreateItemFromParsingName(name, nullptr, IID_PPV_ARGS(&item)))) return;
    static constexpr PROPERTYKEY target = INIT_PKEY_Link_TargetParsingPath;
    PWSTR path = nullptr;
    if (FAILED(item->GetString(target, &path))) return;
    bool matches = path && CompareStringOrdinal(path, -1, launcher, -1, TRUE) == CSTR_EQUAL;
    CoTaskMemFree(path);
    PWSTR id = nullptr;
    if (matches && SUCCEEDED(item->GetString(PKEY_AppUserModel_ID, &id))) {
        if (id && *id) SetCurrentProcessExplicitAppUserModelID(id);
        CoTaskMemFree(id);
    }
}

static bool findLauncher(int managed, WCHAR *path) {
    if (managed) {
        DWORD length = GetModuleFileNameW(nullptr, path, MAX_PATH);
        if (!length || length >= MAX_PATH || !PathRemoveFileSpecW(path) ||
            !PathRemoveFileSpecW(path) || !PathRemoveFileSpecW(path)) return false;
    } else {
        // A local development build can share the installed LMusic identity only
        // when the default launcher and its exact Start menu entry both exist.
        if (FAILED(SHGetFolderPathW(nullptr, CSIDL_LOCAL_APPDATA, nullptr, SHGFP_TYPE_CURRENT, path)) ||
            !PathAppendW(path, L"Programs\\LMusic")) return false;
    }
    return PathAppendW(path, L"LMusic.exe") && PathFileExistsW(path);
}

void lm_use_launcher_identity(int managed) {
    // Keep the shell name and its target in one buffer, off the stack so the
    // MSVC object does not pull stack-cookie runtime helpers into MinGW.
    static constexpr WCHAR prefix[] = L"shell:AppsFolder\\";
    constexpr size_t offset = ARRAYSIZE(prefix) - 1;
    auto name = static_cast<WCHAR *>(CoTaskMemAlloc((offset + MAX_PATH) * sizeof(WCHAR)));
    if (!name) return;
    WCHAR *path = name + offset;
    if (findLauncher(managed, path)) {
        CopyMemory(name, prefix, offset * sizeof(WCHAR));
        HRESULT hr = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
        if (SUCCEEDED(hr) || hr == RPC_E_CHANGED_MODE) useLauncherIdentity(name, path);
        if (SUCCEEDED(hr)) CoUninitialize();
    }
    CoTaskMemFree(name);
}

// Keep the object linkable by Kotlin/Native's MinGW linker without an MSVC C++ runtime.
template<class Args, class Interface>
class Handler final : public ITypedEventHandler<SystemMediaTransportControls*, Args*> {
    using Event = ITypedEventHandler<SystemMediaTransportControls*, Args*>;
    LONG refs = 1;
    LMCommand callback;
    void (*dispatch)(LMCommand, Interface *);
public:
    Handler(LMCommand command, void (*invoke)(LMCommand, Interface *)) : callback(command), dispatch(invoke) {}
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void **out) override {
        *out = nullptr;
        if (iid != __uuidof(IUnknown) && iid != __uuidof(IAgileObject) && iid != __uuidof(Event)) return E_NOINTERFACE;
        *out = static_cast<Event*>(this);
        AddRef();
        return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return InterlockedIncrement(&refs); }
    ULONG STDMETHODCALLTYPE Release() override {
        LONG count = InterlockedDecrement(&refs);
        if (!count) HeapFree(GetProcessHeap(), 0, this);
        return count;
    }
    HRESULT STDMETHODCALLTYPE Invoke(ISystemMediaTransportControls*, Interface *args) override {
        dispatch(callback, args);
        return S_OK;
    }
};

template<class T, class... A>
static T *make(A... args) {
    void *memory = HeapAlloc(GetProcessHeap(), 0, sizeof(T));
    return memory ? new (memory) T(args...) : nullptr;
}

struct ClassName {
    HSTRING value = nullptr;
    template<size_t N> ClassName(const WCHAR (&name)[N]) { WindowsCreateString(name, N - 1, &value); }
    ~ClassName() { WindowsDeleteString(value); }
};

struct Session {
    HMODULE shcore = LoadLibraryExW(L"shcore.dll", nullptr, LOAD_LIBRARY_SEARCH_SYSTEM32);
    ComPtr<ISystemMediaTransportControls> controls;
    ComPtr<ISystemMediaTransportControls2> timeline;
    ComPtr<ISystemMediaTransportControlsTimelineProperties> times;
    EventRegistrationToken buttons{}, seek{};
    bool initialized = false, listening = false, seeking = false;
};

static bool connect(Session *s, HWND window, LMCommand callback) {
    ComPtr<ISystemMediaTransportControlsInterop> factory;
    if (FAILED(RoGetActivationFactory(ClassName(RuntimeClass_Windows_Media_SystemMediaTransportControls).value,
        IID_PPV_ARGS(&factory))) || FAILED(factory->GetForWindow(window, IID_PPV_ARGS(&s->controls)))) return false;
    auto buttons = make<Handler<SystemMediaTransportControlsButtonPressedEventArgs, ISystemMediaTransportControlsButtonPressedEventArgs>>(callback,
        [](LMCommand callback, ISystemMediaTransportControlsButtonPressedEventArgs *args) {
            SystemMediaTransportControlsButton button;
            if (FAILED(args->get_Button(&button))) return;
            switch (button) {
                case SystemMediaTransportControlsButton_Play: callback(LM_PLAY, 0); break;
                case SystemMediaTransportControlsButton_Pause: callback(LM_PAUSE, 0); break;
                case SystemMediaTransportControlsButton_Previous: callback(LM_PREVIOUS, 0); break;
                case SystemMediaTransportControlsButton_Next: callback(LM_NEXT, 0); break;
            }
        });
    if (!buttons) return false;
    s->listening = SUCCEEDED(s->controls->add_ButtonPressed(buttons, &s->buttons));
    buttons->Release();
    if (!s->listening) return false;
    ComPtr<IInspectable> properties;
    if (SUCCEEDED(s->controls.As(&s->timeline)) && SUCCEEDED(RoActivateInstance(
        ClassName(RuntimeClass_Windows_Media_SystemMediaTransportControlsTimelineProperties).value,
        &properties)) && SUCCEEDED(properties.As(&s->times))) {
        auto seek = make<Handler<PlaybackPositionChangeRequestedEventArgs, IPlaybackPositionChangeRequestedEventArgs>>(callback,
            [](LMCommand callback, IPlaybackPositionChangeRequestedEventArgs *args) {
                TimeSpan requested;
                if (SUCCEEDED(args->get_RequestedPlaybackPosition(&requested))) callback(LM_SEEK, requested.Duration / 10000);
            });
        if (seek) {
            s->seeking = SUCCEEDED(s->timeline->add_PlaybackPositionChangeRequested(seek, &s->seek));
            seek->Release();
        }
    }
    s->controls->put_IsPlayEnabled(true);
    s->controls->put_IsPauseEnabled(true);
    return true;
}

void *lm_media_open(void *window, LMCommand callback) {
    if (!window) return nullptr;
    auto *s = make<Session>();
    if (!s) return nullptr;
    s->initialized = SUCCEEDED(RoInitialize(RO_INIT_SINGLETHREADED));
    if (connect(s, static_cast<HWND>(window), callback)) return s;
    lm_media_close(s);
    return nullptr;
}

static HSTRING text(const char *input) {
    int count = MultiByteToWideChar(CP_UTF8, 0, input, -1, nullptr, 0);
    HSTRING_BUFFER buffer;
    WCHAR *chars;
    HSTRING result = nullptr;
    if (count > 1 && SUCCEEDED(WindowsPreallocateStringBuffer(count - 1, &chars, &buffer))) {
        MultiByteToWideChar(CP_UTF8, 0, input, -1, chars, count);
        if (FAILED(WindowsPromoteStringBuffer(buffer, &result))) WindowsDeleteStringBuffer(buffer);
    }
    return result;
}

static void artwork(HMODULE library, ISystemMediaTransportControlsDisplayUpdater *updater, const void *png, int size) {
    if (!library) return;
    auto convert = reinterpret_cast<decltype(&CreateRandomAccessStreamOverStream)>(
        GetProcAddress(library, "CreateRandomAccessStreamOverStream"));
    ComPtr<IStream> stream;
    stream.Attach(SHCreateMemStream(static_cast<const BYTE*>(png), size));
    ComPtr<IRandomAccessStream> random;
    ComPtr<IRandomAccessStreamReferenceStatics> factory;
    ComPtr<IRandomAccessStreamReference> reference;
    if (convert && stream && SUCCEEDED(convert(stream.Get(), BSOS_DEFAULT, IID_PPV_ARGS(&random))) &&
        SUCCEEDED(RoGetActivationFactory(ClassName(RuntimeClass_Windows_Storage_Streams_RandomAccessStreamReference).value,
            IID_PPV_ARGS(&factory))) && SUCCEEDED(factory->CreateFromStream(random.Get(), &reference)))
        updater->put_Thumbnail(reference.Get());
}

void lm_media_info(void *handle, const char *title, const char *artist, const void *png, int size) {
    auto *s = static_cast<Session*>(handle);
    s->controls->put_IsEnabled(title != nullptr);
    ComPtr<ISystemMediaTransportControlsDisplayUpdater> updater;
    if (FAILED(s->controls->get_DisplayUpdater(&updater))) return;
    updater->ClearAll();
    if (title) {
        updater->put_Type(MediaPlaybackType_Music);
        ComPtr<IMusicDisplayProperties> music;
        if (SUCCEEDED(updater->get_MusicProperties(&music))) {
            HSTRING name = text(title), performer = text(artist);
            music->put_Title(name);
            music->put_Artist(performer);
            WindowsDeleteString(name);
            WindowsDeleteString(performer);
        }
        if (png && size > 0) artwork(s->shcore, updater.Get(), png, size);
    }
    updater->Update();
}

void lm_media_state(void *handle, int playing, int previous, int next, long long duration, long long position) {
    auto *s = static_cast<Session*>(handle);
    s->controls->put_IsPreviousEnabled(previous);
    s->controls->put_IsNextEnabled(next);
    s->controls->put_PlaybackStatus(playing ? MediaPlaybackStatus_Playing : MediaPlaybackStatus_Paused);
    if (s->times) {
        s->times->put_StartTime({0});
        s->times->put_MinSeekTime({0});
        s->times->put_EndTime({duration * 10000});
        s->times->put_MaxSeekTime({duration * 10000});
        s->times->put_Position({position * 10000});
        s->timeline->UpdateTimelineProperties(s->times.Get());
    }
}

void lm_media_close(void *handle) {
    auto *s = static_cast<Session*>(handle);
    if (s->listening) s->controls->remove_ButtonPressed(s->buttons);
    if (s->seeking) s->timeline->remove_PlaybackPositionChangeRequested(s->seek);
    if (s->controls) {
        s->controls->put_PlaybackStatus(MediaPlaybackStatus_Closed);
        s->controls->put_IsEnabled(false);
    }
    bool initialized = s->initialized;
    s->times.Reset();
    s->timeline.Reset();
    s->controls.Reset();
    if (s->shcore) FreeLibrary(s->shcore);
    HeapFree(GetProcessHeap(), 0, s);
    if (initialized) RoUninitialize();
}
