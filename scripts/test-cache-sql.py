"""Run after :app:assembleRelease. Only uses a private in-memory SQLite database."""
import re
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[1]
generated = root / "app/build/generated/ksp/release/java/com/njit/timetable/data/local"
db = sqlite3.connect(":memory:")


def source(name):
    return (generated / name).read_text(encoding="utf-8")


schema = source("AppDatabase_Impl.java")
cache = source("dao/CacheDao_Impl.java")
courses = source("dao/CourseDao_Impl.java")
for sql in re.findall(r'db.execSQL\("(CREATE TABLE [^"]+)"', schema):
    db.execute(sql)

put = re.search(r'return "(INSERT OR REPLACE INTO `academic_records[^"]+)"', cache)[1]
insert = re.search(r'return "(INSERT OR REPLACE INTO `courses[^"]+)"', courses)[1]
cleanup = (root / "app/src/main/java/com/njit/timetable/data/local/dao/CacheDao.kt").read_text(encoding="utf-8")
purge = re.search(r'@Query\("""(.*?)"""\)\s+suspend fun purgeRooms', cleanup, re.S)[1]
now = 200000000
for owner in (1, 2):
    for i in range(1000):
        db.execute(put, (owner, "room", str(i), "[]", now))
        db.execute(put, (owner, "exam", "2025-1", str(i), now))
    db.execute(put, (owner, "room", "0", "new", now))
    db.execute(put, (owner, "pending", "keep", "[]", 1))
    db.execute(put, (owner, "sync", "latest", "{}", 1))
db.execute(put, (1, "room", "expired", "[]", now - 86400000))
for _ in range(2):
    db.execute(purge, dict(userId=1, cutoff=now - 86400000, maxCount=32))
rooms = dict(db.execute("SELECT selection, content FROM academic_records WHERE kind='room' AND userId=1"))
assert len(rooms) == 32 and rooms["0"] == "new" and "expired" not in rooms
assert db.execute("SELECT COUNT(*) FROM academic_records WHERE kind='room' AND userId=2").fetchone()[0] == 1000
assert list(db.execute("SELECT content FROM academic_records WHERE kind='exam'")) == [("999",)] * 2
assert db.execute("SELECT COUNT(*) FROM academic_records WHERE kind IN ('pending','sync')").fetchone()[0] == 4
db.execute(purge, dict(userId=1, cutoff=now, maxCount=32))
assert db.execute("SELECT COUNT(*) FROM academic_records WHERE userId=1 AND kind='room'").fetchone()[0] == 0


def add(owner, kind, name):
    db.execute(insert, (0, owner, name, "", "", 1, 1, 2, "1", "ALL", 0, kind, "OTHER", None, 1, 0, 0))


def replace(kind, value):
    delete = re.search(r'"(DELETE FROM courses WHERE userId=\? AND termId=\? AND source=\? AND previous=\?)"', courses)[1]
    mark = re.search(r'"(UPDATE courses SET previous=\? WHERE userId=\? AND termId=\? AND source=\?)"', courses)[1]
    with db:
        db.execute(delete, (1,1,kind,1))
        db.execute(mark,(1,1,1,kind))
        add(1, kind, value)


def snapshot():
    return {(owner, kind): (key, name) for key, owner, kind, name in db.execute("SELECT id,userId,source,name FROM courses WHERE previous=0")}


for owner in (1, 2):
    for kind in ("MANUAL", "IMPORT", "OULU_IMPORT", "ZHENG_FANG"):
        add(owner, kind, "initial")
db.commit()
before = snapshot()
for source_type in ("ZHENG_FANG", "OULU_IMPORT"):
    for i in range(100):
        replace(source_type, str(i))
    after = snapshot()
    assert db.execute("SELECT COUNT(*) FROM courses WHERE previous=0").fetchone()[0] == 8
    for key in before:
        if key != (1, source_type):
            assert after[key] == before[key]
    assert after[1, source_type][1] == "99"
    before = after
db.execute("CREATE TRIGGER reject BEFORE INSERT ON courses WHEN NEW.name='fail' BEGIN SELECT RAISE(ABORT, 'fixture'); END")
for kind in ("ZHENG_FANG", "OULU_IMPORT"):
    try:
        replace(kind, "fail")
        raise AssertionError("expected rollback")
    except sqlite3.IntegrityError:
        assert snapshot() == before
assert db.execute("SELECT COUNT(*) FROM courses WHERE previous=1").fetchone()[0]==2
db.close()
print("OK: 2 accounts, 2000 room keys, exam replacement, expiry, 200 source replacements and rollback")
