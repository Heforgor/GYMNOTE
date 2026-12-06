#!/usr/bin/env python3
"""Generate filename identifiers for private on-device exercise media import."""
import argparse
import hashlib
import json
from pathlib import Path
import re
from struct import unpack
from zipfile import ZipFile
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets/catalog"
REVISION = "7455efae41b330c265e7cd4b78dfa848e7ce5ebd"
SOURCE = f"https://raw.githubusercontent.com/hasaneyldrm/exercises-dataset/{REVISION}/data/exercises.json"
SHA256 = "656634224b8977b99a6d765470ee123260d4979715eaa4e7c0b7c8bb0d79f93d"
CREDIT = "© Gym visual — https://gymvisual.com/"


def source_frame_count(media):
    """Read enough GIF structure to distinguish an animation from a static collage."""
    header = media.read(13)
    if len(header) != 13 or header[:6] not in (b"GIF87a", b"GIF89a") or unpack("<HH", header[6:10]) != (180, 180):
        return 0

    def discard(length):
        if len(media.read(length)) != length:
            raise ValueError("truncated GIF")

    def color_table(flags):
        if flags & 0x80:
            discard(3 << ((flags & 7) + 1))

    def blocks():
        while True:
            length = media.read(1)
            if length == b"\x00":
                return
            if not length:
                raise ValueError("truncated GIF blocks")
            discard(length[0])

    count = 0
    try:
        color_table(header[10])
        while True:
            tag = media.read(1)
            if tag == b";":
                return count
            if tag == b"!":
                discard(1)
                blocks()
            elif tag == b",":
                descriptor = media.read(9)
                if len(descriptor) != 9:
                    return 0
                color_table(descriptor[8])
                discard(1)
                blocks()
                count += 1
            else:
                return 0
    except ValueError:
        return 0


def inventory(archive_path):
    """Read-only diagnostics for a user's private ZIP. No media is extracted or shipped."""
    identities = json.loads((ASSETS / "exercise-media-ids.json").read_bytes())
    expected = {f"videos/{key}-{value}.gif": key for key, value in identities.items()}
    located = set()
    invalid = set()
    duplicates = set()
    static = set()
    with ZipFile(archive_path) as archive:
        for entry in archive.infolist():
            parts = entry.filename.split("/")
            key = expected.get("/".join(parts[-2:]))
            if key is None:
                continue
            if key in located:
                duplicates.add(key)
            located.add(key)
            with archive.open(entry) as media:
                count = source_frame_count(media) if 0 < entry.file_size <= 4 * 1024 * 1024 else 0
            if count == 0:
                invalid.add(key)
            elif count == 1:
                static.add(key)
    missing = set(identities) - located
    for label, ids in [("No source GIF", missing), ("Invalid GIF", invalid), ("Single-frame GIF", static), ("Duplicate GIF", duplicates)]:
        print(f"{label} ({len(ids)}): {', '.join(sorted(ids))}")
    print(f"{len(located - invalid - duplicates - static)} sources have multiple frames; inspect the opening poses separately.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="Local copy of the pinned upstream JSON")
    parser.add_argument("--check", action="store_true", help="Compare to the committed map")
    parser.add_argument("--inventory", type=Path, help="Report missing or invalid GIF IDs in an existing private ZIP")
    args = parser.parse_args()
    if args.inventory:
        inventory(args.inventory)
        return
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
