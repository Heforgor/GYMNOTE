"""Install v0.1 and the current build in place on a disposable Android test emulator."""

import json
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile


APP_ID = "com.heforgor.gymnote"


def run(*args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def fixture(database: Path, schema_path: Path):
    schema = json.loads(schema_path.read_text(encoding="utf-8"))["database"]
    with sqlite3.connect(database) as db:
        db.execute("PRAGMA foreign_keys = ON")
        db.execute(f"PRAGMA user_version = {int(schema['version'])}")
        for entity in schema["entities"]:
            table = entity["tableName"]
            db.execute(entity["createSql"].replace("${TABLE_NAME}", table))
            for index in entity.get("indices", []):
                db.execute(index["createSql"].replace("${TABLE_NAME}", table))
        for query in schema["setupQueries"]:
            db.execute(query)
        db.execute("INSERT INTO Setting VALUES (?, ?)", ("theme", "light"))
        db.execute(
            """INSERT INTO Workout
               (id, title, status, date, zoneId, revision, elapsedMs, memo, createdAt, updatedAt, resumeRest)
               VALUES (?, ?, 'FINISHED', '2026-12-03', 'Asia/Seoul', 1, 60000, '', 1, 1, 0)""",
            ("upgrade-fixture", "업데이트 테스트"),
        )


def main():
    old_apk, new_apk, old_schema = map(Path, sys.argv[1:])
    emulator = run("adb", "shell", "getprop", "ro.kernel.qemu", capture_output=True).stdout.strip()
    if emulator != b"1":
        raise RuntimeError("This test requires a disposable Android emulator.")
    with tempfile.TemporaryDirectory(prefix="gymnote-upgrade-") as directory:
        temp = Path(directory)
        seed = temp / "seed.db"
        fixture(seed, old_schema)
        run("adb", "install", str(old_apk))
        remote = "/data/local/tmp/gymnote-upgrade-seed.db"
        run("adb", "push", str(seed), remote)
        try:
            run("adb", "shell", "-T", f"run-as {APP_ID} mkdir -p databases files")
            run("adb", "shell", "-T", f"cat {remote} | run-as {APP_ID} sh -c 'cat > databases/gymnote.db'")
            installed = run("adb", "exec-out", "run-as", APP_ID, "cat", "databases/gymnote.db", capture_output=True).stdout
            if installed != seed.read_bytes():
                raise RuntimeError("The v0.1 Room fixture was not copied byte-for-byte.")
            run("adb", "shell", "-T", f"run-as {APP_ID} sh -c 'printf kept-on-upgrade > files/upgrade-fixture'")
        finally:
            run("adb", "shell", "rm", "-f", remote)
        run("adb", "install", "-r", str(new_apk))
        run("adb", "shell", "am", "start", "-W", "-n", APP_ID + "/.MainActivity")
        print("In-place APK install succeeded. On-device Room assertions run next.")


if __name__ == "__main__":
    main()
