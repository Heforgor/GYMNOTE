#!/usr/bin/env python3
"""Convert the pinned, licensed exercise text to GYMNOTE's offline assets."""

import argparse
import csv
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import unicodedata
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[2]
REVISION = "7455efae41b330c265e7cd4b78dfa848e7ce5ebd"
UPSTREAM = f"https://raw.githubusercontent.com/hasaneyldrm/exercises-dataset/{REVISION}"
SOURCE_SHA256 = "656634224b8977b99a6d765470ee123260d4979715eaa4e7c0b7c8bb0d79f93d"
LICENSE_SHA256 = "99230e0c2e74c54386e31e7282fc4d939ca14942df542b706fcd9fa71c3187fa"
SOURCE_SIZE = 1324
CARDIO_SIZE = 29
ASSETS = ROOT / "app/src/main/assets"
FOCUS = ASSETS / "catalog/muscle-focus.tsv"


def muscle_focus(rows):
    muscles = set(json.loads((ROOT / "catalog/taxonomy.json").read_text(encoding="utf-8"))["muscles"].values())
    entries = {row["id"]: row for row in rows}
    overrides = {}
    for line in FOCUS.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        key, expected, focus = line.split("|")
        if key in overrides or key not in entries or entries[key]["nameEn"] != expected:
            raise ValueError(f"Muscle focus identity changed: {key} {expected}")
        values = focus.split(",")
        if len(values) != len(set(values)) or not set(values) <= muscles:
            raise ValueError(f"Invalid muscle focus: {key} {focus}")
        overrides[key] = values
    for row in rows:
        if row["targetKo"] not in muscles or not set(row["secondaryMusclesKo"]) <= muscles:
            raise ValueError(f"Invalid muscle metadata for {row['id']}")
    return overrides


def audit_local(pattern):
    rows = json.loads((ASSETS / "catalog/exercises.json").read_bytes())
    ids = {row["id"] for row in rows}
    media = json.loads((ASSETS / "catalog/exercise-media-ids.json").read_bytes())
    if len(rows) != SOURCE_SIZE or len(ids) != SOURCE_SIZE or ids != media.keys():
        raise ValueError("Catalog and media IDs differ")
    overrides = muscle_focus(rows)
    audit_korean(rows)
    if (ASSETS / "catalog/reviewed-exercises.json").read_bytes() != catalogue_bytes(reviewed_catalog(rows)):
        raise ValueError("Reviewed catalogue needs regeneration")
    print(f"{len(ids)} unique exercise/media IDs; {len(overrides)} reviewed focus overrides")
    print("Source primary muscle counts:", dict(Counter(row["targetKo"] for row in rows).most_common()))
    starters = ROOT / "app/src/main/java/com/gymnote/app/data/Catalog.kt"
    starter_metadata = {}
    titles = {f"exercises-dataset:{row['id']}": row["nameKo"] for row in rows}
    for line in starters.read_text(encoding="utf-8").splitlines():
        fields = line.split("|")
        if len(fields) == 7:
            key = "gymnote-" + fields[0]
            starter_metadata[key] = (fields[2], fields[5], fields[3])
            titles[key] = fields[1]
    reviewed = starters.with_name("ReviewedCatalog.kt").read_text(encoding="utf-8")
    reviewed_ids = set()
    for line in reviewed.splitlines():
        if not line.startswith(("gymnote-", "exercises-dataset:")):
            continue
        exercise_id, name, *_ = line.split("|")
        if exercise_id in reviewed_ids or (exercise_id.startswith("exercises-dataset:") and exercise_id not in titles):
            raise ValueError(f"Invalid reviewed exercise ID: {exercise_id}")
        if len(line.split("|")) != 11:
            raise ValueError(f"Malformed reviewed exercise: {exercise_id}")
        reviewed_ids.add(exercise_id)
        titles[exercise_id] = name
    duplicate_rules = starters.with_name("CatalogDuplicates.kt").read_text(encoding="utf-8")
    retired = dict(re.findall(r'"([^"]+)" to "([^"]+)"', duplicate_rules))
    same_names = {}
    for exercise_id, title in titles.items():
        if exercise_id not in retired:
            key = "".join(char for char in unicodedata.normalize("NFKC", title).lower() if char.isalnum())
            same_names.setdefault(key, []).append(exercise_id)
    collisions = [group for group in same_names.values() if len(group) > 1]
    print(f"{len(collisions)} active same-name groups after applying reviewed duplicate rules")
    for group in collisions:
        print("Review identical names:", [(key, titles[key]) for key in group])
    by_id = {"exercises-dataset:" + row["id"]: row for row in rows}
    candidates = {}
    with (ROOT / "catalog/workout-guide-mapping.tsv").open(encoding="utf-8") as file:
        for mapping in csv.DictReader(file, delimiter="\t"):
            candidates.setdefault(mapping["slug"], []).append(mapping["exerciseId"])
    for slug, group in candidates.items():
        legacy = [key for key in group if key in starter_metadata]
        current = [by_id[key] for key in group if key in by_id]
        if legacy and current:
            print("Review shared artwork:", slug, [starter_metadata[key] for key in legacy])
            for row in current:
                print(row["id"], row["nameEn"], row["equipment"], row["target"], row["instructionsEn"])
    if pattern:
        for row in rows:
            if re.search(pattern, row["nameEn"], re.I):
                print(row["id"], row["nameEn"], ":", row["target"], "/", row["category"],
                      "/", ",".join(row["secondaryMuscles"]), "=>", ",".join(overrides.get(row["id"], [])))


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



