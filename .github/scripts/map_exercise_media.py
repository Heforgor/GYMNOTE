#!/usr/bin/env python3
"""Generate filename identifiers for private on-device exercise media import."""
import argparse
import hashlib
import json
from pathlib import Path
import re
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets/catalog"
REVISION = "7455efae41b330c265e7cd4b78dfa848e7ce5ebd"
SOURCE = f"https://raw.githubusercontent.com/hasaneyldrm/exercises-dataset/{REVISION}/data/exercises.json"
SHA256 = "656634224b8977b99a6d765470ee123260d4979715eaa4e7c0b7c8bb0d79f93d"
CREDIT = "© Gym visual — https://gymvisual.com/"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="Local copy of the pinned upstream JSON")
    parser.add_argument("--check", action="store_true", help="Compare to the committed map")
    args = parser.parse_args()
    if args.source:
        contents = args.source.read_bytes()
    else:
        with urlopen(SOURCE, timeout=30) as response:
            contents = response.read()
    if hashlib.sha256(contents).hexdigest() != SHA256:
        raise SystemExit("Unexpected source catalog SHA-256")
    source = json.loads(contents)
    current = json.loads((ASSETS / "exercises.json").read_bytes())
    entries = {row["id"]: row["nameEn"] for row in current}
    if len(source) != 1324 or len(current) != 1324 or {row["id"]: row["name"] for row in source} != entries:
        raise SystemExit("The pinned source and installed catalog differ")

    pairs = {}
    for row in source:
        source_id, media_id = row["id"], row["media_id"]
        if not re.fullmatch(r"[0-9]{4}", source_id) or not re.fullmatch(r"[A-Za-z0-9]+", media_id):
            raise SystemExit(f"Invalid media identity for {source_id}")
        stem = f"{source_id}-{media_id}"
        expected = (f"images/{stem}.jpg", f"videos/{stem}.gif", CREDIT)
        if (row["image"], row["gif_url"], row["attribution"]) != expected:
            raise SystemExit(f"Original media path or attribution changed for {source_id}")
        pairs[source_id] = media_id

    target = ASSETS / "exercise-media-ids.json"
    expected = (json.dumps(pairs, indent=2, sort_keys=True) + "\n").encode()
    if args.check:
        if target.read_bytes() != expected:
            raise SystemExit(f"{target} needs regeneration")
    else:
        target.write_bytes(expected)
    print(f"Verified {len(pairs)} image/GIF filename pairs. No media downloaded.")


if __name__ == "__main__":
    main()
