"""Emit approved code identifiers and EOL metadata, never server file contents."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import stat
import tarfile

ROOT = Path("/opt/desktop-cat")
CATALOG = ROOT / "app/code-backup/public-catalog.json"
ARCHIVE = ROOT / "backups/agent-phase1-20261013-153535/release.tar.gz"
PREFIX = "inner-pages-20261011-203610"


def permitted(path):
    p = PurePosixPath(path)
    if p.is_absolute() or str(p) != path or ".." in p.parts or not p.parts:
        return False
    banned = {"data", "uploads", "backup", "backups", "node_modules", "target",
              "dist", "depl", "tmp", ".git", "logs", "credentials"}
    if any(x.lower() in banned or x.lower().startswith(".env") for x in p.parts):
        return False
    if p.suffix.lower() in {".dump", ".db", ".sqlitedb", ".sqlite", ".pem", ".key",
                            ".log", ".tgz", ".gz", ".jar", ".exe", ".zip"}:
        return False
    return p.parts[0] in {"apps", "services", "deploy", "source", "web", "server"} or path in {
        "package.json", "pnpm-lock.yaml", "pnpm-workspace.yaml", "LICENSE", ".editorconfig"}


def verify(catalog, path, size, stream, result, eols):
    blob = hashlib.sha1(f"blob {size}\0".encode())
    small = bytearray() if size <= 8 * 1024 * 1024 else None
    while block := stream.read(1024 * 1024):
        blob.update(block)
        if small is not None:
            small.extend(block)
    oid = blob.hexdigest()
    if oid in catalog[path]:
        result[path] = oid
        return 0
    if small is not None and b"\0" not in small and b"\r\n" in small:
        lf = small.replace(b"\r\n", b"\n")
        if lf.replace(b"\n", b"\r\n") == small:
            oid = hashlib.sha1(f"blob {len(lf)}\0".encode() + lf).hexdigest()
            if oid in catalog[path]:
                result[path] = oid
                eols.append(path)
                return 0
    return 1


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.parse_args()  # This command accepts no input paths or destinations.
    catalog = {p: ids for p, ids in json.loads(CATALOG.read_text()).items() if permitted(p)}
    out = {}
    for folder in sorted((ROOT / "releases").iterdir()):
        if folder.is_symlink() or not folder.is_dir():
            continue
        result = {}
        eols = []
        unknown = 0
        for path in catalog:
            f = folder / path
            if f.resolve() != f or not f.is_file():
                continue
            with open(f, "rb", opener=lambda n, fl: os.open(n, fl | os.O_NOFOLLOW)) as stream:
                s = os.fstat(stream.fileno())
                if stat.S_ISREG(s.st_mode):
                    unknown += verify(catalog, path, s.st_size, stream, result, eols)
        if result or unknown:
            out["releases/" + folder.name] = {"files": result, "unmatched": unknown, "crlf": eols}
    if ARCHIVE.is_file() and ARCHIVE.resolve() == ARCHIVE:
        result = {}
        eols = []
        unknown = 0
        with tarfile.open(ARCHIVE, "r|gz") as archive:
            for member in archive:
                path = member.name.removeprefix(PREFIX + "/")
                if member.name == path or not member.isfile() or path not in catalog:
                    continue
                result.pop(path, None)
                with archive.extractfile(member) as stream:
                    unknown += verify(catalog, path, member.size, stream, result, eols)
        out["backups/" + PREFIX] = {"files": result, "unmatched": unknown, "crlf": eols}
    print(json.dumps(out, ensure_ascii=True))


if __name__ == "__main__":
    main()
