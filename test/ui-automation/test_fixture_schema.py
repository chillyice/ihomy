"""Check the real generated SQL without needing a running MySQL service."""
import os
from pathlib import Path
import re
import sqlite3
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]


class FixtureSchemaTests(unittest.TestCase):
    def test_exact_core_table_set_and_independent_garden_schema(self):
        schema = (ROOT / "backend/src/main/resources/schema.sql").read_text(encoding="utf-8-sig")
        names = re.findall(r"(?im)^\s*CREATE\s+TABLE(?:\s+IF\s+NOT\s+EXISTS)?\s+`(\w+)`", schema)
        self.assertIn("sys_ai_turn", names)
        self.assertIn("family_item", names)
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(
                [sys.executable, str(ROOT / "test/automation/fixtures/prepare.py"),
                 "--output", output, "--core-only"],
                env={**os.environ, "IHOMY_AUTOMATION_PASSWORD_HASH": "$2b$10$" + "x" * 53},
                check=True,
            )
            sql = (Path(output) / "verify.sql").read_text(encoding="utf-8")
        self.assertNotIn("table_schema='games'", sql)
        guards = [line for line in sql.splitlines() if "table_schema='ihomy'" in line]
        self.assertEqual(len(guards), 1)
        db = sqlite3.connect(":memory:")
        self.addCleanup(db.close)
        db.executescript("""
            ATTACH DATABASE ':memory:' AS information_schema;
            CREATE TABLE information_schema.tables(table_schema TEXT, table_name TEXT, table_type TEXT);
            CREATE TEMP TABLE fixture_guard(ok INTEGER NOT NULL CHECK (ok=1));
            INSERT INTO information_schema.tables VALUES ('games','garden_world','BASE TABLE'),
                                                       ('ihomy','summary','VIEW');
        """)
        db.executemany("INSERT INTO information_schema.tables VALUES ('ihomy',?,'BASE TABLE')",
                       [(name,) for name in names])
        db.execute(guards[0])
        for mutation in (
            "DELETE FROM information_schema.tables WHERE table_name='sys_ai_turn'",
            "UPDATE information_schema.tables SET table_name='unexpected' WHERE table_name='sys_ai_turn'",
            "INSERT INTO information_schema.tables VALUES ('ihomy','unexpected','BASE TABLE')",
        ):
            with self.subTest(mutation=mutation):
                db.execute("SAVEPOINT change")
                db.execute(mutation)
                with self.assertRaises(sqlite3.IntegrityError):
                    db.execute(guards[0])
                db.execute("ROLLBACK TO change")
                db.execute("RELEASE change")
