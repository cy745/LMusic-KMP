"""Measure live resize on the Windows desktop. Run with the path to composeApp.exe.

Requires pywin32 and numpy. The test moves the real mouse for resize and presentation handoff checks on a
fresh LMusic window and restores the cursor on exit. Run on an unlocked desktop.
"""

import argparse
import ctypes
import subprocess
import sys
import threading
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from pathlib import Path

import numpy as np
import win32api
import win32con
import win32gui
import win32process
import win32ui


def wait_for_window(process):
    def collect(hwnd, matches):
        if (win32process.GetWindowThreadProcessId(hwnd)[1] == process.pid
                and win32gui.IsWindowVisible(hwnd)
                and win32gui.GetWindowText(hwnd).startswith("LMusic")):
            matches.append(hwnd)

    deadline = time.monotonic() + 30
    while process.poll() is None and time.monotonic() < deadline:
        matches = []
        win32gui.EnumWindows(collect, matches)
        if matches:
            return matches[0]
        time.sleep(0.1)
    raise RuntimeError("LMusic did not open a visible window")


@contextmanager
def desktop_reader():
    handle = win32gui.GetDC(0)
    desktop = win32ui.CreateDCFromHandle(handle)
    dest = desktop.CreateCompatibleDC()

    def read(x, y, width, height):
        bitmap = win32ui.CreateBitmap()
        bitmap.CreateCompatibleBitmap(desktop, width, height)
        previous = dest.SelectObject(bitmap)
        try:
            # CAPTUREBLT includes layered windows in the desktop capture.
            dest.BitBlt((0, 0), (width, height), desktop, (x, y), win32con.SRCCOPY | 0x40000000)
            bgra = np.frombuffer(bitmap.GetBitmapBits(True), dtype=np.uint8)
            return bgra.reshape(height, width, 4)[:, :, 2::-1]
        finally:
            dest.SelectObject(previous)
            win32gui.DeleteObject(bitmap.GetHandle())

    try:
        yield read
    finally:
        dest.DeleteDC()
        win32gui.ReleaseDC(0, handle)


def runs(mask):
    changes = np.flatnonzero(np.diff(np.r_[False, mask, False]))
    return zip(changes[::2], changes[1::2])


def dimensions(image, colors, scale=1):
    px = lambda dp: round(dp * scale)
    # Locate the title logo within the desktop image itself. Window coordinates
    # queried during capture can already belong to a newer frame.
    sidebar, page = colors
    red, green, blue = image.transpose(2, 0, 1)
    logo = (red > 185) & (green < 135) & (blue < 130) & (red.astype(int) - green > 80)
    count = logo.sum(axis=1)
    for top, bottom in runs((count >= px(8)) & (count <= px(27))):
        row = bottom + px(5)
        if not (px(7) <= bottom - top <= px(25) and row < len(image)):
            continue
        scanline = image[row].astype(int)
        for left, right in runs(np.all(abs(scanline - sidebar) <= 1, axis=1)):
            if not (px(170) <= right - left <= px(310) and right + 4 < len(scanline)):
                continue
            if np.any(abs(scanline[right + 4] - page) > 1):
                continue
            # GPU and raster blending of the translucent sidebar can round a
            # channel one level apart. Keep geometry comparisons pixel-exact.
            for start, end in runs(np.all(abs(image[:, left + px(90)] - sidebar) <= 1, axis=1)):
                if start <= top < end:
                    # The sidebar can stay correct while the last caption button gets clipped.
                    # Measure the button and the far edge from this same desktop image.
                    title_row = np.all(abs(image[start + px(6)] - page) <= 1, axis=1)
                    for begin, edge in runs(title_row):
                        if not (begin <= right + 4 < edge < image.shape[1] and edge - left >= 600):
                            continue
                        buttons = image[start + px(12):start + px(24), edge - px(96):edge].astype(int)
                        marked = np.any(np.max(abs(buttons - page), axis=2) > 55, axis=0)
                        columns = np.flatnonzero(marked)
                        if len(columns):
                            return int(right - left), int(top - start), int(bottom - top), int(px(96) - columns[-1])
    return None


