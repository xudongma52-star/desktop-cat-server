use crate::Event;
use crate::Proxy;
use serde_json::Value;
use std::{
    io::{BufRead, BufReader, Write},
    os::windows::process::CommandExt,
    path::Path,
    process::{Child, ChildStdin, Command, Stdio},
    sync::mpsc,
    thread,
};
pub struct Worker {
    process: Child,
    out: mpsc::Sender<Value>,
}
impl Worker {
    pub fn start(root: &Path, profile: &Path, proxy: Proxy) -> Result<Self, String> {
        let mut cmd = Command::new(root.join("runtime/node.exe"));
        cmd.arg(root.join("service/companion.cjs"))
            .current_dir(root)
            .env("BINGGAN_PROFILE", profile)
            .env(
                "BINGGAN_HOST",
                std::env::current_exe().map_err(|e| e.to_string())?,
            )
            .env_remove("NODE_OPTIONS")
            .env_remove("NODE_PATH")
            .env_remove("DESKTOP_CAT_API_URL")
            .env_remove("DESKTOP_CAT_WEB_URL")
            .creation_flags(0x08000000)
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null());
        if std::env::args()
            .any(|a| a == "desktop-cat://reconnect" || a == "desktop-cat://reconnect/")
        {
            cmd.arg("desktop-cat://reconnect");
        }
        let mut process = cmd
            .spawn()
            .map_err(|e| format!("无法启动桌面业务服务：{e}"))?;
        let mut pipe: ChildStdin = process.stdin.take().unwrap();
        let reader = BufReader::new(process.stdout.take().unwrap());
        let (out, input) = mpsc::channel::<Value>();
        thread::spawn(move || {
            for value in input {
                if serde_json::to_writer(&mut pipe, &value).is_err()
                    || pipe.write_all(b"\n").is_err()
                {
                    break;
                }
            }
        });
        thread::spawn(move || {
            for line in reader.lines().map_while(Result::ok) {
                if let Ok(item) = serde_json::from_str::<Value>(&line) {
                    if proxy.send_event(Event::Service(item)).is_err() {
                        return;
                    }
                }
            }
            let _ = proxy.send_event(Event::Lost);
        });
        Ok(Self { process, out })
    }
    pub fn send(&self, v: Value) {
        let _ = self.out.send(v);
    }
    pub fn close(&mut self) {
        self.send(serde_json::json!({"type":"quit"}));
        for _ in 0..20 {
            if matches!(self.process.try_wait(), Ok(Some(_))) {
                return;
            }
            thread::sleep(std::time::Duration::from_millis(50))
        }
        let _ = self.process.kill();
        let _ = self.process.wait();
    }
}
