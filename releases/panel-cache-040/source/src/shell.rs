use crate::pet::{call, Click, Pet};
use crate::{
    browser::{self, Browser},
    platform,
    worker::Worker,
    Event, Proxy,
};
use serde_json::{json, Value};
use std::{
    collections::HashMap,
    ffi::OsStr,
    os::windows::ffi::OsStrExt,
    path::Path,
    ptr::{null, null_mut},
    sync::{mpsc, OnceLock},
};
use windows_sys::Win32::{
    Foundation::*,
    Graphics::{Dwm::*, Gdi::*},
    System::{LibraryLoader::GetModuleHandleW, Threading::GetCurrentThreadId},
    UI::{HiDpi::*, Shell::*, WindowsAndMessaging::*},
};
const WAKE: u32 = WM_APP + 1;
const TRAY: u32 = WM_APP + 2;
static QUEUE: OnceLock<Proxy> = OnceLock::new();
fn wide(s: &str) -> Vec<u16> {
    OsStr::new(s).encode_wide().chain(Some(0)).collect()
}
pub fn wake(thread: u32) {
    unsafe {
        PostThreadMessageW(thread, WAKE, 0, 0);
    }
}
fn send(e: Event) {
    if let Some(q) = QUEUE.get() {
        let _ = q.send_event(e);
    }
}
unsafe extern "system" fn proc(h: HWND, m: u32, w: WPARAM, l: LPARAM) -> LRESULT {
    match m {
        WM_LBUTTONDOWN | WM_LBUTTONUP | WM_MOUSEMOVE | WM_CAPTURECHANGED | WM_COMMAND
        | WM_CLOSE | WM_SIZE | WM_MOVE | WM_DISPLAYCHANGE | WM_DPICHANGED | WM_POWERBROADCAST
        | TRAY => {
            send(Event::Window(h as isize, m, w, l));
            if m == WM_CLOSE {
                return 0;
            }
        }
        WM_ERASEBKGND => return 1,
        _ => {}
    }
    DefWindowProcW(h, m, w, l)
}
fn register() -> Result<(), String> {
    unsafe {
        let _ = SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let module = GetModuleHandleW(null());
        let name = wide("BingganRustWindow");
        let wc = WNDCLASSW {
            hInstance: module,
            lpszClassName: name.as_ptr(),
            lpfnWndProc: Some(proc),
            hCursor: LoadCursorW(null_mut(), IDC_ARROW),
            hIcon: LoadIconW(module, 1 as *const u16),
            ..std::mem::zeroed()
        };
        if RegisterClassW(&wc) == 0 {
            return Err(std::io::Error::last_os_error().to_string());
        }
        Ok(())
    }
}
fn window(title: &str, style: u32, ex: u32) -> Result<HWND, String> {
    unsafe {
        let h = CreateWindowExW(
            ex,
            wide("BingganRustWindow").as_ptr(),
            wide(title).as_ptr(),
            style,
            0,
            0,
            176,
            208,
            null_mut(),
            null_mut(),
            GetModuleHandleW(null()),
            null(),
        );
        if h.is_null() {
            return Err(std::io::Error::last_os_error().to_string());
        }
        Ok(h)
    }
}
fn write_wide(dst: &mut [u16], txt: &str) {
    for (a, b) in dst.iter_mut().zip(txt.encode_utf16()) {
        *a = b
    }
    if let Some(last) = dst.last_mut() {
        *last = 0
    }
}
struct Tray {
    h: HWND,
    items: Vec<Value>,
}
impl Tray {
    fn data(&self) -> NOTIFYICONDATAW {
        unsafe {
            let mut n: NOTIFYICONDATAW = std::mem::zeroed();
            n.cbSize = std::mem::size_of_val(&n) as u32;
            n.hWnd = self.h;
            n.uID = 1;
            n
        }
    }
    fn add(&self) {
        unsafe {
            let mut n = self.data();
            n.uFlags = NIF_ICON | NIF_TIP | NIF_MESSAGE;
            n.uCallbackMessage = TRAY;
            n.hIcon = LoadIconW(GetModuleHandleW(null()), 1 as *const u16);
            write_wide(&mut n.szTip, "饼干墩墩");
            Shell_NotifyIconW(NIM_ADD, &n);
        }
    }
    fn notice(&self, title: &str, body: &str) {
        unsafe {
            let mut n = self.data();
            n.uFlags = NIF_INFO;
            n.dwInfoFlags = NIIF_INFO;
            write_wide(&mut n.szInfoTitle, title);
            write_wide(&mut n.szInfo, body);
            Shell_NotifyIconW(NIM_MODIFY, &n);
        }
    }
    fn select(&self) {
        unsafe {
            let m = CreatePopupMenu();
            if m.is_null() {
                return;
            }
            for (n, item) in self.items.iter().enumerate() {
                let flag = if item["type"] == "separator" {
                    MF_SEPARATOR
                } else if item["enabled"] == false {
                    MF_GRAYED
                } else {
                    MF_STRING
                };
                AppendMenuW(
                    m,
                    flag,
                    n + 1,
                    wide(item["label"].as_str().unwrap_or("")).as_ptr(),
                );
            }
            let (x, y) = platform::cursor();
            SetForegroundWindow(self.h);
            TrackPopupMenu(m, TPM_RIGHTBUTTON, x, y, 0, self.h, null());
            DestroyMenu(m);
            PostMessageW(self.h, WM_NULL, 0, 0);
        }
    }
}
impl Drop for Tray {
    fn drop(&mut self) {
        unsafe {
            Shell_NotifyIconW(NIM_DELETE, &self.data());
            DestroyWindow(self.h);
        }
    }
}
struct Window {
    h: HWND,
    web: Browser,
    ignore: bool,
    last: Option<(i32, i32)>,
}
impl Window {
    fn panel_request(&self, serial: u64, side: &str) {
        self.web.visible(serial != 0);
        let msg = json!({"type":"event", "channel":"desktop-cat:panel-request", "value":{"serial":serial,"side":side}});
        self.web.exec(&format!("window.__bingganMessage?.({msg})"));
    }
    fn resize(&self) {
        unsafe {
            let mut r: RECT = std::mem::zeroed();
            GetClientRect(self.h, &mut r);
            self.web.resize(r.right, r.bottom);
        }
    }
    fn bounds(&self, b: &Value, anchor: Option<(HWND, &Value)>) {
        unsafe {
            let reference = anchor.map_or(self.h, |(h, _)| h);
            let dpi = GetDpiForWindow(reference).max(96) as f64 / 96.;
            let val = |k: &str| (b[k].as_f64().unwrap_or(0.) * dpi).round() as i32;
            let (mut x, mut y) = (val("x"), val("y"));
            if let Some((h, compact)) = anchor {
                let mut rect: RECT = std::mem::zeroed();
                if GetWindowRect(h, &mut rect) != 0 {
                    // The new HWND can start on a display with a different scale.
                    x += rect.left - (compact["x"].as_f64().unwrap_or(0.) * dpi).round() as i32;
                    y += rect.top - (compact["y"].as_f64().unwrap_or(0.) * dpi).round() as i32;
                }
            }
            SetWindowPos(
                self.h,
                null_mut(),
                x,
                y,
                val("width"),
                val("height"),
                SWP_NOACTIVATE | SWP_NOZORDER,
            );
        }
    }
    fn pass(&mut self, ignore: bool) {
        if self.ignore == ignore {
            return;
        }
        self.ignore = ignore;
        self.last = None;
        unsafe {
            let old = GetWindowLongPtrW(self.h, GWL_EXSTYLE);
            let style = if ignore {
                old | ((WS_EX_TRANSPARENT | WS_EX_LAYERED) as isize)
            } else {
                old & !(WS_EX_TRANSPARENT as isize)
            };
            SetWindowLongPtrW(self.h, GWL_EXSTYLE, style);
            if ignore {
                SetLayeredWindowAttributes(self.h, 0, 255, LWA_ALPHA);
            }
        }
    }
    fn hit(&mut self) {
        unsafe {
            if !self.ignore || IsWindowVisible(self.h) == 0 {
                return;
            }
            let (x, y) = platform::cursor();
            let mut p = POINT { x, y };
            ScreenToClient(self.h, &mut p);
            if self.last == Some((p.x, p.y)) {
                return;
            }
            self.last = Some((p.x, p.y));
            let mut r: RECT = std::mem::zeroed();
            GetClientRect(self.h, &mut r);
            if p.x >= 0 && p.y >= 0 && p.x < r.right && p.y < r.bottom {
                let dpi = GetDpiForWindow(self.h).max(96) as f64 / 96.;
                self.web.exec(&format!(
                    "window.__bingganHit?.({},{})",
                    p.x as f64 / dpi,
                    p.y as f64 / dpi
                ));
            }
        }
    }
}
pub fn run(root: &Path, profile: &Path) -> Result<(), String> {
    unsafe {
        register()?;
        windows::Win32::System::Com::CoInitializeEx(
            None,
            windows::Win32::System::Com::COINIT_APARTMENTTHREADED,
        )
        .ok()
        .map_err(|e| e.to_string())?;
        let (tx, rx) = mpsc::channel();
        let proxy = Proxy {
            thread: GetCurrentThreadId(),
            tx,
        };
        let _ = QUEUE.set(proxy.clone());
        let mut msg: MSG = std::mem::zeroed();
        PeekMessageW(&mut msg, null_mut(), 0, 0, PM_NOREMOVE);
        let reconnect =
            std::env::args().any(|s| s.trim_end_matches('/') == "desktop-cat://reconnect");
        if !platform::single(proxy.clone(), reconnect)? {
            return Ok(());
        }
        std::fs::create_dir_all(profile).map_err(|e| e.to_string())?;
        let mut pet: Option<Pet> = None;
        let mut compact_bounds = Value::Null;
        let mut expanded = false;
        let mut prewarm = true;
        let mut prepared = false;
        let mut next_request = 0u64;
        let mut panel_request = None;
        let hidden = window("饼干墩墩托盘", WS_POPUP, WS_EX_TOOLWINDOW)?;
        let mut tray = Tray {
            h: hidden,
            items: vec![],
        };
        tray.add();
        let mut worker = Worker::start(root, profile, proxy.clone())?;
        let mut views: HashMap<String, Window> = HashMap::new();
        worker.send(json!({"type":"init","areas":platform::areas()}));
        let explorer = RegisterWindowMessageW(wide("TaskbarCreated").as_ptr());
        let mut old_time = std::time::SystemTime::now();
        SetTimer(hidden, 1, 95, None);
        'outer: while GetMessageW(&mut msg, null_mut(), 0, 0) > 0 {
            if msg.message == explorer {
                tray.add()
            }
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
            if msg.message == WM_TIMER && msg.hwnd == hidden {
                if let Some(p) = pet.as_mut() {
                    p.draw()
                }
                if let Some(w) = views.get_mut("cat") {
                    w.hit()
                }
                let now = std::time::SystemTime::now();
                if now.duration_since(old_time).unwrap_or_default().as_secs() > 12 {
                    worker.send(json!({"type":"resume"}))
                }
                old_time = now;
            }
            while let Ok(ev) = rx.try_recv() {
                match ev {
                    Event::Lost => {
                        platform::error("桌面业务进程已退出，请重新打开饼干墩墩。");
                        break 'outer;
                    }
                    Event::FromView(v) => {
                        if v["type"] == "panel-lost" {
                            if views.get("cat").is_some_and(|w| v["handle"].as_i64() == Some(w.h as isize as i64)) {
                                if let Some(p) = pet.as_mut() { p.edit(false); p.draw(); }
                                let w = views.remove("cat").unwrap();
                                let hwnd = w.h;
                                drop(w);
                                DestroyWindow(hwnd);
                                prepared = false;
                                panel_request = None;
                                worker.send(call("set-activity-panel-open", json!([false]), json!(-2)));
                                worker.send(call("set-movement-paused", json!([false]), Value::Null));
                            }
                            continue;
                        }
                        if v["type"] == "panel-prepared" {
                            if let Some(w) = views.get("cat").filter(|w| v["handle"].as_i64() == Some(w.h as isize as i64)) {
                                prepared = true;
                                if panel_request.is_some() {
                                    worker.send(call("set-activity-panel-open", json!([true]), json!(-3)));
                                } else {
                                    w.web.visible(false);
                                }
                            }
                            continue;
                        }
                        if v["type"] == "panel-ready" {
                            if let (Some(p), Some(w)) = (pet.as_mut(), views.get("cat")) {
                                if v["handle"].as_i64() != Some(w.h as isize as i64) || v["serial"].as_u64() != panel_request {
                                    continue;
                                }
                                if let Some(error) = v["error"].as_str() {
                                    prepared = false;
                                    panel_request = None;
                                    tray.notice("活动面板未能显示", error);
                                    if expanded {
                                        worker.send(call("set-activity-panel-open", json!([false]), json!(-2)));
                                    } else if let Some(window) = views.remove("cat") {
                                        let handle = window.h;
                                        drop(window);
                                        DestroyWindow(handle);
                                        worker.send(call("set-movement-paused", json!([false]), Value::Null));
                                    }
                                } else if expanded {
                                    p.edit(true);
                                }
                            }
                            continue;
                        }
                        if v["type"] == "ready" && v["window"] == "cat" {
                            if let (Some(p), Some(w)) = (pet.as_ref(), views.get("cat")) {
                                if let Some(r) = p.pending() {
                                    let msg = json!({"type":"event","channel":"desktop-cat:reminder-due","value":r});
                                    w.web.exec(&format!("window.__bingganMessage?.({msg})"));
                                }
                            }
                        }
                        worker.send(v)
                    }
                    Event::Window(handle, kind, wp, arg) => {
                        let h = handle as HWND;
                        if kind == WM_COMMAND && h == hidden {
                            if let Some(n) = (wp & 0xffff).checked_sub(1) {
                                if n < tray.items.len() {
                                    worker.send(json!({"type":"tray","index":n}));
                                }
                            }
                            continue;
                        }
                        if kind == TRAY {
                            if arg as u32 == WM_LBUTTONUP {
                                worker.send(json!({"type":"tray","index":-1}))
                            } else if arg as u32 == WM_RBUTTONUP {
                                tray.select();
                            }
                            continue;
                        }
                        if kind == WM_DISPLAYCHANGE && h == hidden {
                            worker.send(json!({"type":"display","areas":platform::areas()}));
                            continue;
                        }
                        if kind == WM_POWERBROADCAST && h == hidden && matches!(wp, 7 | 18) {
                            worker.send(json!({"type":"resume"}));
                            continue;
                        }
                        if let Some(p) = pet.as_mut().filter(|p| p.h == h) {
                            if kind == WM_CLOSE {
                                worker.send(json!({"type":"close","window":"cat"}))
                            }
                            for click in p.pointer(kind, arg) {
                                match click {
                                    Click::Pause(v) => worker.send(call(
                                        "set-movement-paused",
                                        json!([v || panel_request.is_some()]),
                                        Value::Null,
                                    )),
                                    Click::Move(x, y) => worker.send(call(
                                        "move-window-by",
                                        json!([x, y]),
                                        Value::Null,
                                    )),
                                    Click::Complete(r) => worker.send(call(
                                        "complete-reminder",
                                        json!([r["reminderId"], r["version"]]),
                                        json!(-1),
                                    )),
                                    Click::Open => {
                                        if panel_request.is_none() {
                                            next_request += 1;
                                            panel_request = Some(next_request);
                                            worker.send(call(
                                                "set-movement-paused",
                                                json!([true]),
                                                Value::Null,
                                            ));
                                            if prepared {
                                                worker.send(call("set-activity-panel-open", json!([true]), json!(-3)));
                                            } else if !views.contains_key("cat") {
                                                let _ = proxy.send_event(Event::Service(json!({"type":"window","action":"open-panel","window":"cat","bounds":compact_bounds})));
                                            }
                                        }
                                    }
                                }
                            }
                            continue;
                        }
                        let Some((key, w)) = views.iter().find(|(_, w)| w.h == h) else {
                            continue;
                        };
                        match kind {
                            WM_SIZE | WM_DPICHANGED => w.resize(),
                            WM_MOVE => w.web.moved(),
                            WM_CLOSE => {
                                let key = key.clone();
                                if key == "cat" {
                                    worker.send(call(
                                        "set-activity-panel-open",
                                        json!([false]),
                                        json!(-2),
                                    ));
                                } else {
                                    views.remove(&key);
                                    DestroyWindow(h);
                                    worker.send(json!({"type":"closed","window":key}));
                                }
                            }
                            _ => {}
                        }
                    }
                    Event::Service(v) => {
                        let key = v["window"].as_str().unwrap_or("");
                        if let Some(p) = pet.as_mut() {
                            p.update(&v)
                        }
                        if key == "cat" && v["type"] == "window" && v["action"] == "create" {
                            let h = window(
                                "饼干墩墩",
                                WS_POPUP,
                                WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_LAYERED,
                            )?;
                            let mut p = Pet::new(h, root)?;
                            compact_bounds = v["bounds"].clone();
                            p.bounds(&compact_bounds);
                            pet = Some(p);
                            worker.send(json!({"type":"ready","window":"cat"}));
                            continue;
                        }
                        if key == "cat" && v["type"] == "window" {
                            if let Some(p) = pet.as_mut() {
                                match v["action"].as_str() {
                                    Some("bounds") if v["bounds"]["width"] == 176 => {
                                        compact_bounds = v["bounds"].clone();
                                        p.bounds(&compact_bounds);
                                        if expanded {
                                            expanded = false;
                                            p.edit(false);
                                            p.draw();
                                            panel_request = None;
                                            if let Some(w) = views.get("cat") {
                                                ShowWindow(w.h, SW_HIDE);
                                                w.panel_request(0, "");
                                            }
                                            if !prepared {
                                                if let Some(w) = views.remove("cat") {
                                                    let hwnd = w.h;
                                                    drop(w);
                                                    DestroyWindow(hwnd);
                                                }
                                            }
                                            worker.send(call(
                                                "set-movement-paused",
                                                json!([false]),
                                                Value::Null,
                                            ));
                                        }
                                        continue;
                                    }
                                    Some("bounds") => expanded = true,
                                    Some("hide") => p.show(false),
                                    Some("show") => {
                                        p.show(true);
                                        if prewarm {
                                            prewarm = false;
                                            p.draw();
                                            let _ = proxy.send_event(Event::Service(json!({"type":"window","action":"open-panel","window":"cat","bounds":compact_bounds})));
                                        }
                                    }
                                    _ => {}
                                }
                            }
                        }
                        match v["type"].as_str() {
                            Some("window")
                                if v["action"] == "create" || v["action"] == "open-panel" =>
                            {
                                if views.contains_key(key) {
                                    continue;
                                }
                                let cat = key == "cat";
                                let title = if cat {
                                    "饼干墩墩 · 活动面板"
                                } else {
                                    "饼干墩墩 · 语音知识库"
                                };
                                let h = window(
                                    title,
                                    if cat { WS_POPUP } else { WS_OVERLAPPEDWINDOW },
                                    if cat {
                                        WS_EX_TOPMOST | WS_EX_TOOLWINDOW
                                    } else {
                                        WS_EX_APPWINDOW
                                    },
                                )?;
                                if cat {
                                    let rg = CreateRectRgn(0, 0, -1, -1);
                                    let bb = DWM_BLURBEHIND {
                                        dwFlags: 3,
                                        fEnable: 1,
                                        hRgnBlur: rg,
                                        fTransitionOnMaximized: 0,
                                    };
                                    DwmEnableBlurBehindWindow(h, &bb);
                                    DeleteObject(rg);
                                }
                                let web = browser::environment(&profile.join("WebView2"))
                                    .and_then(|environment| Browser::new(
                                        &environment,
                                        h as isize,
                                        &root.join("renderer"),
                                        key,
                                        proxy.clone(),
                                    ));
                                let web = match web {
                                    Ok(web) => web,
                                    Err(error) if cat => {
                                        panel_request = None;
                                        prepared = false;
                                        DestroyWindow(h);
                                        worker.send(call("set-movement-paused", json!([false]), Value::Null));
                                        tray.notice("活动面板未能打开", &error.to_string());
                                        continue;
                                    }
                                    Err(error) => return Err(error.to_string()),
                                };
                                let w = Window {
                                    h,
                                    web,
                                    ignore: false,
                                    last: None,
                                };
                                w.bounds(&v["bounds"], pet.as_ref().filter(|_| key == "cat").map(|p| (p.h, &compact_bounds)));
                                w.resize();
                                if !cat {
                                    ShowWindow(h, SW_SHOW);
                                }
                                views.insert(key.into(), w);
                            }
                            Some("window") => {
                                if let Some(w) = views.get_mut(key) {
                                    match v["action"].as_str() {
                                        Some("show") if key != "cat" || expanded => {
                                            ShowWindow(w.h, SW_SHOWNOACTIVATE);
                                        }
                                        Some("hide") => {
                                            ShowWindow(w.h, SW_HIDE);
                                        }
                                        Some("raise") => {
                                            SetWindowPos(
                                                w.h,
                                                HWND_TOPMOST,
                                                0,
                                                0,
                                                0,
                                                0,
                                                SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE,
                                            );
                                        }
                                        Some("focus") if key != "cat" || expanded => {
                                            SetForegroundWindow(w.h);
                                        }
                                        Some("bounds") => {
                                            w.bounds(&v["bounds"], pet.as_ref().filter(|_| key == "cat").map(|p| (p.h, &compact_bounds)));
                                            if let Some(p) = pet.as_ref().filter(|p| key == "cat" && !p.editing && p.visible) {
                                                // Render the panel behind the current pet until its first painted frame.
                                                SetWindowPos(w.h, p.h, 0, 0, 0, 0,
                                                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_SHOWWINDOW);
                                            }
                                        }
                                        Some("ignore") => w.pass(v["ignore"] == true),
                                        _ => {}
                                    }
                                }
                            }
                            Some("reply") if key == "cat" && v["id"] == -3 => {
                                if let Some(error) = v["error"].as_str() {
                                    tray.notice("活动面板未能打开", error);
                                    panel_request = None;
                                    worker.send(call("set-movement-paused", json!([false]), Value::Null));
                                } else if let (Some(serial), Some(w), Some(side)) = (panel_request, views.get("cat"), v["value"].as_str()) {
                                    w.panel_request(serial, side);
                                }
                            }
                            Some("reply" | "event") => {
                                if let Some(w) = views.get(key) {
                                    w.web.exec(&format!("window.__bingganMessage?.({v})"))
                                }
                            }
                            Some("tray") => {
                                tray.items = v["items"].as_array().cloned().unwrap_or_default()
                            }
                            Some("external") => {
                                if let Some(url) = v["url"].as_str() {
                                    platform::open(url)
                                }
                            }
                            Some("notice") => tray.notice(
                                v["title"].as_str().unwrap_or(""),
                                v["content"].as_str().unwrap_or(""),
                            ),
                            Some("quit") => break 'outer,
                            _ => {}
                        }
                    }
                }
            }
        }
        worker.close();
        Ok(())
    }
}
