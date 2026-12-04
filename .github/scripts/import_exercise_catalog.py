#!/usr/bin/env python3
"""Convert the pinned, licensed exercise text to GYMNOTE's offline assets."""

import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[2]
REVISION = "7455efae41b330c265e7cd4b78dfa848e7ce5ebd"
UPSTREAM = f"https://raw.githubusercontent.com/hasaneyldrm/exercises-dataset/{REVISION}"
SOURCE_SHA256 = "656634224b8977b99a6d765470ee123260d4979715eaa4e7c0b7c8bb0d79f93d"
LICENSE_SHA256 = "99230e0c2e74c54386e31e7282fc4d939ca14942df542b706fcd9fa71c3187fa"
SOURCE_SIZE = 1324
CARDIO_SIZE = 29
ASSETS = ROOT / "app/src/main/assets"


def table(name):
    result = {}
    for line in (ROOT / "catalog" / name).read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        key, label = line.split("|", 1)
        if key in result:
            raise ValueError(f"{name}: duplicate key {key}")
        result[key] = label
    return result


def source_bytes(path, remote_path, expected_sha256):
    if path is None:
        with urlopen(f"{UPSTREAM}/{remote_path}", timeout=45) as response:
            data = response.read()
    else:
        data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected_sha256:
        raise ValueError(f"{remote_path}: source SHA-256 changed")
    return data


def render_name(name, terms):
    # The original English title is retained verbatim in the asset.
    # Parentheses and version suffixes distinguish similar exercise variants.
    text = re.sub(r"\bv\.\s*(\d+)", r"(\1형)", name.lower())
    text = re.sub(r"(\d+) degrees\b", r"\1°", text)
    text = text.replace("в°", "°").replace("-", " ").replace("_", " ").replace(",", " ").replace(".", " ")
    # Put trailing surface/equipment modifiers after the movement name in Korean.
    text = re.sub(
        r"(?<![\w(])((?:on (?:the )?(?:exercise ball|stability ball|bosu ball|floor|(?:incline |decline |flat )?bench|high parallel bars|straight bar|dip cage)|with support))(?=$| (?:\())",
        r"(\1)",
        text,
    )
    widths = sorted({len(term.split()) for term in terms}, reverse=True)

    def translate(part):
        words = part.split()
        result = []
        offset = 0
        while offset < len(words):
            for width in widths:
                if offset + width > len(words):
                    continue
                phrase = " ".join(words[offset:offset + width])
                if phrase in terms:
                    if terms[phrase]:
                        result.append(terms[phrase])
                    offset += width
                    break
            else:
                word = words[offset]
                if not re.fullmatch(r"\d+(?:/\d+)?[°형]?", word):
                    raise ValueError(f"unmapped name term {word!r} in {name!r}")
                result.append(word)
                offset += 1
        return " ".join(result)

    tokens = re.split(r"([()])", text)
    result = " ".join(token if token in ("(", ")") else translate(token) for token in tokens)
    return re.sub(r"\s+", " ", result).strip().replace("( ", "(").replace(" )", ")")


def convert(rows):
    taxonomy = json.loads((ROOT / "catalog/taxonomy.json").read_text(encoding="utf-8"))
    terms = table("ko-terms.tsv")
    overrides = table("ko-name-overrides.tsv")
    aliases = table("aliases.tsv")
    counts = Counter(row["id"] for row in rows)
    if len(rows) != SOURCE_SIZE or len(counts) != SOURCE_SIZE or not all(re.fullmatch(r"[0-9]{4}", key) for key in counts):
        raise ValueError("Expected 1,324 distinct four-character source IDs")
    if sum(row["category"] == "cardio" for row in rows) != CARDIO_SIZE:
        raise ValueError("The pinned catalog should have 29 cardio exercises")
    if (overrides.keys() | aliases.keys()) - counts.keys():
        raise ValueError("A name override or alias points to an unknown source ID")

    result = []
    for row in sorted(rows, key=lambda row: row["id"]):
        source_id = row["id"]
        name = row["name"]
        equipment = row["equipment"]
        target = row["target"]
        support = row["secondary_muscles"]
        instructions = row["instructions"]
        name_ko = overrides.get(source_id) or render_name(name, terms)
        if not all(x.strip() for x in (name, name_ko, instructions["ko"], instructions["en"])):
            raise ValueError(f"{source_id}: a required title or instruction is empty")
        result.append({
            "id": source_id,
            "nameEn": name,
            "nameKo": name_ko,
            "aliases": aliases.get(source_id, ""),
            "category": row["category"],
            "categoryKo": taxonomy["categories"][row["category"]],
            "bodyPart": row["body_part"],
            "equipment": equipment,
            "equipmentKo": taxonomy["equipment"][equipment],
            "target": target,
            "targetKo": taxonomy["muscles"][target],
            "muscleGroup": row["muscle_group"],
            "secondaryMuscles": support,
            "secondaryMusclesKo": list(dict.fromkeys(taxonomy["muscles"][name] for name in support)),
            "instructionsEn": instructions["en"],
            "instructionsKo": instructions["ko"],
        })
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="A cached copy of the pinned data/exercises.json")
    parser.add_argument("--license", type=Path, help="A cached copy of the pinned LICENSE")
    parser.add_argument("--check", action="store_true", help="Verify the committed assets against the source")
    args = parser.parse_args()
    raw = source_bytes(args.source, "data/exercises.json", SOURCE_SHA256)
    license_text = source_bytes(args.license, "LICENSE", LICENSE_SHA256)
    records = convert(json.loads(raw))
    outputs = {
        ASSETS / "catalog/exercises.json": (
            "[\n" + ",\n".join(
                json.dumps(row, ensure_ascii=False, separators=(",", ":")) for row in records
            ) + "\n]\n"
        ).encode(),
        ASSETS / "licenses/exercises-dataset.txt": license_text,
    }
    for path, data in outputs.items():
        if args.check:
            if path.read_bytes() != data:
                raise ValueError(f"{path.relative_to(ROOT)} needs regeneration")
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    print(f"{len(records)} exercises ({CARDIO_SIZE} cardio) from {REVISION}")


if __name__ == "__main__":
    main()
