use crate::{Event, Proxy};
use serde_json::{json, Value};
use std::{path::Path, sync::mpsc};
use webview2_com::{Microsoft::Web::WebView2::Win32::*, *};
use windows::{
    core::{Interface, HSTRING, PCWSTR, PWSTR},
    Win32::Foundation::{E_POINTER, HWND, RECT},
};
type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;
const PAGE: &str = "https://binggan.localhost/index.html";
fn allowed(s: &str) -> bool {
    s == PAGE || s == "https://binggan.localhost/index.html?view=listening"
}
pub struct Browser {
    controller: ICoreWebView2Controller,
    web: ICoreWebView2,
}
pub fn environment(profile: &Path) -> Result<ICoreWebView2Environment> {
    let folder = HSTRING::from(profile.as_os_str());
    let (tx, rx) = mpsc::channel();
    CreateCoreWebView2EnvironmentCompletedHandler::wait_for_async_operation(
        Box::new(move |handler| unsafe {
            CreateCoreWebView2EnvironmentWithOptions(PCWSTR::null(), &folder, None, &handler)
                .map_err(webview2_com::Error::WindowsError)
        }),
        Box::new(move |hr, value| {
            hr?;
            let _ = tx.send(value);
            Ok(())
        }),
    )?;
    Ok(rx.recv()?.ok_or(windows::core::Error::from(E_POINTER))?)
}
impl Browser {
    pub fn new(
        env: &ICoreWebView2Environment,
        hwnd: isize,
        folder: &Path,
        label: &str,
        proxy: Proxy,
    ) -> Result<Self> {
        let (tx, rx) = mpsc::channel();
        let env = env.clone();
        CreateCoreWebView2ControllerCompletedHandler::wait_for_async_operation(
            Box::new(move |handler| unsafe {
                env.CreateCoreWebView2Controller(HWND(hwnd as _), &handler)
                    .map_err(webview2_com::Error::WindowsError)
            }),
            Box::new(move |hr, value| {
                hr?;
                let _ = tx.send(value);
                Ok(())
            }),
        )?;
        let controller = rx.recv()?.ok_or(windows::core::Error::from(E_POINTER))?;
        let web = unsafe { controller.CoreWebView2()? };
        let cat = label == "cat";
        unsafe {
            let settings = web.Settings()?;
            settings.SetAreDefaultContextMenusEnabled(false)?;
            settings.SetAreDevToolsEnabled(false)?;
            settings.SetAreHostObjectsAllowed(false)?;
            web.cast::<ICoreWebView2_3>()?
                .SetVirtualHostNameToFolderMapping(
                    &HSTRING::from("binggan.localhost"),
                    &HSTRING::from(folder.as_os_str()),
                    COREWEBVIEW2_HOST_RESOURCE_ACCESS_KIND_DENY,
                )?;
            if cat {
                controller
                    .cast::<ICoreWebView2Controller2>()?
                    .SetDefaultBackgroundColor(COREWEBVIEW2_COLOR {
                        A: 0,
                        R: 0,
                        G: 0,
                        B: 0,
                    })?
            }
            let mut token = 0;
            web.add_NavigationStarting(
                &NavigationStartingEventHandler::create(Box::new(|_, args| {
                    if let Some(a) = args {
                        let mut s = PWSTR::null();
                        a.Uri(&mut s)?;
                        let uri = CoTaskMemPWSTR::from(s).to_string();
                        if !allowed(&uri) {
                            a.SetCancel(true)?
                        }
                    }
                    Ok(())
                })),
                &mut token,
            )?;
            web.add_NewWindowRequested(
                &NewWindowRequestedEventHandler::create(Box::new(|_, args| {
                    if let Some(a) = args {
                        a.SetHandled(true)?
                    }
                    Ok(())
                })),
                &mut token,
            )?;
            let key = label.to_owned();
            web.add_WebMessageReceived(
                &WebMessageReceivedEventHandler::create(Box::new(move |_, args| {
                    if let Some(a) = args {
                        let mut uri = PWSTR::null();
                        a.Source(&mut uri)?;
                        if !allowed(&CoTaskMemPWSTR::from(uri).to_string()) {
                            return Ok(());
                        }
                        let mut s = PWSTR::null();
                        a.TryGetWebMessageAsString(&mut s)?;
                        let msg = CoTaskMemPWSTR::from(s).to_string();
                        if msg.len() <= 15_000_000 {
                            if let Ok(mut v) = serde_json::from_str::<Value>(&msg) {
                                if v["type"] == "panel-ready" && key == "cat" {
                                    v["handle"] = json!(hwnd);
                                } else if !matches!(v["type"].as_str(), Some("ipc" | "ready")) {
                                    return Ok(());
                                }
                                v["window"] = json!(key);
                                let _ = proxy.send_event(Event::FromView(v));
                            }
                        }
                    }
                    Ok(())
                })),
                &mut token,
            )?;
        }
        let api = include_str!("frontend.js").replace(
            "/* FRONTEND_API */",
            include_str!("../service/frontend-api.js"),
        );
        let w = web.clone();
        AddScriptToExecuteOnDocumentCreatedCompletedHandler::wait_for_async_operation(
            Box::new(move |handler| unsafe {
                w.AddScriptToExecuteOnDocumentCreated(&HSTRING::from(api), &handler)
                    .map_err(webview2_com::Error::WindowsError)
            }),
            Box::new(|hr, _| hr),
        )?;
        let url = if cat {
            PAGE
        } else {
            "https://binggan.localhost/index.html?view=listening"
        };
        unsafe {
            web.Navigate(&HSTRING::from(url))?;
            controller.SetIsVisible(true)?;
        }
        Ok(Self { controller, web })
    }
    pub fn resize(&self, w: i32, h: i32) {
        unsafe {
            let _ = self.controller.SetBounds(RECT {
                left: 0,
                top: 0,
                right: w,
                bottom: h,
            });
        }
    }
    pub fn moved(&self) {
        unsafe {
            let _ = self.controller.NotifyParentWindowPositionChanged();
        }
    }
    pub fn exec(&self, script: &str) {
        unsafe {
            let _ = self.web.ExecuteScript(&HSTRING::from(script), None);
        }
    }
}
impl Drop for Browser {
    fn drop(&mut self) {
        unsafe {
            let _ = self.controller.Close();
        }
    }
}
