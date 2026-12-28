#include <shellapi.h>
#include <shobjidl.h>

// Development/portable launches bypass SetupKit. Only address the same executable.
#define LM_TRAY_CALLBACK (WM_APP + 718)
static inline bool lm_reopen_player(void) {
    wchar_t self[MAX_PATH], path[MAX_PATH];
    DWORD length = GetModuleFileNameW(NULL, self, MAX_PATH);
    if (!length || length >= MAX_PATH) return false;
    HWND w = NULL;
    while ((w = FindWindowExW(NULL, w, L"LMusicSDLWindow", NULL))) {
        if (!GetPropW(w, L"LMusic.Main")) continue;
        DWORD pid = 0, size = MAX_PATH;
        GetWindowThreadProcessId(w, &pid);
        HANDLE app = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
        if (!app) continue;
        bool match = QueryFullProcessImageNameW(app, 0, path, &size) &&
                     CompareStringOrdinal(path, -1, self, -1, TRUE) == CSTR_EQUAL;
        CloseHandle(app);
        if (match) {
            AllowSetForegroundWindow(pid);
            return PostMessageW(w, LM_TRAY_CALLBACK, 0, WM_LBUTTONUP) != 0;
        }
    }
    return false;
}

typedef struct {
    NOTIFYICONDATAW data;
    HICON largeIcon;
    UINT restart;
    bool registered;
    HWND relay;
    void *context;
    void (*event)(void *, int);
} LmTray;

enum { LM_TRAY_SHOW, LM_TRAY_MENU, LM_TRAY_TOGGLE, LM_TRAY_CLOSE, LM_TRAY_EXIT,
       LM_TRAY_MINIMIZED, LM_TRAY_RESTORED, LM_TRAY_LOST };

static inline void lm_tray_add(LmTray *t) {
    t->registered = Shell_NotifyIconW(NIM_ADD, &t->data) ||
                    Shell_NotifyIconW(NIM_MODIFY, &t->data);
    if (t->registered) KillTimer(t->data.hWnd, (UINT_PTR)t);
    else SetTimer(t->data.hWnd, (UINT_PTR)t, 3000, NULL);
}

// SetupKit activates only visible, unowned, non-tool HWNDs in Player.exe.
// Keep a zero-area activation target while SDL's real window is hidden.
static LRESULT CALLBACK lm_relay_proc(HWND w, UINT msg, WPARAM wp, LPARAM lp) {
    if (msg == WM_CREATE)
        SetWindowLongPtrW(w, GWLP_USERDATA, (LONG_PTR)((CREATESTRUCTW *)lp)->lpCreateParams);
    LmTray *t = (LmTray *)GetWindowLongPtrW(w, GWLP_USERDATA);
    if (t && msg == WM_ACTIVATE && LOWORD(wp) != WA_INACTIVE)
        PostMessageW(t->data.hWnd, t->data.uCallbackMessage, 0, WM_LBUTTONUP);
    if (t && msg == WM_CLOSE) { PostMessageW(t->data.hWnd, WM_CLOSE, 0, 0); return 0; }
    return DefWindowProcW(w, msg, wp, lp);
}

static inline bool lm_tray_relay(LmTray *t) {
    if (!t->relay) {
        WNDCLASSW cls = {0};
        cls.lpfnWndProc = lm_relay_proc;
        cls.hInstance = GetModuleHandleW(NULL);
        cls.lpszClassName = L"LMusic.Reopen";
        RegisterClassW(&cls);
        t->relay = CreateWindowExW(0, cls.lpszClassName, L"", WS_POPUP, 0,0,0,0,
                                    NULL,NULL,cls.hInstance,t);
    }
    if (!t->relay) return false;
    ShowWindow(t->relay, SW_SHOWNOACTIVATE);
    ITaskbarList *list = NULL;
    if (SUCCEEDED(CoCreateInstance(&CLSID_TaskbarList, NULL, CLSCTX_INPROC_SERVER,
                                   &IID_ITaskbarList, (void **)&list))) {
        if (SUCCEEDED(ITaskbarList_HrInit(list))) ITaskbarList_DeleteTab(list, t->relay);
        ITaskbarList_Release(list);
    }
    return true;
}

static inline void lm_tray_restored(LmTray *t) {
    if (t->relay) ShowWindow(t->relay, SW_HIDE);
}