# Keep base translations available for previous-name aliases.
NAME_STYLE = (
    ("레버 머신", "머신"),
    ("평행 그립", "뉴트럴 그립"),
    ("V 바", "V바"),
)
INSTRUCTION_STYLE = (
    ("손잡이를 시작 위치로 돌아옵니다", "손잡이를 시작 위치로 되돌립니다"),
    ("손을 머리 옆에 옵니다", "손을 머리 양옆으로 가져옵니다"),
    ("견갑골을 함께 짜주", "견갑골을 모아주"),
    ("견갑골을 함께 짜면서", "견갑골을 모으면서"),
    ("견갑골을 조이고", "견갑골을 모으고"),
    ("견갑골을 조입니다", "견갑골을 모읍니다"),
    ("잠금하지 않으면서", "완전히 잠그지 않으면서"),
    ("잠금하지 않고", "완전히 잠그지 않고"),
    ("원하는 수의 반복을 수행합니다", "원하는 횟수만큼 반복합니다"),
    ("원하는 반복 횟수만큼 반복", "원하는 횟수만큼 반복"),
    ("시작 위치로 돌아", "시작 자세로 돌아"),
    ("처음 위치로 돌아", "시작 자세로 돌아"),
    ("숨을 마신다", "숨을 들이쉰다"),
    ("숨을 마십니다", "숨을 들이쉽니다"),
    ("어깨 넓이", "어깨너비"),
    ("어깨 너비", "어깨너비"),
    ("레버 머신", "머신"),
    ("스미스 기계", "스미스 머신"),
    ("케이블 기계", "케이블 머신"),
    ("백레스트", "등받이"),
    ("풋플레이트", "발판"),
    ("풋패드", "발 패드"),
    ("케이블 어태치먼트", "케이블 부속"),
    ("로프 어태치먼트", "로프 손잡이"),
    ("핸들을", "손잡이를"),
    ("핸들은", "손잡이는"),
    ("핸들이", "손잡이가"),
    ("핸들과", "손잡이와"),
    ("핸들", "손잡이"),
    ("팔의 윗부분", "상완"),
    ("넓적다리", "허벅지"),
    ("하단부 등", "허리"),
    ("글루트", "둔근"),
    ("대퇴 사두근", "대퇴사두근"),
    ("니트럴 그립", "뉴트럴 그립"),
    ("중립 그립", "뉴트럴 그립"),
    ("오버그립", "오버핸드 그립"),
    ("언더그립", "언더핸드 그립"),
)
INSTRUCTION_OVERRIDES = {
    "1329": "발을 어깨너비로 벌리고 양손에 덤벨을 듭니다. 무릎을 살짝 굽히고 엉덩이를 접어 상체를 숙인 뒤 등을 곧게 유지합니다. 양팔을 아래로 늘어뜨리고 손바닥은 몸 쪽을 향하게 합니다. 코어에 힘을 주고 팔꿈치를 몸 가까이에 둔 채 덤벨을 가슴 쪽으로 당깁니다. 당기면서 손바닥이 몸 바깥쪽을 향하도록 돌립니다. 최고 지점에서 견갑골을 모은 뒤 덤벨을 천천히 내리면서 손바닥을 시작 방향으로 되돌립니다. 원하는 횟수만큼 반복합니다.",
    "1739": "발을 어깨너비로 벌리고 양손에 덤벨을 듭니다. 무릎을 살짝 굽히고 등을 곧게 유지한 채 상체를 앞으로 숙입니다. 한쪽 팔꿈치를 몸 가까이에 고정하고 팔을 뒤로 폅니다. 잠시 멈췄다가 덤벨을 천천히 시작 자세로 되돌립니다. 반대쪽 팔도 같은 방법으로 실시하고 매 반복마다 양쪽을 번갈아 움직입니다.",
    "2139": "좌석 높이와 손잡이 위치를 편하게 조절합니다. 에르고미터에 등을 곧게 펴고 앉아 발을 페달에 올립니다. 양손으로 손잡이를 잡고 팔꿈치를 90도로 굽힙니다. 손잡이를 부드럽게 밀고 당기면서 팔로 크랭크를 돌립니다. 원하는 시간이나 횟수만큼 계속합니다.",
    "0606": "시트 높이와 발판 위치를 조절합니다. 머신에 앉아 가슴을 패드에 대고 발바닥을 발판에 붙입니다. 어깨너비보다 약간 넓게 오버핸드 그립으로 손잡이를 잡습니다. 등을 곧게 유지하고 코어에 힘을 줍니다. 견갑골을 모으면서 손잡이를 몸통 쪽으로 당깁니다. 최대 수축 지점에서 잠시 멈춘 뒤 손잡이를 천천히 시작 위치로 되돌립니다. 원하는 횟수만큼 반복합니다.",
    "0576": "시트 높이를 조절하고 머신에 앉아 등을 패드에 붙입니다. 오버핸드 그립으로 손잡이를 잡고 팔꿈치를 90도로 굽힙니다. 숨을 내쉬며 손잡이를 앞으로 밀어 팔을 폅니다. 끝 지점에서 잠시 멈춘 뒤, 숨을 들이쉬며 천천히 시작 자세로 돌아옵니다. 원하는 횟수만큼 반복합니다.",
    "0577": "시트 높이를 조절하고 머신에 앉아 등을 패드에 붙입니다. 오버핸드 그립으로 손잡이를 잡고 팔꿈치를 90도로 굽힙니다. 숨을 내쉬며 손잡이를 앞으로 밀어 팔을 폅니다. 끝 지점에서 잠시 멈춘 뒤, 숨을 들이쉬며 천천히 시작 자세로 돌아옵니다. 원하는 횟수만큼 반복합니다.",
}
GRIP_SENTENCE_OVERRIDES = {
    "0007": ("손으로 손잡이를 잡되 손바닥이 위를 향하고 어깨 넓이보다 약간 넓게 잡습니다.", "어깨너비보다 약간 넓게 오버핸드 그립으로 손잡이를 잡습니다."),
    "0248": ("손가락이 위를 향하고 어깨 너비보다 약간 더 넓게 바벨을 잡으십시오.", "몸을 숙여 어깨너비보다 약간 넓게 오버핸드 그립으로 바벨을 잡습니다."),
    "0038": ("발을 어깨넓이로 벌리고 서서 손가락이 앞을 향하도록 바벨을 잡고 손바닥이 위를 향하게 합니다.", "발을 어깨너비로 벌리고 서서 손바닥이 위를 향하는 언더핸드 그립으로 바벨을 잡습니다."),
    "0110": ("발을 어깨 너비로 벌리고 서서 바벨을 손바닥이 위를 향하도록 엎질러 잡습니다.", "발을 어깨너비로 벌리고 똑바로 서서 손바닥이 위를 향하는 언더핸드 그립으로 바벨을 잡습니다."),
}
# Source titles and steps disagree, or the distinction cannot be determined.
SOURCE_REVIEW_IDS = {"0118", "0139", "0165", "0177", "0200", "0203", "0213", "0580", "0808", "0815", "0816",
                     "1320", "1321", "1323", "1349", "1351", "1439", "2327", "2736", "3195"}


