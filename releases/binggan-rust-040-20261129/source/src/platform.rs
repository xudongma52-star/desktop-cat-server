use crate::Event;
use crate::Proxy;
use serde_json::{json, Value};
use std::{
    ffi::OsStr,
    os::windows::ffi::OsStrExt,
    ptr::{null, null_mut},
};
use windows_sys::Win32::{
    Foundation::*,
    Graphics::Gdi::*,
    System::Threading::*,
    UI::{Shell::ShellExecuteW, WindowsAndMessaging::*},
};
fn wide(value: &str) -> Vec<u16> {
    OsStr::new(value).encode_wide().chain(Some(0)).collect()
}
pub fn error(message: &str) {
    unsafe {
        MessageBoxW(
            null_mut(),
            wide(message).as_ptr(),
            wide("饼干墩墩").as_ptr(),
            MB_ICONERROR,
        );
    }
}
pub fn open(url: &str) {
    if !(url.starts_with("https://maxmeme.cn/desktop/connect?")
        || url
            .strip_prefix("https://maxmeme.cn/records/")
            .is_some_and(|id| !id.is_empty() && id.bytes().all(|b| b.is_ascii_digit())))
    {
        return;
    }
    unsafe {
        ShellExecuteW(
            null_mut(),
            wide("open").as_ptr(),
            wide(url).as_ptr(),
            null(),
            null(),
            SW_SHOWNORMAL,
        );
    }
}
pub fn single(proxy: Proxy, reconnect: bool) -> Result<bool, String> {
    unsafe {
        let mutex = CreateMutexW(null(), 0, wide("Local\\BingganDundunRustDesktop").as_ptr());
        let already = GetLastError() == ERROR_ALREADY_EXISTS;
        if mutex.is_null() {
            return Err(std::io::Error::last_os_error().to_string());
        }
        let events = [
            "Local\\BingganShowCat",
            "Local\\BingganReconnectCat",
            "Local\\BingganCloseCat",
        ]
        .map(|name| CreateEventW(null(), 0, 0, wide(name).as_ptr()) as usize);
        if events.contains(&0) {
            return Err(std::io::Error::last_os_error().to_string());
        }
        if already {
            SetEvent(events[usize::from(reconnect)] as HANDLE);
            CloseHandle(mutex);
            return Ok(false);
        }
        std::thread::spawn(move || {
            let h = events.map(|h| h as HANDLE);
            loop {
                let r = WaitForMultipleObjects(3, h.as_ptr(), 0, INFINITE);
                if r > 2 {
                    break;
                }
                let msg = if r == 2 {
                    json!({"type":"quit"})
                } else {
                    json!({"type":"activate","reconnect":r==1})
                };
                if proxy.send_event(Event::FromView(msg)).is_err() {
                    break;
                }
            }
        });
    }
    Ok(true)
}
pub fn areas() -> Value {
    unsafe extern "system" fn add(h: HMONITOR, _: HDC, _: *mut RECT, data: LPARAM) -> BOOL {
        let mut m: MONITORINFO = unsafe { std::mem::zeroed() };
        m.cbSize = std::mem::size_of_val(&m) as u32;
        if unsafe { GetMonitorInfoW(h, &mut m) } != 0 {
            let mut dpi = 96u32;
            let mut y = 96u32;
            unsafe {
                GetDpiForMonitor(h, 0, &mut dpi, &mut y);
            }
            let scale = 96. / f64::from(dpi.max(1));
            let r = m.rcWork;
            let v = json!({"x":(r.left as f64*scale).round(),"y":(r.top as f64*scale).round(),"width":((r.right-r.left) as f64*scale).round(),"height":((r.bottom-r.top) as f64*scale).round()});
            let areas = unsafe { &mut *(data as *mut Vec<Value>) };
            if m.dwFlags & 1 != 0 {
                areas.insert(0, v)
            } else {
                areas.push(v)
            }
        }
        1
    }
    let mut items: Vec<Value> = vec![];
    unsafe {
        EnumDisplayMonitors(
            null_mut(),
            null(),
            Some(add),
            &mut items as *mut _ as LPARAM,
        );
    }
    if items.is_empty() {
        items.push(json!({"x":0,"y":0,"width":1024,"height":768}))
    }
    json!(items)
}
#[link(name = "shcore")]
extern "system" {
    fn GetDpiForMonitor(h: HMONITOR, mode: i32, x: *mut u32, y: *mut u32) -> i32;
}
pub fn cursor() -> (i32, i32) {
    unsafe {
        let mut p = POINT { x: 0, y: 0 };
        GetCursorPos(&mut p);
        (p.x, p.y)
    }
}

pub fn stop_running() -> bool {
    unsafe {
        let mutex = OpenMutexW(
            SYNCHRONIZATION_SYNCHRONIZE,
            0,
            wide("Local\\BingganDundunRustDesktop").as_ptr(),
        );
        if mutex.is_null() {
            return GetLastError() == ERROR_FILE_NOT_FOUND;
        }
        let signal = OpenEventW(
            EVENT_MODIFY_STATE,
            0,
            wide("Local\\BingganCloseCat").as_ptr(),
        );
        if signal.is_null() {
            CloseHandle(mutex);
            return false;
        }
        SetEvent(signal);
        CloseHandle(signal);
        CloseHandle(mutex);
        for _ in 0..120 {
            std::thread::sleep(std::time::Duration::from_millis(100));
            let handle = OpenMutexW(
                SYNCHRONIZATION_SYNCHRONIZE,
                0,
                wide("Local\\BingganDundunRustDesktop").as_ptr(),
            );
            if handle.is_null() {
                return GetLastError() == ERROR_FILE_NOT_FOUND;
            }
            CloseHandle(handle);
        }
        false
    }
}
