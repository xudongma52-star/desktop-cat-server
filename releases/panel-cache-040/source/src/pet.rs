use serde_json::{json, Value};
use std::{
    ffi::OsStr,
    os::windows::ffi::OsStrExt,
    path::Path,
    ptr::{null, null_mut},
    time::Instant,
};
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{ReleaseCapture, SetCapture};
use windows_sys::Win32::{
    Foundation::*,
    Graphics::Gdi::*,
    UI::{HiDpi::GetDpiForWindow, WindowsAndMessaging::*},
};
const SIDE: usize = 142;
const FRAME: usize = SIDE * SIDE * 4;
const ORDER: [&str; 7] = [
    "idle", "sleeping", "grooming", "playing", "eating", "walking", "running",
];
const TIMINGS: [u128; 7] = [2800, 3200, 2100, 1360, 1800, 1120, 560];
fn wide(s: &str) -> Vec<u16> {
    OsStr::new(s).encode_wide().chain(Some(0)).collect()
}
fn inside(x: i32, y: i32, w: i32, h: i32) -> bool {
    let x = x - 7;
    let y = y - 4;
    if x < 0 || y < 0 || x >= w || y >= h {
        return false;
    }
    let cx = x.clamp(12, w - 13);
    let cy = y.clamp(12, h - 13);
    (cx - x) * (cx - x) + (cy - y) * (cy - y) <= 144
}
pub enum Click {
    Open,
    Complete(Value),
    Move(i32, i32),
    Pause(bool),
}
pub struct Pet {
    pub h: HWND,
    pub visible: bool,
    pub editing: bool,
    frames: Vec<u8>,
    scarf_frames: Vec<u8>,
    wearing_scarf: bool,
    activity: usize,
    flipped: bool,
    start: Instant,
    last: usize,
    dirty: bool,
    label: String,
    message: String,
    reminder: Option<Value>,
    drag: Option<(i32, i32, i32, i32, bool)>,
    sounds: Vec<std::path::PathBuf>,
}
impl Pet {
    pub fn new(h: HWND, root: &Path) -> Result<Self, String> {
        let frames = std::fs::read(root.join("frames.bgra")).map_err(|e| e.to_string())?;
        if frames.len() != FRAME * 56 {
            return Err("桌面猫动画文件不完整".into());
        }
        let scarf_frames = std::fs::read(root.join("red-scarf.bgra")).map_err(|e| format!("red-scarf.bgra: {e}"))?;
        if scarf_frames.len() != frames.len() {
            return Err("红围巾动画文件不完整".into());
        }
        let sounds = std::fs::read_dir(root.join("renderer/assets"))
            .map_err(|e| e.to_string())?
            .flatten()
            .map(|e| e.path())
            .filter(|p| p.extension().is_some_and(|v| v == "mp3"))
            .collect();
        Ok(Self {
            h,
            visible: false,
            editing: false,
            frames,
            scarf_frames,
            wearing_scarf: false,
            activity: 0,
            flipped: false,
            start: Instant::now(),
            last: usize::MAX,
            dirty: true,
            label: "发呆".into(),
            message: "这儿能趴。".into(),
            reminder: None,
            drag: None,
            sounds,
        })
    }
    pub fn sound(&self) {
        if self.sounds.is_empty() {
            return;
        }
        #[link(name = "winmm")]
        extern "system" {
            fn mciSendStringW(s: *const u16, buffer: *mut u16, n: u32, h: HWND) -> u32;
        }
        let idx = self.start.elapsed().as_nanos() as usize % self.sounds.len();
        unsafe {
            for cmd in [
                "close binggancat".to_string(),
                format!(
                    "open \"{}\" type mpegvideo alias binggancat",
                    self.sounds[idx].display()
                ),
                "play binggancat".to_string(),
            ] {
                mciSendStringW(wide(&cmd).as_ptr(), null_mut(), 0, null_mut());
            }
        }
    }
    pub fn update(&mut self, v: &Value) {
        match v["type"].as_str() {
            Some("event") if v["channel"] == "desktop-cat:profile-changed" => {
                self.wearing_scarf = v["value"]["outfitId"] == "red-scarf";
                self.dirty = true;
            }
            Some("compact") => {
                self.label = v["label"].as_str().unwrap_or("发呆").to_owned();
                self.message = v["message"].as_str().unwrap_or("这儿能趴。").to_owned();
                self.dirty = true;
            }
            Some("event") if v["channel"] == "desktop-cat:activity-changed" => {
                let s = &v["value"];
                let id = ORDER
                    .iter()
                    .position(|n| Some(*n) == s["id"].as_str())
                    .unwrap_or(0);
                if id != self.activity {
                    self.start = Instant::now();
                    self.activity = id;
                }
                self.flipped = s["facing"] == "left";
                self.dirty = true;
            }
            Some("event") if v["channel"] == "desktop-cat:reminder-due" => {
                self.reminder = Some(v["value"].clone());
                self.dirty = true;
                if !self.editing {
                    self.sound()
                }
            }
            Some("completed") => {
                self.reminder = None;
                self.message = "这条提醒已完成。".into();
                self.dirty = true;
            }
            Some("reply") if v["id"] == -1 && v["error"].is_string() => {
                self.message = v["error"].as_str().unwrap().into();
                self.dirty = true;
            }
            _ => {}
        }
    }
    pub fn pending(&self) -> Option<Value> {
        self.reminder.clone()
    }
    pub fn show(&mut self, visible: bool) {
        self.visible = visible;
        unsafe {
            ShowWindow(
                self.h,
                if visible && !self.editing {
                    SW_SHOWNOACTIVATE
                } else {
                    SW_HIDE
                },
            );
        }
        self.dirty = true;
    }
    pub fn edit(&mut self, value: bool) {
        self.editing = value;
        self.show(self.visible)
    }
    pub fn bounds(&mut self, b: &Value) {
        unsafe {
            let s = GetDpiForWindow(self.h).max(96) as f64 / 96.;
            SetWindowPos(
                self.h,
                HWND_TOPMOST,
                (b["x"].as_f64().unwrap_or(0.) * s).round() as i32,
                (b["y"].as_f64().unwrap_or(0.) * s).round() as i32,
                0,
                0,
                SWP_NOSIZE | SWP_NOACTIVATE,
            );
        }
    }
    pub fn pointer(&mut self, kind: u32, location: LPARAM) -> Vec<Click> {
        unsafe {
            if kind == WM_CAPTURECHANGED {
                return if self.drag.take().is_some() { vec![Click::Pause(false)] } else { vec![] };
            }
            if !matches!(kind, WM_MOUSEMOVE | WM_LBUTTONDOWN | WM_LBUTTONUP) {
                return vec![];
            }
            // Use the position recorded with the mouse message, including when the UI thread was busy.
            let client_y = (location >> 16) as i16 as i32;
            let mut pt = POINT { x: location as i16 as i32, y: client_y };
            ClientToScreen(self.h, &mut pt);
            let (x, y) = (pt.x, pt.y);
            if kind == WM_LBUTTONDOWN {
                SetCapture(self.h);
                self.drag = Some((x, y, x, y, false));
                return vec![Click::Pause(true)];
            }
            if let Some((sx, sy, lx, ly, moved)) = self.drag {
                let distance = (x - sx).abs() + (y - sy).abs();
                if kind == WM_MOUSEMOVE && (moved || distance >= 5) && (x != lx || y != ly) {
                    self.drag = Some((sx, sy, x, y, true));
                    let dpi = GetDpiForWindow(self.h).max(96) as f64 / 96.;
                    return vec![Click::Move(
                        ((x - lx) as f64 / dpi).round() as i32,
                        ((y - ly) as f64 / dpi).round() as i32,
                    )];
                }
                if kind == WM_LBUTTONUP {
                    self.drag = None;
                    ReleaseCapture();
                    let mut clicks = vec![Click::Pause(false)];
                    if !moved && distance < 5 {
                        let ly = client_y as f64 * 96. / GetDpiForWindow(self.h).max(96) as f64;
                        if ly >= 66. || (self.reminder.is_none() && ly > 42.) {
                            clicks.push(Click::Open)
                        } else if ly >= 35. {
                            if let Some(r) = &self.reminder {
                                clicks.push(Click::Complete(r.clone()))
                            }
                        }
                    }
                    return clicks;
                }
            }
            vec![]
        }
    }
    pub fn draw(&mut self) {
        unsafe {
            if !self.visible || self.editing {
                return;
            }
            let frame =
                (self.start.elapsed().as_millis() * 8 / TIMINGS[self.activity]) as usize % 8;
            if !self.dirty && frame == self.last {
                return;
            }
            self.last = frame;
            self.dirty = false;
            let dpi = GetDpiForWindow(self.h).max(96) as f64 / 96.;
            let n = (176. * dpi).round() as i32;
            let screen = GetDC(null_mut());
            let dc = CreateCompatibleDC(screen);
            let mut info: BITMAPINFO = std::mem::zeroed();
            info.bmiHeader.biSize = std::mem::size_of::<BITMAPINFOHEADER>() as u32;
            info.bmiHeader.biWidth = n;
            info.bmiHeader.biHeight = -n;
            info.bmiHeader.biPlanes = 1;
            info.bmiHeader.biBitCount = 32;
            let mut bits = null_mut();
            let bm = CreateDIBSection(dc, &info, DIB_RGB_COLORS, &mut bits, null_mut(), 0);
            if bm.is_null() {
                DeleteDC(dc);
                ReleaseDC(null_mut(), screen);
                return;
            }
            let old = SelectObject(dc, bm);
            let pixels = std::slice::from_raw_parts_mut(bits as *mut u8, (n * n * 4) as usize);
            let sheet = if self.wearing_scarf { &self.scarf_frames } else { &self.frames };
            let src = &sheet[(self.activity * 8 + frame) * FRAME..];
            let bh = if self.reminder.is_some() { 60 } else { 39 };
            for y in 0..n {
                for x in 0..n {
                    let xx = (x as f64 / dpi) as i32;
                    let yy = (y as f64 / dpi) as i32;
                    let k = ((y * n + x) * 4) as usize;
                    if inside(xx, yy, 162, bh) {
                        pixels[k..k + 4].copy_from_slice(&[239, 250, 255, 255]);
                    } else if (17..159).contains(&xx) && (34..176).contains(&yy) {
                        let fx = if self.flipped { 158 - xx } else { xx - 17 };
                        let j = (((yy - 34) as usize * SIDE) + fx as usize) * 4;
                        pixels[k..k + 4].copy_from_slice(&src[j..j + 4]);
                    } else {
                        pixels[k..k + 4].fill(0)
                    }
                }
            }
            SetBkMode(dc, TRANSPARENT as i32);
            let draw = |text: &str, y: i32, ht: i32, pt: i32, color: u32| {
                let font = CreateFontW(
                    -(pt as f64 * dpi).ceil() as i32,
                    0,
                    0,
                    0,
                    400,
                    0,
                    0,
                    0,
                    1,
                    0,
                    0,
                    4,
                    0,
                    wide("Microsoft YaHei UI").as_ptr(),
                );
                let prev = SelectObject(dc, font);
                SetTextColor(dc, color);
                let mut area = RECT {
                    left: (12. * dpi) as i32,
                    right: (164. * dpi) as i32,
                    top: (y as f64 * dpi) as i32,
                    bottom: ((y + ht) as f64 * dpi) as i32,
                };
                let words = wide(text);
                DrawTextW(
                    dc,
                    words.as_ptr(),
                    words.len() as i32 - 1,
                    &mut area,
                    DT_CENTER | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS | DT_NOPREFIX,
                );
                SelectObject(dc, prev);
                DeleteObject(font);
            };
            let msg = self
                .reminder
                .as_ref()
                .and_then(|v| v["content"].as_str())
                .unwrap_or(&self.message);
            draw(msg, 6, 22, 11, 0x414456);
            draw(
                if self.reminder.is_some() {
                    "✓ 完成这件事"
                } else {
                    &self.label
                },
                if self.reminder.is_some() { 34 } else { 26 },
                16,
                10,
                0x5d769a,
            );
            for y in 0..((bh + 4) as f64 * dpi).ceil() as i32 {
                for x in 0..n {
                    if inside((x as f64 / dpi) as i32, (y as f64 / dpi) as i32, 162, bh) {
                        pixels[((y * n + x) * 4 + 3) as usize] = 255;
                    }
                }
            }
            let sz = SIZE { cx: n, cy: n };
            let origin = POINT { x: 0, y: 0 };
            let blend = BLENDFUNCTION {
                BlendOp: AC_SRC_OVER as u8,
                BlendFlags: 0,
                SourceConstantAlpha: 255,
                AlphaFormat: AC_SRC_ALPHA as u8,
            };
            UpdateLayeredWindow(
                self.h,
                screen,
                null(),
                &sz,
                dc,
                &origin,
                0,
                &blend,
                ULW_ALPHA,
            );
            SelectObject(dc, old);
            DeleteObject(bm);
            DeleteDC(dc);
            ReleaseDC(null_mut(), screen);
        }
    }
}
pub fn call(channel: &str, args: Value, id: Value) -> Value {
    json!({"type":"ipc","window":"cat","channel":format!("desktop-cat:{channel}"),"args":args,"id":id})
}
