"""Disposable Windows MySQL rehearsal. Never connects to an existing instance."""
from pathlib import Path
import os
import re
import shutil
import subprocess as sp
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET

from review_cycle import Plan

ROOT = Path(__file__).resolve().parents[2] / "backend/src/main/resources"
TABLES = ("sys_family_info", "sys_role", "sys_user", "sys_user_role", "sys_store_case",
          "family_task", "family_plan", "content_blog", "content_photo_album",
          "family_chat_message")


def ddl():
    schema = (ROOT / "schema.sql").read_text(encoding="utf-8-sig")
    parts = []
    for table in (*TABLES, "sys_parameter"):
        pattern = r"CREATE TABLE \x60" + table + r"\x60 \(.*?ENGINE=InnoDB[^;]*;"
        statement = re.search(pattern, schema, re.S)[0]
        # Column comments in the actual schema contain semicolons.
        statement = re.sub(r" COMMENT(?:=| )'(?:''|[^'])*'", "", statement)
        if ";" in statement[:-1] or "/*!" in statement:
            raise ValueError(table)
        parts.append(statement)
    return "\n".join(parts)


SEED = """
INSERT INTO sys_family_info(id,name,owner_id,is_demo,is_public,is_default)
VALUES(71,'晴窗小家',711,0,0,0),(72,'隔离样本',721,0,0,0);
INSERT INTO sys_role(id,role_code,role_name,status)
VALUES(1,'OWNER','家长','ENABLED'),(2,'MEMBER','成员','ENABLED');
INSERT INTO sys_user(id,username,nickname,password,family_id,default_family_id,is_fake,status)
VALUES(711,'sample-a','小禾','',71,71,1,'ACTIVE'),(712,'sample-b','小满','',71,71,1,'ACTIVE'),
(721,'control','对照成员','',72,72,1,'ACTIVE');
INSERT INTO sys_user_role(user_id,role_id,family_id) VALUES(711,1,71),(712,2,71),(721,1,72);
INSERT INTO family_plan(family_id,title,target_date,created_by)
VALUES(71,'周末公园野餐',CURRENT_DATE+INTERVAL 2 DAY,711),(72,'对照计划',CURRENT_DATE,721);
INSERT INTO family_task(family_id,title,created_by,assignee_id)
VALUES(71,'准备野餐垫',711,712),(72,'对照任务',721,721);
INSERT INTO content_photo_album(id,name,family_id,created_by,visibility)
VALUES(701,'窗台花园',71,711,'FAMILY'),(702,'对照相册',72,721,'FAMILY');
INSERT INTO content_blog(title,content,author_id,family_id,visibility)
VALUES('薄荷发芽了','今天看见两片新叶。',712,71,'FAMILY'),('对照文章','隔离样本',721,72,'FAMILY');
INSERT INTO family_chat_message(family_id,sender_id,content)
VALUES(71,711,'周末一起去公园吗？'),(71,712,'我来准备野餐垫。'),(72,721,'隔离样本');
"""


def mapper(name, **args):
    node = ET.parse(ROOT / "mapper/StoreCaseMapper.xml").find(f"select[@id='{name}']")
    if node is None or len(node):
        raise ValueError("Recheck mapper " + name)
    sql = node.text
    for key, value in args.items():
        sql = sql.replace("#{" + key + "}", str(int(value)))
    if "{" in sql or ";" in sql:
        raise ValueError(name)
    return sql


def rehearsal(query):
    def run(sql):
        result = query("USE synthetic;\n" + sql + ";\n")
        if result.returncode:
            raise RuntimeError(result.stderr.decode(errors="replace")[:200])
        return result.stdout.decode().splitlines()

    query("CREATE DATABASE synthetic CHARACTER SET utf8mb4;").check_returncode()
    run(ddl() + SEED)
    members = mapper("members", f=71)
    hidden = mapper("hiddenSenders", actor=711)

    def verify():
        if run("SELECT id FROM (" + members + ") m ORDER BY id") != ["711", "712"]:
            raise ValueError("unexpected membership")
        if run("SELECT COUNT(*) FROM sys_user_role r JOIN sys_user u ON u.id=r.user_id "
               "WHERE r.family_id IS NULL OR r.family_id<>u.family_id OR u.is_fake<>1") != ["0"]:
            raise ValueError("unexpected role or account")
        for table in TABLES[5:]:
            if run(f"SELECT COUNT(*) FROM {table} t JOIN sys_user_role r ON r.family_id=t.family_id "
                   "WHERE r.user_id=711 AND t.family_id=72") != ["0"]:
                raise ValueError(table)

    verify()
    run("INSERT INTO sys_user_role(user_id,role_id,family_id) VALUES(721,2,71)")
    try:
        verify()
    except ValueError as exc:
        if str(exc) != "unexpected membership":
            raise
    else:
        raise RuntimeError("Cross-family contamination missed")
    run("DELETE FROM sys_user_role WHERE user_id=721 AND family_id=71")
    verify()
    visible = "SELECT COUNT(*) FROM family_chat_message WHERE family_id=71 AND sender_id NOT IN (" + hidden + ")"
    counts = [run(visible)]
    run("INSERT INTO sys_store_case(kind,family_id,actor_id,subject_id,state,note) "
        "VALUES('ROOM_HIDE',0,711,712,'ACTIVE','')")
    counts.append(run(visible))
    run("UPDATE sys_store_case SET state='REVOKED' WHERE actor_id=711 AND subject_id=712")
    counts.append(run(visible))
    if counts != [["2"], ["1"], ["2"]]:
        raise RuntimeError("Unexpected history")
    check_review_cycle(run)
    print("PASS: synthetic households, membership contamination, room history 2/1/2, review lifecycle")


