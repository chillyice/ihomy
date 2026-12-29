"""Prepare repeatable SQL and media for the dedicated Compose database."""
import argparse
import os
from pathlib import Path
import re
from media import prepare_media
from scenarios import add_scenarios

parser = argparse.ArgumentParser()
parser.add_argument("--output", required=True, type=Path)
parser.add_argument("--core-only", action="store_true", help="Check ihomy without the separately managed garden schema")
args = parser.parse_args()
out = args.output
password = os.environ["IHOMY_AUTOMATION_PASSWORD_HASH"]
if not re.fullmatch(r"\$2[aby]\$\d\d\$[./A-Za-z0-9]{53}", password):
    raise ValueError("Expected bcrypt password hash")
root = Path(__file__).resolve().parents[3]
sizes = prepare_media(root, out / "uploads")
guard = """CREATE TEMPORARY TABLE fixture_guard (ok INT NOT NULL CHECK (ok=1));
INSERT INTO fixture_guard SELECT COUNT(*) FROM sys_parameter WHERE name='automation.instance' AND value='isolated-v1';
"""
sql = [guard, "START TRANSACTION;"]
checks = [guard]


def insert(table, columns, values):
    sql.append(f"INSERT INTO {table} ({columns}) VALUES ({values}) ON DUPLICATE KEY UPDATE id={table}.id;")
    row_id = int(values.split(',', 1)[0])
    checks.append(f"INSERT INTO fixture_guard SELECT COUNT(*) FROM {table} WHERE id={row_id};")


for i, owner in enumerate([73001, 73006, 73007], 73001):
    insert("sys_family_info", "id,name,owner_id", f"{i},'QA Family {i}',{owner}")
roles = [
    ("owner", "OWNER", 73001), ("member", "MEMBER", 73001), ("child", "CHILD", 73001),
    ("guest", "GUEST", 73001), ("ops", "OPS", "NULL"), ("peer", "OWNER", 73002),
    ("outsider", "OWNER", 73003), ("multi", "MEMBER", 73001), ("applicant", None, "NULL"),
]
for uid, (key, role, family) in enumerate(roles, 73001):
    insert("sys_user", "id,username,nickname,email,password,family_id,status,must_change_password",
           f"{uid},'qa-{key}','QA {key}','qa-{key}@automation.invalid','{password}',{family},'ACTIVE',0")
    if role:
        sql.append(f"INSERT INTO sys_user_role(user_id,role_id,family_id) SELECT {uid},id,{family} "
                   f"FROM sys_role WHERE role_code='{role}' AND NOT EXISTS (SELECT 1 FROM sys_user_role "
                   f"WHERE user_id={uid} AND family_id <=> {family});")
insert('sys_family_info', 'id,name', "73004,'QA OPS'")
sql.append("UPDATE sys_user SET family_id=73004 WHERE id=73005 AND email='qa-ops@automation.invalid' AND family_id IS NULL;")
sql.append("INSERT INTO sys_user_role(user_id,role_id,family_id) SELECT 73005,id,73004 FROM sys_role "
           "WHERE role_code='OPS' AND NOT EXISTS (SELECT 1 FROM sys_user_role WHERE user_id=73005 AND family_id=73004);")
sql.append("INSERT INTO sys_user_role(user_id,role_id,family_id) SELECT 73008,id,73002 FROM sys_role "
           "WHERE role_code='GUEST' AND NOT EXISTS (SELECT 1 FROM sys_user_role WHERE user_id=73008 AND family_id=73002);")
# 只为带有 isolated-v1 标记的虚构家庭准备监护关系。协议确认仍通过 HTTP 用例完成。
service_source = Path(__file__).resolve().parents[3] / "backend/src/main/java/com/ihomy/service/StoreService.java"
policy_match = re.search(r'public static final String VERSION\s*=\s*"([0-9.-]+)"', service_source.read_text("utf-8"))
if not policy_match:
    raise RuntimeError("Missing family safety version")