def polished_title(title):
    for old, new in NAME_STYLE:
        title = title.replace(old, new)
    return title


def with_search_aliases(aliases, name_en, previous_name, new_name):
    if previous_name == new_name:
        return aliases
    return "; ".join(dict.fromkeys([part.strip() for part in aliases.split(";") if part.strip()]
                                   + [previous_name, name_en]))


def sport_title(source_id, english, title):
    if re.search(r"\bpalm rotational\b", english):
        title = title.replace("손바닥 회전", "로테이션")
    if source_id != "1623" and re.search(r"\bpalms?[- ]in\b", english):
        title = title.replace("손바닥 안쪽", "뉴트럴 그립")
    if re.search(r"\bpalms?[- ]up\b", english):
        title = title.replace("손바닥 위쪽", "언더핸드 그립").replace("손바닥 위", "언더핸드 그립")
    if re.search(r"\balternat(?:e|ing)\b", english):
        title = title.replace("교대", "얼터네이팅")
    if source_id == "1739":
        title = title.replace("얼터네이팅 삼두근 킥백", "얼터네이팅 킥백")
    return title


def catalogue_label(source_id, english, original, aliases):
    previous = polished_title(original)
    title = sport_title(source_id, english, previous)
    aliases = with_search_aliases(aliases, english, original, previous)
    return title, with_search_aliases(aliases, english, previous, title)


