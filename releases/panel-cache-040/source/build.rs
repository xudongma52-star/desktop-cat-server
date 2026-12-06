fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() != Ok("windows") {
        return;
    }
    let object = std::path::PathBuf::from(std::env::var_os("OUT_DIR").unwrap()).join("brand.o");
    let output = std::process::Command::new("x86_64-w64-mingw32-windres")
        .args(["-c", "65001", "app.rc", "-O", "coff", "-o"])
        .arg(&object)
        .status()
        .expect("windres");
    assert!(output.success(), "无法嵌入应用图标");
    println!("cargo:rustc-link-arg={}", object.display());
    println!("cargo:rerun-if-changed=app.rc");
    println!("cargo:rerun-if-changed=icon.ico");
}