def check_review_cycle(run):
    # Extra member for the deletion flow. All database users remain synthetic and cannot log in.
    run("""INSERT INTO sys_user(id,username,nickname,password,family_id,default_family_id,is_fake,status)
           VALUES(713,'sample-d','注销样本','',71,71,1,'ACTIVE');
           INSERT INTO sys_user_role(user_id,role_id,family_id) VALUES(713,2,71)""")
    plan = Plan("PREPARED", str(uuid.uuid4()), "review.example.invalid", "71", "711", "712", "713")
    for actor, role in [(plan.owner, 'OWNER'), (plan.peer, 'MEMBER'), (plan.disposable, 'MEMBER')]:
        families = mapper("families", u=actor)
        if run("SELECT id,role FROM (" + families + ") m") != [plan.family + "\t" + role]:
            raise RuntimeError("Review roster mismatch")
        if run(mapper("ops", u=actor)) != ["0"]:
            raise RuntimeError("Reviewer with elevated rights")
    run("INSERT INTO sys_parameter(name,value) VALUES('review.cycle','" + plan.cycle + "')")

    def matches(roster):
        return roster.state == "ACTIVE" and run(
            "SELECT value FROM sys_parameter WHERE name='review.cycle'") == [roster.cycle]

    active = plan.change("activate")
    paused = active.change("pause")
    resumed = paused.change("resume")
    if matches(plan) or not matches(active) or matches(paused) or matches(resumed):
        raise RuntimeError("Unexpected cycle admission")
    run("UPDATE sys_parameter SET value='" + resumed.cycle + "' WHERE name='review.cycle'")
    if matches(active) or not matches(resumed) or matches(resumed.change("retire")):
        raise RuntimeError("Stale cycle accepted")

def main():
    if not hasattr(sp, "CREATE_NO_WINDOW") or not shutil.which("mysqld.exe"):
        raise SystemExit("Windows MySQL required")
    base = Path(shutil.which("mysqld.exe")).parent
    with tempfile.TemporaryDirectory(prefix="ihomy-local-review-") as tmp:
        name = "ihomy" + uuid.uuid4().hex
        # Avoid inheriting connection defaults or login paths from the workstation.
        env = {k: os.environ[k] for k in ("SystemRoot", "TEMP", "TMP", "PATH") if k in os.environ}
        env.update(APPDATA=tmp, USERPROFILE=tmp, MYSQL_TEST_LOGIN_FILE=tmp + "/absent.cnf")
        opts = [str(base / "mysqld.exe"), "--no-defaults", "--basedir=" + str(base.parent),
                "--datadir=" + tmp, "--skip-networking", "--mysqlx=OFF",
                "--innodb-buffer-pool-size=32M", "--log-error=" + tmp + "/local.err"]
        args = [str(base / "mysql.exe"), "--no-defaults", "--protocol=MEMORY",
                "--shared-memory-base-name=" + name, "-uroot", "--default-character-set=utf8mb4", "-BN"]

        def query(sql):
            return sp.run(args, input=sql.encode(), capture_output=True, timeout=30, env=env)

        sp.run(opts + ["--initialize-insecure"], capture_output=True, check=True, env=env, timeout=240)
        proc = sp.Popen(opts + ["--no-monitor", "--shared-memory", "--shared-memory-base-name=" + name], env=env,
                        stdout=sp.DEVNULL, stderr=sp.DEVNULL, creationflags=sp.CREATE_NO_WINDOW)
        try:
            for _ in range(60):
                if proc.poll() is not None:
                    raise RuntimeError("Temporary instance exited")
                result = query("SELECT 1;")
                if result.returncode == 0:
                    break
                if b"unknown option" in result.stderr:
                    raise RuntimeError("Check local MySQL client version")
                time.sleep(.5)
            else:
                raise RuntimeError("Shared memory unavailable")
            rehearsal(query)
        finally:
            if proc.poll() is None:
                try:
                    query("SHUTDOWN;")
                    proc.wait(timeout=45)
                finally:
                    if proc.poll() is None:
                        proc.terminate()
                        proc.wait(timeout=30)


if __name__ == "__main__":
    main()