def correct_instruction_step(english, korean):
    overhand = bool(re.search(r"\boverhand\b", english, re.I))
    underhand = bool(re.search(r"\bunderhand\b", english, re.I))
    neutral = bool(re.search(r"\b(?:neutral|parallel) grip\b", english, re.I))
    palms = re.search(r"\bpalms?\b[^.!?;]{0,20}\b(?:facing|face|pointing)\b", english, re.I)
    facing_each_other = bool(re.search(r"\bpalms?\s+facing each other\b", english, re.I))
    if overhand and not underhand and not neutral and not facing_each_other:
        korean = korean.replace("손바닥을 위로 향하게 하여", "오버핸드 그립으로")
        korean = korean.replace("손가락을 위로 향하게 하는 오버핸드 그립", "오버핸드 그립")
    if underhand and not overhand and not neutral and not facing_each_other:
        korean = re.sub(r"손가락이 위를 향하는 (?:언더핸드 |언더)?그립", "언더핸드 그립", korean)
        korean = korean.replace("손가락을 위로 향하게 하는 언더핸드 그립", "언더핸드 그립")
        korean = korean.replace("역그립", "언더핸드 그립")
    if neutral and not overhand and not underhand:
        korean = korean.replace("패럴렛 그립", "뉴트럴 그립")
    if palms and not (facing_each_other and (overhand or underhand)):
        korean = re.sub(r"손가락(?=(?:이|을|은)\s+(?:위|아래|서로|몸))", "손바닥", korean)
    if re.search(r"\bdecline bench\b", english, re.I) and not re.search(r"\bincline\b", english, re.I):
        korean = korean.replace("인클라인 벤치", "디클라인 벤치")
    if re.search(r"\bincline bench\b", english, re.I) and not re.search(r"\bdecline\b", english, re.I):
        korean = korean.replace("디클라인 벤치", "인클라인 벤치")
    return korean