for kind, actor, subject, state in [
    ("VERIFIED", 73001, 0, "ADULT"), ("CONSENT", 73003, 0, "ACTIVE"), ("GUARDIAN", 73001, 73003, "APPROVED")
]:
    sql.append("INSERT INTO sys_store_case(kind,family_id,actor_id,subject_id,state,note) "
               f"SELECT '{kind}',73001,{actor},{subject},'{state}','{policy_match[1]}' FROM sys_user "
               "WHERE id=73001 AND email='qa-owner@automation.invalid' "
               "AND EXISTS(SELECT 1 FROM sys_user WHERE id=73003 AND email='qa-child@automation.invalid') "
               f"ON DUPLICATE KEY UPDATE sys_store_case.state='{state}',sys_store_case.note='{policy_match[1]}';")
    checks.append("INSERT INTO fixture_guard SELECT COUNT(*) FROM sys_store_case "
                  f"WHERE kind='{kind}' AND family_id=73001 AND actor_id={actor} AND subject_id={subject} "
                  f"AND state='{state}' AND note='{policy_match[1]}';")

insert("family_circle", "id,name,owner_family_id,created_by", "73001,'QA Circle',73001,73001")
for family in (73001, 73002):
    insert("family_circle_member", "id,circle_id,family_id", f"{family},73001,{family}")
for i, visibility in enumerate(["PUBLIC", "CIRCLE", "FAMILY", "PRIVATE"], 73001):
    images = """'["/files/automation/private.png","/files/automation/circle.png","/files/automation/family.png","/files/automation/public.png"]'""" if visibility == "PRIVATE" else "NULL"
    insert("content_diary", "id,content,author_id,family_id,visibility,images",
           f"{i},'QA {visibility}',73001,73001,'{visibility}',{images}")
insert("content_audience", "id,content_type,content_id,owner_family_id,target_id,source_circle_id",
       "73001,'diary',73002,73001,73002,73001")
insert("content_video", "id,title,video_url,uploader_id,family_id,visibility",
       "73001,'QA Film','/files/automation/clip.mp4',73001,73001,'FAMILY'")
insert("content_book", "id,title,file_url,file_format,uploader_id,family_id,visibility",
       "73001,'QA Guide','/files/automation/guide.epub','EPUB',73001,73001,'FAMILY'")
insert("content_music", "id,title,url,added_by,family_id",
       "73001,'QA Tone','/files/automation/tone.mp3',73001,73001")
add_scenarios(insert, sizes)
# The ledger defaults to this month and health reports default to the past 30 days.
# Move only expired QA samples back into their respective default windows.
sql.extend([
    "UPDATE family_book_record SET record_date=CURDATE() WHERE family_id=73001 AND id BETWEEN 73001 AND 73003 "
    "AND record_date < DATE_FORMAT(CURDATE(),'%Y-%m-01');",
    "UPDATE family_health_sample SET start_time=CURDATE() WHERE family_id=73001 AND source_app='qa.fixture' "
    "AND id BETWEEN 73001 AND 73004 AND start_time < CURDATE()-INTERVAL 6 DAY;",
    "UPDATE family_health_workout SET start_time=NOW()-INTERVAL 1 HOUR,end_time=NOW()-INTERVAL 30 MINUTE "
    "WHERE family_id=73001 AND id=73001 AND source_app='qa.fixture' AND start_time < CURDATE()-INTERVAL 6 DAY;",
    "UPDATE family_health_sleep_stage s JOIN family_health_sleep h ON h.id=s.sleep_id "
    "SET s.start_time=DATE_ADD(s.start_time,INTERVAL DATEDIFF(CURDATE(),h.sleep_date) DAY),"
    "s.end_time=DATE_ADD(s.end_time,INTERVAL DATEDIFF(CURDATE(),h.sleep_date) DAY) "
    "WHERE h.family_id=73001 AND h.id=73001 AND h.source_app='qa.fixture' AND h.sleep_date < CURDATE()-INTERVAL 6 DAY;",
    "UPDATE family_health_sleep SET sleep_date=CURDATE(),start_time=CURDATE()-INTERVAL 8 HOUR,end_time=CURDATE() "
    "WHERE family_id=73001 AND id=73001 AND source_app='qa.fixture' AND sleep_date < CURDATE()-INTERVAL 6 DAY;",
    "UPDATE family_invitation_code SET expires_at=CURDATE()+INTERVAL 90 DAY WHERE family_id=73001 AND id=73001 "
    "AND code='QA73001MEMBER' AND status='UNUSED' AND expires_at <= NOW();",
])
sql.append("""UPDATE family_room SET geometry='[{"x":0,"y":0},{"x":420,"y":0},{"x":420,"y":310},{"x":0,"y":310}]'
           WHERE id=73001 AND family_id=73001 AND geometry IS NULL;""")
