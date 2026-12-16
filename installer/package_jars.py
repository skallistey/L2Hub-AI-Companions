#!/usr/bin/env python3
"""Create a portable, hash-verified installer package from a completed L2Hub build ZIP."""
from __future__ import annotations
import argparse
import hashlib
import json
import zipfile
from pathlib import Path, PurePosixPath

PRODUCT = "L2Hub AI Companions"
TARGET = "ct26_highfive"


def main() -> int:
    parser = argparse.ArgumentParser(description="Package the JAR files from a completed High Five build")
    parser.add_argument("build_zip", type=Path, help="L2Hub build archive: servers/ct26_highfive/build/<build>.zip")
    parser.add_argument("output", type=Path, help="Output ready-to-install ZIP")
    parser.add_argument("--version", required=True, help="Add-on package version")
    args = parser.parse_args()
    if not args.build_zip.is_file():
        parser.error(f"Build archive not found: {args.build_zip}")
    files: dict[str, bytes] = {}
    with zipfile.ZipFile(args.build_zip) as source:
        for name in source.namelist():
            p = PurePosixPath(name)
            if not p.is_absolute() and ".." not in p.parts and p.parts and p.parts[0] == "libs" and p.suffix.lower() == ".jar":
                files[name] = source.read(name)
    if not files:
        parser.error("The L2Hub build archive contains no libs/*.jar files.")
    manifest = {
        "product": PRODUCT, "target": TARGET, "version": args.version,
        "source": "L2Hub ct26_highfive build archive",
        "files": [
            {"path": name, "size": len(data), "sha256": hashlib.sha256(data).hexdigest()}
            for name, data in sorted(files.items())
        ],
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.output, "w", compression=zipfile.ZIP_DEFLATED) as out:
        out.writestr("manifest.json", json.dumps(manifest, ensure_ascii=False, indent=2) + "\n")
        for name, data in sorted(files.items()):
            out.writestr(name, data)
    print(f"Created {args.output}: {len(files)} JAR files, version {args.version}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