def polished_instructions(source_id, english, korean):
    if source_id in INSTRUCTION_OVERRIDES:
        return INSTRUCTION_OVERRIDES[source_id]
    if source_id in GRIP_SENTENCE_OVERRIDES:
        korean = korean.replace(*GRIP_SENTENCE_OVERRIDES[source_id])
    if source_id not in SOURCE_REVIEW_IDS:
        split = r"(?<=[.!?])(\s+)"
        en_steps, ko_steps = re.split(split, english), re.split(split, korean)
        # Use only one-to-one sentence alignment. Keep different sentence structures intact.
        if len(en_steps) == len(ko_steps):
            for i in range(0, len(en_steps), 2):
                ko_steps[i] = correct_instruction_step(en_steps[i], ko_steps[i])
            korean = "".join(ko_steps)
    for old, new in INSTRUCTION_STYLE:
        korean = korean.replace(old, new)
    return korean


def audit_korean(rows):
    terms = table("ko-terms.tsv")
    overrides = table("ko-name-overrides.tsv")
    aliases = table("aliases.tsv")
    for row in rows:
        source_id = row["id"]
        original = overrides.get(source_id) or render_name(row["nameEn"], terms)
        title, expected_aliases = catalogue_label(source_id, row["nameEn"], original, aliases.get(source_id, ""))
        if row["nameKo"] != title or row["aliases"] != expected_aliases:
            raise ValueError(f"{source_id}: Korean title or searchable aliases need regeneration")
        if polished_instructions(source_id, row["instructionsEn"], row["instructionsKo"]) != row["instructionsKo"]:
            raise ValueError(f"{source_id}: Korean instructions need regeneration")
    print("Korean titles, aliases and instruction rules verified")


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
        previous_name = overrides.get(source_id) or render_name(name, terms)
        name_ko, search_aliases = catalogue_label(source_id, name, previous_name, aliases.get(source_id, ""))
        if not all(x.strip() for x in (name, name_ko, instructions["ko"], instructions["en"])):
            raise ValueError(f"{source_id}: a required title or instruction is empty")
        result.append({
            "id": source_id,
            "nameEn": name,
            "nameKo": name_ko,
            "aliases": search_aliases,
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
            "instructionsKo": polished_instructions(source_id, instructions["en"], instructions["ko"]),
        })
    return result