def test_drag(hwnd, corner, colors, reference):
    left, top, right, bottom = win32gui.GetWindowRect(hwnd)
    scale = ctypes.windll.user32.GetDpiForWindow(hwnd) / 96
    corner_inset = round(5 * scale)
    start_x, start_y = (left + corner_inset, top + corner_inset) if corner else (right - 2, (top + bottom) // 2)
    region = (left - 205, top - 105, right - left + 225, 105 + round(75 * scale)) if corner else (left - 10, top - 4, right - left + 215, round(70 * scale))
    stop = threading.Event()

    def sample():
        counts = Counter()
        rectangles = set()
        with desktop_reader() as read:
            while not stop.is_set():
                counts[dimensions(read(*region), colors, scale)] += 1
                rectangles.add(win32gui.GetWindowRect(hwnd))
                time.sleep(0.003)
        return counts, rectangles

    win32api.SetCursorPos((start_x, start_y))
    time.sleep(0.1)
    with ThreadPoolExecutor(max_workers=1) as pool:
        future = pool.submit(sample)
        win32api.mouse_event(win32con.MOUSEEVENTF_LEFTDOWN, 0, 0)
        try:
            time.sleep(0.1)
            for _ in range(3):
                for step in [*range(1, 19), *range(17, -1, -1)]:
                    dx, dy = (-step * 10, -step * 5) if corner else (step * 10, 0)
                    win32api.SetCursorPos((start_x + dx, start_y + dy))
                    time.sleep(0.021)
            dx, dy = (-40, -20) if corner else (40, 0)
            # Release with the last size still in flight to exercise the GPU handoff.
            win32api.SetCursorPos((start_x + dx, start_y + dy))
        finally:
            win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, 0, 0)
            time.sleep(0.2)
            stop.set()
        counts, rectangles = future.result()

    fixed = (right, bottom) if corner else (left, top)
    anchors = [rect[2:] if corner else rect[:2] for rect in rectangles]
    final = win32gui.GetWindowRect(hwnd)
    expected = (left - 40, top - 20, right, bottom) if corner else (left, top, right + 40, bottom)
    drift = tuple(max((abs(point[i] - fixed[i]) for point in anchors), default=0) for i in (0, 1))
    print("top-left" if corner else "right", dict(counts), "distinct window bounds", len(rectangles),
          "max anchor drift", drift, "final", final, "expected", expected, flush=True)
    return set(counts) == {reference} and len(rectangles) > 4 and set(anchors) == {fixed} and final == expected


