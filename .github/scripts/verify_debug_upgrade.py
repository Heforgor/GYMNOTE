"""Install v0.1 and the current build in place on a disposable Android test emulator."""

import json
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import time


APP_ID = "com.gymnote.app"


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
    old_apk, new_apk, old_schema, new_schema = map(Path, sys.argv[1:])
    emulator = run("adb", "shell", "getprop", "ro.kernel.qemu", capture_output=True).stdout.strip()
    if emulator != b"1":
        raise RuntimeError("This test requires a disposable Android emulator.")
    with tempfile.TemporaryDirectory(prefix="gymnote-upgrade-") as directory:
        temp = Path(directory)
        seed = temp / "seed.db"
        fixture(seed, old_schema)
        run("adb", "install", str(old_apk))
        run("adb", "shell", "run-as", APP_ID, "mkdir", "-p", "databases", "files")
        with seed.open("rb") as source:
            run("adb", "exec-in", "run-as", APP_ID, "sh", "-c", "'cat > databases/gymnote.db'", stdin=source)
        run("adb", "exec-in", "run-as", APP_ID, "sh", "-c", "'cat > files/upgrade-fixture'", input=b"kept-on-upgrade")
        run("adb", "install", "-r", str(new_apk))
        run("adb", "shell", "am", "start", "-W", "-n", APP_ID + "/.MainActivity")
        # Room opens on the first data subscription. Wait for the expected schema before checking records.
        expected = json.loads(new_schema.read_text(encoding="utf-8"))["database"]["version"]
        for _ in range(10):
            upgraded = temp / "gymnote.db"
            with upgraded.open("wb") as out:
                run("adb", "exec-out", "run-as", APP_ID, "cat", "databases/gymnote.db", stdout=out)
            wal = temp / "gymnote.db-wal"
            wal_copy = subprocess.run(["adb", "exec-out", "run-as", APP_ID, "cat", "databases/gymnote.db-wal"], capture_output=True)
            if wal_copy.returncode == 0 and wal_copy.stdout[:4] in (b"7\x7f\x06\x82", b"7\x7f\x06\x83"):
                wal.write_bytes(wal_copy.stdout)
            elif wal.exists():
                wal.unlink()
            with sqlite3.connect(upgraded) as db:
                if db.execute("PRAGMA user_version").fetchone()[0] == expected:
                    assert db.execute("SELECT value FROM Setting WHERE key='theme'").fetchone() == ("light",)
                    assert db.execute("SELECT title FROM Workout WHERE id='upgrade-fixture'").fetchone() == ("업데이트 테스트",)
                    break
            time.sleep(1)
        else:
            raise RuntimeError("The upgraded app did not open the expected Room schema.")
        marker = run("adb", "exec-out", "run-as", APP_ID, "cat", "files/upgrade-fixture", capture_output=True).stdout
        assert marker == b"kept-on-upgrade"
        print("Debug APK update preserved the Room record, theme and app-private file.")


if __name__ == "__main__":
    main()