static LRESULT CALLBACK lm_tray_proc(HWND w, UINT msg, WPARAM wp, LPARAM lp,
                                      UINT_PTR id, DWORD_PTR ref) {
    LmTray *t = (LmTray *)ref;
    if (msg == t->data.uCallbackMessage) {
        switch (lp) {
            case WM_LBUTTONUP: t->event(t->context, LM_TRAY_SHOW); break;
            case WM_MBUTTONUP: t->event(t->context, LM_TRAY_TOGGLE); break;
            case WM_RBUTTONUP: t->event(t->context, LM_TRAY_MENU); break;
        }
        return 0;
    }
    if ((t->restart && msg == t->restart) || (msg == WM_TIMER && wp == id)) {
        lm_tray_add(t);
        if (!t->registered) t->event(t->context, LM_TRAY_LOST);
        else if (t->relay && IsWindowVisible(t->relay)) lm_tray_relay(t);
        return 0;
    }
    if (msg == WM_SIZE)
        t->event(t->context, wp == SIZE_MINIMIZED ? LM_TRAY_MINIMIZED : LM_TRAY_RESTORED);
    if (msg == WM_SYSCOMMAND && (wp & 0xfff0) == SC_CLOSE) {
        t->event(t->context, LM_TRAY_CLOSE);
        return 0;
    }
    if (msg == WM_QUERYENDSESSION) return TRUE;
    if (msg == WM_ENDSESSION && wp) t->event(t->context, LM_TRAY_EXIT);
    return DefSubclassProc(w, msg, wp, lp);
}

static inline LmTray *lm_tray_open(void *window, void *ctx, void (*event)(void *, int)) {
    LmTray *t = calloc(1, sizeof(LmTray));
    if (!t) return NULL;
    HWND w = (HWND)window;
    if (!SetWindowSubclass(w, lm_tray_proc, (UINT_PTR)t, (DWORD_PTR)t)) { free(t); return NULL; }
    t->context = ctx;
    t->event = event;
    t->restart = RegisterWindowMessageW(L"TaskbarCreated");
    t->data.cbSize = sizeof(t->data);
    t->data.hWnd = w;
    t->data.uID = 1;
    t->data.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
    SetPropW(w, L"LMusic.Main", (HANDLE)1);
    t->data.uCallbackMessage = LM_TRAY_CALLBACK;
    lstrcpyW(t->data.szTip, L"LMusic");
    // The tray and window use the same multi-resolution resource as Explorer.
    HINSTANCE app = GetModuleHandleW(NULL);
    t->largeIcon = LoadImageW(app, MAKEINTRESOURCEW(1), IMAGE_ICON,
                              GetSystemMetrics(SM_CXICON), GetSystemMetrics(SM_CYICON), 0);
    if (t->largeIcon) SendMessageW(w, WM_SETICON, ICON_BIG, (LPARAM)t->largeIcon);
    t->data.hIcon = LoadImageW(app, MAKEINTRESOURCEW(1), IMAGE_ICON,
                               GetSystemMetrics(SM_CXSMICON), GetSystemMetrics(SM_CYSMICON), 0);
    if (t->data.hIcon) {
        SendMessageW(w, WM_SETICON, ICON_SMALL, (LPARAM)t->data.hIcon);
        lm_tray_add(t);
    }
    return t;
}

static inline void lm_tray_tip(LmTray *t, const wchar_t *tip) {
    lstrcpynW(t->data.szTip, tip, ARRAYSIZE(t->data.szTip));
    if (t->registered && !Shell_NotifyIconW(NIM_MODIFY, &t->data)) lm_tray_add(t);
}

static inline void lm_tray_close(LmTray *t) {
    RemovePropW(t->data.hWnd, L"LMusic.Main");
    RemoveWindowSubclass(t->data.hWnd, lm_tray_proc, (UINT_PTR)t);
    KillTimer(t->data.hWnd, (UINT_PTR)t);
    if (t->relay) DestroyWindow(t->relay);
    Shell_NotifyIconW(NIM_DELETE, &t->data);
    if (t->largeIcon) {
        SendMessageW(t->data.hWnd, WM_SETICON, ICON_BIG, 0);
        DestroyIcon(t->largeIcon);
    }
    if (t->data.hIcon) {
        SendMessageW(t->data.hWnd, WM_SETICON, ICON_SMALL, 0);
        DestroyIcon(t->data.hIcon);
    }
    free(t);
}

static inline void lm_panel_style(void *handle) {
    HWND w = handle;
    LONG_PTR style = GetWindowLongPtrW(w, GWL_EXSTYLE);
    SetWindowLongPtrW(w, GWL_EXSTYLE, (style & ~WS_EX_APPWINDOW) | WS_EX_TOOLWINDOW);
    // The CPU presentation path can be opaque. Clip the HWND itself to the
    // 17 dp Compose corners, using the actual width (310 dp) even on small displays.
    RECT bounds;
    if (GetWindowRect(w, &bounds)) {
        int width = bounds.right - bounds.left, height = bounds.bottom - bounds.top;
        int diameter = MulDiv(width, 34, 310);
        HRGN shape = CreateRoundRectRgn(0, 0, width + 1, height + 1, diameter, diameter);
        if (shape && !SetWindowRgn(w, shape, TRUE)) DeleteObject(shape);
    }
    SetForegroundWindow(w);
}