def test_handoff(hwnd, require_gpu):
    # At each button transition the rectangle is stationary. The reference is
    # the actual desktop just before this transition, at exactly that size.
    results = {}
    for index in range(6):
        left, top, right, bottom = win32gui.GetWindowRect(hwnd)
        x, y = right - 2, (top + bottom) // 2
        dx = 32 if index % 2 == 0 else -32
        win32api.SetCursorPos((x, y))
        time.sleep(0.12)
        pressed = False
        try:
            for phase, button in (("press", win32con.MOUSEEVENTF_LEFTDOWN),
                                  ("release", win32con.MOUSEEVENTF_LEFTUP)):
                if phase == "release":
                    for step in range(1, 5):
                        win32api.SetCursorPos((x + dx * step // 4, y))
                        time.sleep(0.035)
                    time.sleep(0.14)
                    if win32gui.GetWindowRect(hwnd) != (left, top, right + dx, bottom):
                        raise RuntimeError("Resize gesture did not reach the requested rectangle")
                l, t, r, b = win32gui.GetWindowRect(hwnd)
                # A four-pixel grid covers the entire client, including the caption and edges.
                with desktop_reader() as read:
                    def frame():
                        return read(l, t, r-l, b-t)[::4, ::4].astype(np.int16)
                    reference = frame()
                    win32api.mouse_event(button, 0, 0)
                    pressed = phase == "press"
                    deadline = time.perf_counter() + 0.22
                    samples, bad, worst = results.get(phase, (0, 0, 0.0))
                    while time.perf_counter() < deadline:
                        delta = np.max(abs(frame() - reference), axis=2)
                        fraction = np.mean(delta > 24)
                        worst = max(worst, fraction)
                        bad += int(fraction > 0.01)
                        samples += 1
                    results[phase] = samples, bad, worst
                    if require_gpu:
                        child = win32gui.FindWindowEx(hwnd, 0, "LMusicGLCanvas", None)
                        direct = bool(child and win32gui.IsWindowVisible(child))
                        if not child or direct != (phase == "release"):
                            raise RuntimeError(f"{phase}: expected GPU child visibility to change")
        finally:
            if pressed:
                win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, 0, 0)
    for phase, (samples, bad, worst) in results.items():
        print(f"{phase}: {bad}/{samples} samples changed over 1% of the client; "
              f"largest changed area {worst:.3%}", flush=True)
    return all(bad == 0 for samples, bad, worst in results.values())


def measure_resize_fps(hwnd):
    """Count changes of the visible right edge using DXGI desktop presentation timestamps."""
    import dxcam  # Optional dependency for --fps.

    left, top, right, bottom = win32gui.GetWindowRect(hwnd)
    settings = win32api.EnumDisplaySettings(None, -1)
    travel = min(390, settings.PelsWidth - right - 16)
    if travel < 64:
        raise RuntimeError("Not enough room to drag the right edge on the primary display")
    start = (right - 2, (top + bottom) // 2)
    region = (right - 12, top + 6, right + travel + 12, top + 7)
    with desktop_reader() as read:
        title_bgr = read(right - 30, top + 6, 1, 1)[0, 0, ::-1].copy()

    def sample(camera):
        result = []
        while True:
            item = camera.get_latest_frame(with_timestamp=True)
            if item is None:
                return result
            frame, timestamp = item
            # Layered and direct GPU surfaces can differ by one color level.
            colors = frame[0, :, :3].astype(np.int16)
            different = np.flatnonzero(np.any(abs(colors - title_bgr) > 1, axis=1))
            if len(different):
                result.append((timestamp, int(different[0])))

    win32api.SetCursorPos(start)
    time.sleep(0.1)
    with dxcam.create(output_color="BGRA") as camera, ThreadPoolExecutor(1) as pool:
        camera.start(region=region, target_fps=settings.DisplayFrequency * 2)
        future = pool.submit(sample, camera)
        try:
            win32api.mouse_event(win32con.MOUSEEVENTF_LEFTDOWN, 0, 0)
            time.sleep(0.12)
            started = time.perf_counter()
            duration = 6
            while (elapsed := time.perf_counter() - started) < duration:
                phase = elapsed * 850 % (2 * travel)
                displacement = round(min(phase, 2 * travel - phase))
                win32api.SetCursorPos((start[0] + displacement, start[1]))
                time.sleep(0.0015)
        finally:
            win32api.SetCursorPos(start)
            time.sleep(0.1)
            win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, 0, 0)
            camera.stop()
        samples = future.result()

    changes = []
    for timestamp, edge in samples:
        if started + 0.35 <= timestamp < started + duration - 0.15:
            if not changes or changes[-1][1] != edge:
                changes.append((timestamp, edge))
    if len(changes) < 3 or np.ptp([edge for _, edge in changes]) < travel * 0.85:
        raise RuntimeError("Could not track the moving title edge on the primary display")
    intervals = np.diff([timestamp for timestamp, _ in changes])
    print(f"{settings.DisplayFrequency} Hz, {right-left} x {bottom-top}, "
          f"{len(changes)} distinct-size frames, {1 / np.mean(intervals):.1f} FPS, "
          f"median {1000 * np.median(intervals):.1f} ms, "
          f"p95 {1000 * np.quantile(intervals, 0.95):.1f} ms", flush=True)


def window_size(value):
    try:
        width, height = map(int, value.lower().split("x"))
        if width > 0 and height > 0:
            return width, height
    except ValueError:
        pass
    raise argparse.ArgumentTypeError("expected a positive physical size such as 1280x800")


def test_restore(hwnd):
    """A restored HWND can have the right geometry even when Compose has stopped drawing."""
    user32 = ctypes.windll.user32

    def wait_until(predicate, failure):
        deadline = time.monotonic() + 5
        while not predicate():
            if time.monotonic() >= deadline:
                raise RuntimeError(failure)
            time.sleep(0.05)

    def gpu_has_size(size):
        child = win32gui.FindWindowEx(hwnd, 0, "LMusicGLCanvas", None)
        return child and win32gui.IsWindowVisible(child) and win32gui.GetClientRect(child)[2:] == size

    def require_responsive():
        result = ctypes.c_size_t()
        if not user32.SendMessageTimeoutW(hwnd, win32con.WM_NULL, 0, 0, win32con.SMTO_ABORTIFHUNG,
                                          1000, ctypes.byref(result)):
            raise RuntimeError("Restored window is no longer processing messages")

    wait_until(lambda: gpu_has_size(win32gui.GetClientRect(hwnd)[2:]), "Initial GPU frame did not appear")
    for delay in (0.5, 3):
        previous = win32gui.GetWindowRect(hwnd)
        viewport = win32gui.GetClientRect(hwnd)[2:]
        win32gui.PostMessage(hwnd, win32con.WM_SYSCOMMAND, win32con.SC_MINIMIZE, 0)
        wait_until(lambda: user32.IsIconic(hwnd), "Window did not minimize")
        time.sleep(delay)
        child = win32gui.FindWindowEx(hwnd, 0, "LMusicGLCanvas", None)
        if not child or win32gui.GetClientRect(child)[2:] != viewport:
            raise RuntimeError("GPU viewport changed to the minimized window size")
        user32.ShowWindowAsync(hwnd, win32con.SW_RESTORE)
        wait_until(lambda: not user32.IsIconic(hwnd) and win32gui.GetWindowRect(hwnd) == previous,
                   "Window did not restore to its previous bounds")
        # The shell restores the HWND before Compose finishes the first layout and animation.
        for _ in range(4):
            time.sleep(0.25)
            require_responsive()

        # Request a different surface size. Only the renderer sizes and shows the GPU child.
        width, height = previous[2] - previous[0] - 16, previous[3] - previous[1]
        win32gui.SetWindowPos(hwnd, 0, 0, 0, width, height, win32con.SWP_NOMOVE | win32con.SWP_NOZORDER |
                              win32con.SWP_NOACTIVATE | win32con.SWP_ASYNCWINDOWPOS)
        wait_until(lambda: gpu_has_size((viewport[0] - 16, viewport[1])), "No new GPU frame after restore")
        require_responsive()
    print("Both minimize/restore cycles processed messages and presented a resized GPU frame", flush=True)


def test_chrome(hwnd):
    """Check the displayed cursors, short clicks, and the actual Windows 11 shell flyout."""
    user32 = ctypes.windll.user32
    down, up = win32con.MOUSEEVENTF_LEFTDOWN, win32con.MOUSEEVENTF_LEFTUP
    left, top, right, bottom = win32gui.GetWindowRect(hwnd)
    scale = user32.GetDpiForWindow(hwnd) / 96
    inset = round(5 * scale)
    cx, cy = (left + right) // 2, (top + bottom) // 2
    for x, y, cursor in [
        (cx, top + 2, win32con.IDC_SIZENS), (cx, bottom - 2, win32con.IDC_SIZENS),
        (left + 2, cy, win32con.IDC_SIZEWE), (right - 2, cy, win32con.IDC_SIZEWE),
        (left + inset, top + inset, win32con.IDC_SIZENWSE), (right - inset, bottom - inset, win32con.IDC_SIZENWSE),
        (left + inset, bottom - inset, win32con.IDC_SIZENESW), (right - inset, top + inset, win32con.IDC_SIZENESW),
    ]:
        outside_x = left - 4 if x < cx else right + 4 if x > cx else cx
        outside_y = top - 4 if y < cy else bottom + 4 if y > cy else cy
        win32api.SetCursorPos((outside_x, outside_y))
        time.sleep(0.1)
        win32api.SetCursorPos((x, y))
        time.sleep(0.15)
        if win32gui.GetCursorInfo()[1] != win32gui.LoadCursor(0, cursor):
            raise RuntimeError(f"Wrong system cursor at ({x}, {y}), expected {cursor}")
    print("All eight system resize cursors matched", flush=True)

    # Caption commands must also work after the atomic presenter has temporarily
    # removed WS_CAPTION and handed the resized window back to the idle renderer.
    win32api.SetCursorPos((right - 2, cy))
    time.sleep(0.1)
    win32api.mouse_event(down, 0, 0)
    try:
        time.sleep(0.1)
        win32api.SetCursorPos((right + 30, cy))
        time.sleep(0.2)
    finally:
        win32api.mouse_event(up, 0, 0)
    time.sleep(0.3)
    right += 32
    if win32gui.GetWindowRect(hwnd) != (left, top, right, bottom):
        raise RuntimeError("Preceding edge drag did not reach the expected rectangle")
    style = win32gui.GetWindowLong(hwnd, win32con.GWL_STYLE)
    if style & win32con.WS_CAPTION != win32con.WS_CAPTION:
        raise RuntimeError("Animated caption commands were not re-enabled after the drag")

    def button_point(index):
        origin = win32gui.ClientToScreen(hwnd, (0, 0))
        width = win32gui.GetClientRect(hwnd)[2]
        right, y = origin[0] + width, origin[1] + round(18 * scale)
        maximize = []
        for x in range(right - 1, right - min(512, width), -1):
            hit = win32gui.SendMessage(hwnd, win32con.WM_NCHITTEST, 0, win32api.MAKELONG(x & 0xffff, y & 0xffff))
            if hit == win32con.HTMAXBUTTON:
                maximize.append(x)
            elif maximize:
                break
        if not maximize:
            raise RuntimeError("Could not locate the native maximize hit target")
        return (maximize[0] + maximize[-1]) // 2 - (index - 1) * len(maximize), y

    def click(index):
        win32api.SetCursorPos(button_point(index))
        time.sleep(0.06)
        win32api.mouse_event(down, 0, 0)
        time.sleep(0.06)
        win32api.mouse_event(up, 0, 0)
        time.sleep(0.7)

    click(1)
    if not user32.IsZoomed(hwnd):
        raise RuntimeError("Short click did not maximize")
    click(1)
    if user32.IsZoomed(hwnd) or win32gui.GetWindowRect(hwnd) != (left, top, right, bottom):
        raise RuntimeError("Short click did not restore the previous rectangle")
    click(2)
    if not win32gui.IsIconic(hwnd):
        raise RuntimeError("Minimize did not reach the taskbar")
    win32gui.ShowWindow(hwnd, win32con.SW_RESTORE)
    time.sleep(0.7)
    print("Maximize, restore and minimize matched", flush=True)

    for hold in (False, True):
        win32api.SetCursorPos((cx, cy))
        time.sleep(0.5)
        x, y = button_point(1)
        win32api.SetCursorPos((x, y))
        if hold:
            time.sleep(0.04)
            win32api.mouse_event(down, 0, 0)
        try:
            time.sleep(max(1.4, 0.5 + user32.GetDoubleClickTime() / 1000))
            popup = win32gui.WindowFromPoint((x, y + round(70 * scale)))
            if win32gui.GetClassName(popup) != "Xaml_WindowedPopupClass":
                raise RuntimeError(f"Windows Snap Layouts did not appear (hold={hold})")
        finally:
            if hold:
                win32api.mouse_event(up, 0, 0)
            win32api.keybd_event(win32con.VK_ESCAPE, 0)
            win32api.keybd_event(win32con.VK_ESCAPE, 0, win32con.KEYEVENTF_KEYUP)
        if user32.IsZoomed(hwnd):
            raise RuntimeError("Opening Snap Layouts also maximized the window")
    print("Windows 11 Snap Layouts appeared on hover and hold", flush=True)


def test_caption_drag(hwnd):
    monitor = win32api.GetMonitorInfo(win32api.MonitorFromWindow(hwnd, win32con.MONITOR_DEFAULTTONEAREST))
    ml, mt, mr, mb = monitor["Monitor"]
    wl, wt, wr, wb = monitor["Work"]
    scale = ctypes.windll.user32.GetDpiForWindow(hwnd) / 96
    for edge, target in (("left", (ml, (mt + mb) // 2)), ("top", ((ml + mr) // 2, mt))):
        x, y = win32gui.ClientToScreen(hwnd, (0, 0))
        w = win32gui.GetClientRect(hwnd)[2]
        start = x + w // 3, y + round(18 * scale)
        point = win32api.MAKELONG(start[0] & 0xffff, start[1] & 0xffff)
        if win32gui.SendMessage(hwnd, win32con.WM_NCHITTEST, 0, point) != win32con.HTCAPTION:
            raise RuntimeError("Title did not hit the native caption")
        win32api.SetCursorPos(start)
        time.sleep(0.12)
        win32api.mouse_event(win32con.MOUSEEVENTF_LEFTDOWN, 0, 0)
        try:
            # A snapped window starts flush against the top of the monitor.
            # Pull it away from that edge before entering the shell's top target.
            waypoints = [target]
            if edge == "top":
                waypoints.insert(0, (start[0] + round(80 * scale), start[1] + round(100 * scale)))
            for waypoint in waypoints:
                for step in range(1, 41):
                    pos = tuple(round(a + (b - a) * step / 40) for a, b in zip(start, waypoint))
                    win32api.SetCursorPos(pos)
                    time.sleep(0.016)
                start = waypoint
            time.sleep(0.5)
        finally:
            win32api.mouse_event(win32con.MOUSEEVENTF_LEFTUP, 0, 0)
        time.sleep(0.8)
        actual = win32gui.GetWindowRect(hwnd)
        if edge == "left":
            # Some Windows versions reserve an invisible resize border around the zone.
            tolerance = round(12 * scale)
            expected = (wl, wt, (wl + wr) // 2, wb)
            if max(abs(a - b) for a, b in zip(actual, expected)) > tolerance:
                raise RuntimeError(f"Drag to left edge ended at {actual}, expected {expected}")
            win32api.keybd_event(win32con.VK_ESCAPE, 0)
            win32api.keybd_event(win32con.VK_ESCAPE, 0, win32con.KEYEVENTF_KEYUP)
            time.sleep(0.3)
        elif not ctypes.windll.user32.IsZoomed(hwnd):
            raise RuntimeError(f"Drag to top edge did not maximize: {actual}")
        print(f"Native caption drag to {edge}: {actual}", flush=True)


def main():
    ctypes.windll.user32.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
    screen_w, screen_h = win32api.GetSystemMetrics(0), win32api.GetSystemMetrics(1)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("executable", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--restore", action="store_true", help="check rendering after minimizing a GPU window")
    mode.add_argument("--chrome", action="store_true", help="check Windows 11 title controls with Snap Layouts enabled")
    mode.add_argument("--require-gpu", action="store_true",
                      help="also verify that the hardware presentation window returns after each release")
    mode.add_argument("--fps", nargs="?", const=(1280, 800), type=window_size, metavar="WIDTHxHEIGHT",
                      help="benchmark displayed right-edge updates twice (default 1280x800, requires dxcam >= 0.3.0)")
    args = parser.parse_args()
    if not args.restore and (screen_w < 1600 or screen_h < 900):
        raise RuntimeError("The primary display must have at least 1600 x 900 physical pixels for resize checks")
    exe = args.executable.resolve(strict=True)
    cursor = win32api.GetCursorPos()
    process = subprocess.Popen([str(exe)], cwd=exe.parent, stdout=subprocess.DEVNULL,
                               stderr=subprocess.DEVNULL, creationflags=subprocess.CREATE_NO_WINDOW)
    try:
        hwnd = wait_for_window(process)
        if args.restore:
            test_restore(hwnd)
            return 0
        scale = ctypes.windll.user32.GetDpiForWindow(hwnd) / 96
        width, height = args.fps or (min(round(1280 * scale), screen_w - 450),
                                     min(round(800 * scale), screen_h - 220))
        if width > screen_w - 160 or height > screen_h - 40:
            parser.error("choose a size that leaves room around the window on the primary display")
        left, top = (screen_w - width) // 2, (screen_h - height) // 2 + 10
        order = win32con.HWND_TOP if args.chrome else win32con.HWND_TOPMOST
        win32gui.SetWindowPos(hwnd, order, left, top, width, height, win32con.SWP_SHOWWINDOW)
        time.sleep(2)
        if args.chrome:
            # The shell opens its Snap UI for the foreground window. HWND_TOP alone
            # can leave a different application's window above the test process.
            if win32gui.GetForegroundWindow() != hwnd:
                win32api.keybd_event(win32con.VK_MENU, 0)
                win32api.keybd_event(win32con.VK_MENU, 0, win32con.KEYEVENTF_KEYUP)
                win32gui.SetForegroundWindow(hwnd)
                time.sleep(0.3)
            test_chrome(hwnd)
            test_caption_drag(hwnd)
            return 0
        if args.fps:
            for _ in range(2):
                measure_resize_fps(hwnd)
                time.sleep(0.5)
            return 0
        left, top, _, _ = win32gui.GetWindowRect(hwnd)
        with desktop_reader() as read:
            idle = read(left - 10, top - 4, width + 22, round(70 * scale))
        colors = [idle[4 + round(6 * scale), 10 + round(x * scale)].astype(int) for x in (90, 320)]
        reference = dimensions(idle, colors, scale)
        if reference is None:
            raise RuntimeError("Could not locate the title bar and expanded sidebar in the initial frame")
        expected_logo = round(18 * scale)
        if abs(reference[2] - expected_logo) > 1:
            raise RuntimeError(f"Title logo measures {reference[2]} px, expected {expected_logo} px at {scale:.0%}")
        print("Reference sidebar width, logo top offset and height, caption glyph right margin", reference)
        ok = [test_drag(hwnd, corner, colors, reference) for corner in (False, True)]
        ok.append(test_handoff(hwnd, args.require_gpu))
        return 0 if all(ok) else 1
    finally:
        if not args.restore:
            win32api.SetCursorPos(cursor)
        if process.poll() is None:
            process.terminate()
        process.wait()


if __name__ == "__main__":
    sys.exit(main())
