#!/usr/bin/env python3
"""Validate the version declared by a GYMNOTE release ref."""
import argparse
import json
from pathlib import Path
import re
import subprocess

TAG = re.compile(r"v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)(?:-rc\.[1-9][0-9]*)?")
BUILD_FILE = "app/build.gradle.kts"
PACKAGE = "com.gymnote.app"


def version(text):
    package = re.search(r'^\s*applicationId\s*=\s*"([^"]+)"\s*$', text, re.M)
    name = re.search(r'^\s*versionName\s*=\s*"([^"]+)"\s*$', text, re.M)
    code = re.search(r"^\s*versionCode\s*=\s*([1-9][0-9]*)\s*$", text, re.M)
    if not package or package[1] != PACKAGE or not name or not code:
        raise ValueError("Expected com.gymnote.app and a literal versionName/versionCode")
    return name[1], int(code[1])


def check(tag, declared, history):
    if not TAG.fullmatch(tag) or tag != f"v{declared[0]}":
        raise ValueError("The tag must match the Gradle versionName")
    if tag in history:
        raise ValueError("The tag already exists")
    previous = max(history, key=history.get, default="")
    if previous and declared[1] <= history[previous]:
        raise ValueError("versionCode must increase across signed releases")
    return previous


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    parser.add_argument("--version-file", default=BUILD_FILE)
    args = parser.parse_args()
    declared = version(Path(args.version_file).read_text(encoding="utf-8"))
    history = {tag: version(git("show", f"{tag}:{BUILD_FILE}"))[1]
               for tag in git("tag", "--list", "v*").splitlines() if TAG.fullmatch(tag)}
    previous = check(args.tag, declared, history)
    if not Path(f"release-notes/{args.tag}.md").is_file():
        raise SystemExit("Add Korean release notes for the requested tag")
    print(json.dumps({"applicationId": PACKAGE, "versionName": declared[0],
                      "versionCode": declared[1], "previousTag": previous}))


if __name__ == "__main__":
    main()
