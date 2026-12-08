"""Fetch public Roboflow Universe project metadata and YOLO exports via the Roboflow REST API.

The API key is read from a file (default: ~/.roboflow_api_key) and is never printed, logged or
written anywhere. Any error text is redacted before printing.

Usage:
  python roboflow_fetch.py info <workspace>/<project> [...]
  python roboflow_fetch.py download <workspace>/<project> <version> <out_dir> [--format yolov8]
"""
from __future__ import annotations

import argparse
import json
import sys
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

API = "https://api.roboflow.com"
UA = "dataset-prep/1.0"


def load_key(path: Path) -> str:
    if not path.exists() and path.with_name(path.name + ".txt").exists():
        path = path.with_name(path.name + ".txt")  # Notepad adds .txt
    if not path.exists():
        sys.exit(f"API key file not found: {path} (or {path.name}.txt)")
    key = path.read_text(encoding="utf-8-sig").strip()
    if not key or " " in key:
        sys.exit("API key file is empty or malformed")
    return key


def redact(text: str, key: str) -> str:
    return text.replace(key, "***") if key else text


def get_json(url: str, key: str) -> dict:
    sep = "&" if "?" in url else "?"
    req = urllib.request.Request(f"{url}{sep}api_key={urllib.parse.quote(key)}", headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")[:300]
        raise RuntimeError(redact(f"HTTP {e.code} for {url}: {body}", key)) from None
    except Exception as e:
        raise RuntimeError(redact(f"{type(e).__name__} for {url}: {e}", key)) from None


def info(projects: list[str], key: str) -> None:
    for p in projects:
        try:
            d = get_json(f"{API}/{p}", key)
        except RuntimeError as e:
            print(f"== {p}: ERROR {e}")
            continue
        proj = d.get("project", {})
        versions = d.get("versions", [])
        print(f"== {p}")
        print("  name:", proj.get("name"), "| type:", proj.get("type"), "| license:", proj.get("license"),
              "| images:", proj.get("images"), "| public:", proj.get("public"))
        print("  classes:", json.dumps(proj.get("classes", {}))[:600])
        for v in versions[-5:]:
            print(f"  version {v.get('id', '').split('/')[-1]}: images={v.get('images')} splits={v.get('splits')} "
                  f"preprocessing={json.dumps(v.get('preprocessing'))[:160]} augmentation={json.dumps(v.get('augmentation'))[:160]}")
        meta = {"project": {k: proj.get(k) for k in ("id", "name", "type", "license", "images", "classes", "created", "updated")},
                "versions": [{k: v.get(k) for k in ("id", "name", "images", "splits", "preprocessing", "augmentation", "created")} for v in versions]}
        out = Path("roboflow_meta"); out.mkdir(exist_ok=True)
        (out / f"{p.replace('/', '__')}.json").write_text(json.dumps(meta, indent=2), encoding="utf-8")


def download(project: str, version: str, out_dir: Path, fmt: str, key: str) -> None:
    d = get_json(f"{API}/{project}/{version}/{fmt}", key)
    link = d.get("export", {}).get("link")
    if not link:
        sys.exit(redact(f"No export link returned: {json.dumps(d)[:300]}", key))
    out_dir.mkdir(parents=True, exist_ok=True)
    zpath = out_dir / "export.zip"
    try:
        req = urllib.request.Request(link, headers={"User-Agent": UA})
        with urllib.request.urlopen(req, timeout=600) as r, open(zpath, "wb") as f:
            while chunk := r.read(1 << 20):
                f.write(chunk)
    except Exception as e:
        sys.exit(redact(f"download failed: {type(e).__name__}: {e}", key))
    with zipfile.ZipFile(zpath) as z:
        z.extractall(out_dir / "export")
    print(f"downloaded {zpath.stat().st_size / 1e6:.1f} MB -> {out_dir / 'export'}")


def main():
    p = argparse.ArgumentParser()
    p.add_argument("cmd", choices=["info", "download"])
    p.add_argument("args", nargs="+")
    p.add_argument("--format", default="yolov8")
    p.add_argument("--key-file", type=Path, default=Path.home() / ".roboflow_api_key")
    a = p.parse_args()
    key = load_key(a.key_file)
    if a.cmd == "info":
        info(a.args, key)
    else:
        project, version, out = a.args
        download(project, version, Path(out), a.format, key)


if __name__ == "__main__":
    main()