def reviewed_catalog(upstream):
    starters_file = ROOT / "app/src/main/java/com/gymnote/app/data/Catalog.kt"
    starters = {}
    for line in starters_file.read_text(encoding="utf-8").splitlines():
        fields = line.split("|")
        if len(fields) == 7:
            starters["gymnote-" + fields[0]] = fields
    by_id = {"exercises-dataset:" + row["id"]: row for row in upstream}
    categories = {
    "등": "back",
    "가슴": "chest",
    "하체": "upper legs",
    "삼두": "upper arms",
    "어깨": "shoulders",
    "복근": "waist",
    "가슴·삼두": "chest",
    "둔근": "upper legs"
}
    equipment = {
    "맨몸": "body weight",
    "덤벨": "dumbbell",
    "머신": "leverage machine",
    "보조 머신": "assisted",
    "바벨": "barbell",
    "밴드": "band",
    "스미스머신": "smith machine",
    "EZ바": "ez barbell",
    "케이블": "cable"
}
    muscles = {
    "광배근": "lats",
    "이두": "biceps",
    "전완": "forearms",
    "능형근": "rhomboids",
    "대흉근": "pectorals",
    "삼두": "triceps",
    "전면 삼각근": "anterior deltoids",
    "측면 삼각근": "lateral deltoids",
    "둔근": "glutes",
    "대퇴사두": "quads",
    "햄스트링": "hamstrings",
    "내전근": "adductors",
    "대원근": "teres major",
    "후면 삼각근": "posterior deltoids",
    "승모근": "traps",
    "복직근": "rectus abdominis",
    "복사근": "obliques",
    "복횡근": "transverse abdominis",
    "고관절 굴곡근": "hip flexors",
    "대둔근": "gluteus maximus",
    "대흉근 하부": "lower pectorals",
    "척추기립근": "spinal erectors",
    "어깨": "shoulders"
}
    source = starters_file.with_name("ReviewedCatalog.kt")
    result = []
    for line in source.read_text(encoding="utf-8").splitlines():
        if not line.startswith(("gymnote-", "exercises-dataset:")):
            continue
        exercise_id, name, english, category, gear, primary, secondary, mode, aliases, ko, en = line.split("|")
        slug = exercise_id.removeprefix("gymnote-")
        original = by_id[exercise_id] if exercise_id.startswith("exercises-dataset:") else None
        starter = starters.get(exercise_id)
        original_name = original["nameKo"] if original else starter[1] if starter else ""
        original_aliases = original["aliases"] if original else starter[6] if starter else ""
        name_en = original["nameEn"] if original else starter[2] if starter else english
        names = list(dict.fromkeys(part for part in [original_aliases, original_name, english, *aliases.split("; ")]
                                   if part and part != name))
        primary_en = ", ".join(muscles[item] for item in primary.split(","))
        secondary_ko = secondary.split(",")
        result.append({
            "id": original["id"] if original else slug,
            "registeredId": exercise_id,
            "sourceId": exercise_id if original else ("gymnote:" if starter else "gymnote-reviewed:") + slug,
            "nameEn": name_en,
            "nameKo": name,
            "aliases": "; ".join(names),
            "category": categories[category],
            "categoryKo": category,
            "bodyPart": categories[category],
            "equipment": equipment[gear],
            "equipmentKo": gear,
            "target": primary_en,
            "targetKo": primary,
            "muscleGroup": primary_en,
            "secondaryMuscles": [muscles[item] for item in secondary_ko],
            "secondaryMusclesKo": secondary_ko,
            "weightMode": mode,
            "instructionsEn": en.replace(" / ", "\n"),
            "instructionsKo": ko.replace(" / ", "\n"),
        })
    if len(result) != 20 or len({row["registeredId"] for row in result}) != len(result):
        raise ValueError("Expected 20 distinct reviewed catalogue rows")
    return result


def catalogue_bytes(rows):
    return ("[\n" + ",\n".join(json.dumps(row, ensure_ascii=False, separators=(",", ":")) for row in rows) + "\n]\n").encode()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="A cached copy of the pinned data/exercises.json")
    parser.add_argument("--license", type=Path, help="A cached copy of the pinned LICENSE")
    parser.add_argument("--check", action="store_true", help="Verify the committed assets against the source")
    parser.add_argument("--audit-local", action="store_true", help="Validate installed IDs and muscle focus without downloading")
    parser.add_argument("--inspect", help="List source metadata for matching English titles during local audit")
    args = parser.parse_args()
    if args.audit_local:
        audit_local(args.inspect)
        return
    raw = source_bytes(args.source, "data/exercises.json", SOURCE_SHA256)
    license_text = source_bytes(args.license, "LICENSE", LICENSE_SHA256)
    records = convert(json.loads(raw))
    muscle_focus(records)
    outputs = {
        ASSETS / "catalog/exercises.json": (
            "[\n" + ",\n".join(
                json.dumps(row, ensure_ascii=False, separators=(",", ":")) for row in records
            ) + "\n]\n"
        ).encode(),
        ASSETS / "catalog/reviewed-exercises.json": catalogue_bytes(reviewed_catalog(records)),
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
