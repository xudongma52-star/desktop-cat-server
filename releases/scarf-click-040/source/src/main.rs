#![cfg_attr(windows, windows_subsystem = "windows")]
mod browser;
mod pet;
mod platform;
mod shell;
mod storage;
mod worker;
#[derive(Clone)]
struct Proxy {
    tx: std::sync::mpsc::Sender<Event>,
    thread: u32,
}
impl Proxy {
    fn send_event(&self, event: Event) -> Result<(), ()> {
        self.tx.send(event).map_err(|_| ())?;
        shell::wake(self.thread);
        Ok(())
    }
}
#[derive(Debug)]
enum Event {
    FromView(serde_json::Value),
    Service(serde_json::Value),
    Lost,
    Window(isize, u32, usize, isize),
}
fn main() {
    if let Some(arg) = std::env::args().nth(1) {
        if arg == "--quit-for-upgrade" {
            if !platform::stop_running() {
                std::process::exit(1)
            }
            return;
        }
        if arg == "--protect" || arg == "--unprotect" {
            if storage::transform(arg == "--protect").is_err() {
                std::process::exit(1)
            }
            return;
        }
    }
    let result = (|| {
        let exe = std::env::current_exe().map_err(|e| e.to_string())?;
        let root = exe.parent().ok_or("无法定位安装目录")?;
        let profile = std::path::PathBuf::from(std::env::var_os("APPDATA").ok_or("缺少用户目录")?)
            .join("@desktop-cat")
            .join("desktop-native");
        shell::run(root, &profile)
    })();
    if let Err(error) = result {
        platform::error(&error);
        std::process::exit(1);
    }
}