sql.append('UPDATE family_furniture SET x=30,y=30,w=60,h=70 WHERE id=73001 AND family_id=73001 AND x IS NULL;')
# The weather service checks for an enabled provider before reading the cache.
# This marker has no signing material. The isolated Redis supplies both responses.
insert('sys_weather_credential', 'id,env,name,provider,api_host,project_id,key_id,private_key,status',
       "73001,'test','QA offline','QWEATHER','offline.invalid','qa','qa','offline-fixture',1")
sql.append("INSERT INTO sys_parameter(name,value) SELECT CONCAT('weather:alert-push:',id),'false' "
           "FROM sys_family_info WHERE deleted=0 ON DUPLICATE KEY UPDATE name=sys_parameter.name;")
snippet = '{"expansions":[{"trigger":"qahello","replace":"Hello QA","enabled":true}]}'
insert('sys_kada_snippet', 'id,name,author,content_json,content_sha256',
       f"73001,'QA Hello','QA','{snippet}',SHA2('{snippet}',256)")
sql.append(f"UPDATE sys_kada_snippet SET content_json='{snippet}',content_sha256=SHA2('{snippet}',256) "
           "WHERE id=73001 AND name='QA Hello' AND status='PENDING' AND content_json LIKE '%replacement%';")
sql.append("UPDATE game_info SET file_url='/files/games/qa-nes/demo.nes' WHERE id=73001 AND family_id=73001 "
           "AND file_url='/files/automation/demo.nes';")
sql.append("UPDATE sys_storage_device SET root_path='/opt/ihomy/uploads/qa-mount' WHERE id=73001 AND family_id=73001 "
           "AND root_path='/opt/ihomy/uploads/automation';")
sql.extend(checks[1:])
sql.append("COMMIT;")
(out / "seed.sql").write_text("\n".join(sql), encoding="utf-8")
if not args.core_only:
    checks.append("INSERT INTO fixture_guard SELECT COUNT(*)=11 FROM information_schema.tables "
                  "WHERE table_schema='games' AND table_name LIKE 'garden_%';")
# Use the same schema the disposable instance imports. The count alone cannot detect
# a missing table replaced by an unrelated one.
schema = (root / "backend/src/main/resources/schema.sql").read_text(encoding="utf-8-sig")
definitions = re.findall(r"^[ \t]*CREATE[ \t]+TABLE\b[^\r\n]*", schema, re.I | re.M)
names = []
for definition in definitions:
    match = re.match(r"CREATE\s+TABLE(?:\s+IF\s+NOT\s+EXISTS)?\s+`([a-z][a-z0-9_]*)`\s*\(", definition.strip(), re.I)
    if not match:
        raise ValueError("Unrecognized table definition in schema.sql")
    names.append(match.group(1))
if not names or len(set(names)) != len(names):
    raise ValueError("Expected distinct table names in schema.sql")
expected = ",".join(f"'{name}'" for name in sorted(names))
checks.append(f"INSERT INTO fixture_guard SELECT COUNT(*)={len(names)} AND "
              f"SUM(table_name IN ({expected}))={len(names)} FROM information_schema.tables "
              "WHERE table_schema='ihomy' AND table_type='BASE TABLE';")
(out / "verify.sql").write_text("\n".join(checks) + """
INSERT INTO fixture_guard SELECT COUNT(*)=9 FROM sys_user WHERE email LIKE 'qa-%@automation.invalid';
INSERT INTO fixture_guard SELECT COUNT(*)=4 FROM content_diary WHERE id BETWEEN 73001 AND 73004 AND family_id=73001;
INSERT INTO fixture_guard SELECT COUNT(*)=1 FROM sys_user_role u JOIN sys_role r ON r.id=u.role_id WHERE u.user_id=73005 AND u.family_id IS NULL AND r.role_code='OPS';
INSERT INTO fixture_guard SELECT COUNT(*)=1 FROM family_apply WHERE id=73001 AND user_id=73009 AND status='PENDING';
SELECT COUNT(*) AS passed_sql_checks FROM fixture_guard;
""", encoding="utf-8")
