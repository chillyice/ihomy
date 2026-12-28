import sqlite3
import unittest
from pathlib import Path

from check import conflicts


class RestoreTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        for side in ("candidate", "reference"):
            self.db.execute(f"ATTACH DATABASE ':memory:' AS recovery_{side}")
            for table in (
                "sys_user(id,status,deleted)",
                "sys_user_role(user_id,role_id,family_id)",
                "sys_store_case(kind,state,family_id,actor_id,subject_id,object_id,note)",
                "sys_user_pref(user_id,pref_key,pref_value)",
                "family_health_share(id,owner_user_id,family_id,expire_at,include_sensitive,snapshot)",
                "content_photo(id,author_id,album_id,deleted,family_id,visibility)",
            ):
                self.db.execute(f"CREATE TABLE recovery_{side}.{table}")
            self.db.execute(f"INSERT INTO recovery_{side}.sys_user VALUES(1,'ACTIVE',0)")

    def report(self):
        query = Path(__file__).with_name("check.sql").read_text(encoding="utf-8")
        return [f"{key}\t{count}" for key, count in self.db.execute(query)]

    def test_incomplete(self):
        rows = self.report()
        self.assertEqual(conflicts(rows), {})
        for invalid in [rows[:-1], rows + rows[:1], ["account\t-1"] + rows[1:]]:
            with self.assertRaises(ValueError):
                conflicts(invalid)
        self.db.execute("DELETE FROM recovery_reference.sys_user")
        self.assertEqual(conflicts(self.report()), {"account": 1, "empty_reference": 1})

    def test_revoked(self):
        self.db.executescript("""
            INSERT INTO recovery_candidate.sys_user VALUES(2,'ACTIVE',0);
            INSERT INTO recovery_candidate.sys_user_role VALUES(1,1,20);
            INSERT INTO recovery_reference.sys_user_role VALUES(1,1,10);
            INSERT INTO recovery_candidate.sys_store_case VALUES('GUARDIAN','APPROVED',20,1,2,0,'v1');
            INSERT INTO recovery_candidate.sys_user_pref VALUES(1,'health.consent','yes');
            INSERT INTO recovery_candidate.content_photo VALUES(3,1,NULL,0,20,'PUBLIC');
            INSERT INTO recovery_reference.content_photo VALUES(3,1,NULL,0,20,'PRIVATE');
            INSERT INTO recovery_candidate.family_health_share VALUES(1,1,20,1,1,'snapshot');
            INSERT INTO recovery_reference.sys_store_case(kind,state) VALUES('DELETION','RETRY');
            INSERT INTO recovery_candidate.sys_store_case(kind,state) VALUES('PURGE','PENDING');
        """)
        self.assertEqual(conflicts(self.report()), dict.fromkeys([
            "account", "membership", "consent_or_guardian", "health_consent",
            "photo", "health_share", "pending_cleanup", "stale_cleanup"], 1))


if __name__ == "__main__":
    unittest.main()
