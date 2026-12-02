# -*- coding: utf-8 -*-
"""Generate the field-level companion docs:

  docs/表结构明细.md  <- backend/src/main/resources/schema.sql (all CREATE TABLE)
  docs/接口明细.md    <- running backend /api/v3/api-docs + docs-gen/endpoints.json

The requirement spec (需求设计说明书 §6/§7) stays the curated source of truth for
capabilities and access rules; these two files carry the machine-accurate detail
(columns, constraints, regex, defaults, permission annotations) and are never
hand-edited.

Usage:
  python scripts/docs-gen/parse_endpoints.py          # refresh endpoints.json (permission column)
  python scripts/docs-gen/build_markdown_detail.py --apidocs C:/tmp/apidocs.json
  # apidocs.json: curl -s http://127.0.0.1:8080/api/v3/api-docs -o apidocs.json
"""
import argparse
import json
import re
from collections import OrderedDict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCHEMA = ROOT / "backend" / "src" / "main" / "resources" / "schema.sql"
ENDPOINTS = Path(__file__).resolve().parent / "endpoints.json"
OUT_DB = ROOT / "docs" / "表结构明细.md"
OUT_API = ROOT / "docs" / "接口明细.md"

PREFIX_ORDER = [
    ("sys_", "系统 / 账号 / 权限 / 配置 / 存储 / 备份"),
    ("report_", "统计与报表"),
    ("family_", "家庭生活(成员 / 日程 / 记账 / 健康 / 物品…)"),
    ("content_", "内容创作(博客 / 日记 / 相册 / 视频 / 图书…)"),
    ("game_", "游戏域(含跨库 games.garden_* 之外的 ihomy 库游戏表)"),
]

TABLE_RE = re.compile(r"^CREATE TABLE `([^`]+)` \((.*?)^\) ENGINE=([^\n]*)", re.S | re.M)
COL_RE = re.compile(r"^\s*`([^`]+)`\s+([A-Za-z]+)(\([^)]*\))?(.*)$")
COMMENT_RE = re.compile(r"COMMENT\s+'((?:[^'\\]|\\.|'')*)'", re.S)


def nl(s=""):
    return s + "\r\n"


def table_comment(engine_tail):
    m = COMMENT_RE.search(engine_tail)
    return m.group(1).replace("''", "'") if m else ""


def parse_default(rest, col_type):
    m = re.search(r"DEFAULT\s+(CURRENT_TIMESTAMP(?:\(\d+\))?|NULL|'((?:[^'\\]|\\.|'')*)'|[-+]?[\d.]+|b'[01]')", rest, re.I)
    if not m:
        return ""
    raw = m.group(1)
    if raw.upper().startswith("CURRENT_TIMESTAMP"):
        return raw
    if raw.upper() == "NULL":
        return "NULL"
    if raw.startswith("'"):
        v = (m.group(2) or "").replace("''", "'")
        return f"'{v}'"
    return raw


def parse_schema():
    text = SCHEMA.read_text(encoding="utf-8")
    tables = []
    col_lines = len(re.findall(r"^\s*`[^`]+`\s+[A-Za-z]", text, re.M))
    parsed_cols = 0
    for m in TABLE_RE.finditer(text):
        name, body, tail = m.group(1), m.group(2), m.group(3)
        cols, keys = [], []
        for line in body.splitlines():
            s = line.strip().rstrip(",")
            if not s:
                continue
            if s.startswith(("PRIMARY KEY", "UNIQUE KEY", "KEY ", "FULLTEXT")):
                keys.append(s)
                continue
            if s.startswith(("CONSTRAINT", "FOREIGN KEY", "CHECK")):
                keys.append(s)
                continue
            cm = COL_RE.match(s)
            if not cm:
                continue
            cname, ctype, csize, rest = cm.group(1), cm.group(2), cm.group(3) or "", cm.group(4) or ""
            nullable = "YES" if re.search(r"\bDEFAULT\s+NULL", rest, re.I) or not re.search(r"\bNOT NULL\b", rest) else "NO"
            auto = "是" if re.search(r"AUTO_INCREMENT", rest, re.I) else ""
            comment = COMMENT_RE.search(rest)
            cols.append(
                {
                    "name": cname,
                    "type": (ctype + csize).upper(),
                    "nullable": nullable,
                    "auto": auto,
                    "default": parse_default(rest, ctype + csize),
                    "comment": comment.group(1).replace("''", "'") if comment else "",
                }
            )
            parsed_cols += 1
        tables.append({"name": name, "comment": table_comment(tail), "cols": cols, "keys": keys})
    if parsed_cols != col_lines:
        raise SystemExit(f"column parse mismatch: parsed {parsed_cols} of {col_lines} lines")
    return tables


def render_db(tables):
    out = []
    out.append(nl("# ihomy 表结构明细(自动生成,勿手改)"))
    out.append(nl())
    out.append(nl("> 由 `python scripts/docs-gen/build_markdown_detail.py` 从 `backend/src/main/resources/schema.sql` 解析生成;"))
    out.append(nl("> 改表必须同步 `schema.sql` + `migrations.sql`(幂等)后重跑本脚本。字段语义、可见范围四档等业务口径见 `docs/需求设计说明书.md` §6。"))
    out.append(nl(">"))
    out.append(nl(f"> 共 **{len(tables)} 张表**、**{sum(len(t['cols']) for t in tables)} 个字段**。"))
    out.append(nl())
    out.append(nl("## 目录"))
    out.append(nl())
    for prefix, label in PREFIX_ORDER:
        names = [t["name"] for t in tables if t["name"].startswith(prefix)]
        if names:
            anchor = f"{prefix}前缀{len(names)}-张".replace("_", "").lower()
            out.append(nl(f"- [{prefix} 前缀({len(names)} 张)](#{_slug(prefix + ' 前缀(' + str(len(names)) + ' 张)')}) — {label}"))
    others = [t["name"] for t in tables if not any(t["name"].startswith(p) for p, _ in PREFIX_ORDER)]
    if others:
        out.append(nl(f"- [其他({len(others)} 张)](#{_slug('其他(' + str(len(others)) + ' 张)')}) — " + "、".join(others)))
    out.append(nl())

    def emit(title, subset):
        if not subset:
            return
        out.append(nl(f"## {title}"))
        out.append(nl())
        for t in subset:
            out.append(nl(f"### `{t['name']}` — {t['comment'] or '(无表注释)'}"))
            out.append(nl())
            out.append(nl("| # | 字段 | 类型 | 可空 | 默认 | 说明 |"))
            out.append(nl("|---|------|------|------|------|------|"))
            for i, c in enumerate(t["cols"], 1):
                dflt = c["default"]
                if c["auto"]:
                    dflt = (dflt + " · 自增") if dflt else "自增"
                out.append(
                    nl(
                        f"| {i} | `{c['name']}` | {c['type']} | {'是' if c['nullable'] == 'YES' else '否'} "
                        f"| {dflt or '—'} | {c['comment'] or '—'} |"
                    )
                )
            out.append(nl())
            if t["keys"]:
                out.append(nl("索引:" + " · ".join(f"`{k}`" for k in t["keys"])))
                out.append(nl())

    for prefix, label in PREFIX_ORDER:
        subset = [t for t in tables if t["name"].startswith(prefix)]
        emit(f"{prefix} 前缀({len(subset)} 张)— {label}", subset)
    emit(f"其他({len(others)} 张)", [t for t in tables if t["name"] in others])
    return "".join(out)


def _slug(text):
    # GitHub-ish anchor for CJK headings: keep CJK/alnum, drop punctuation/space
    return re.sub(r"[^\w\u4e00-\u9fff-]", "", text.replace(" ", "-")).lower()


def load_permissions():
    if not ENDPOINTS.exists():
        return {}
    data = json.loads(ENDPOINTS.read_text(encoding="utf-8"))
    perm = {}
    for e in data.get("endpoints", []):
        path = e["path"][4:] if e["path"].startswith("/api") else e["path"]
        perm[(e["verb"].lower(), path)] = e.get("permission") or ""
    return perm


def fmt_constraints(sch, required):
    bits = []
    if required:
        bits.append("必填")
    t = sch.get("type")
    if t == "array":
        item = sch.get("items") or {}
        it = item.get("type") or item.get("$ref", "").split("/")[-1] or "?"
        bits.append(f"数组<{it}>")
        if sch.get("maxItems") is not None:
            bits.append(f"≤{sch['maxItems']} 项")
    if sch.get("minLength") is not None or sch.get("maxLength") is not None:
        lo, hi = sch.get("minLength"), sch.get("maxLength")
        if lo == 1 and hi is None:
            bits.append("非空")
        elif hi is None:
            bits.append(f"长度≥{lo}")
        else:
            bits.append(f"长度 {lo or 0}..{hi}")
    if sch.get("minimum") is not None or sch.get("maximum") is not None:
        bits.append(f"范围 {sch.get('minimum', '-∞')}..{sch.get('maximum', '+∞')}")
    if sch.get("pattern"):
        bits.append(f"正则 `{sch['pattern']}`")
    if sch.get("enum"):
        bits.append("枚举 [" + ", ".join(map(str, sch["enum"])) + "]")
    if sch.get("format") and sch["format"] not in ("int32", "int64"):
        bits.append(f"格式 {sch['format']}")
    return "、".join(bits) if bits else "—"


def schema_fields(api, ref):
    name = ref.split("/")[-1]
    sch = api["components"]["schemas"].get(name, {})
    req = set(sch.get("required") or [])
    rows = []
    for fname, fsch in (sch.get("properties") or {}).items():
        if "$ref" in fsch:
            ftype = "→" + fsch["$ref"].split("/")[-1]
            cons = "必填" if fname in req else "—"
        elif fsch.get("type") == "array":
            item = fsch.get("items") or {}
            ftype = "array<" + (item.get("$ref", "").split("/")[-1] or item.get("type") or "?") + ">"
            cons = fmt_constraints(fsch, fname in req)
        else:
            ftype = fsch.get("type", "?")
            cons = fmt_constraints(fsch, fname in req)
        desc = fsch.get("description") or ""
        rows.append((fname, ftype, cons, desc))
    return name, rows


def body_summary(api, op):
    rb = op.get("requestBody")
    if not rb:
        return ""
    best = None
    for mime, c in (rb.get("content") or {}).items():
        if c.get("schema"):
            best = c["schema"]
            if "json" in mime:
                break
    if not best:
        return "body"
    if "$ref" in best:
        name = best["$ref"].split("/")[-1]
        sch = api["components"]["schemas"].get(name, {})
        req = set(sch.get("required") or [])
        parts = []
        for fname, fsch in (sch.get("properties") or {}).items():
            if "$ref" in fsch:
                ft = "→" + fsch["$ref"].split("/")[-1]
            elif fsch.get("type") == "array":
                item = fsch.get("items") or {}
                ft = "[" + (item.get("type") or item.get("$ref", "").split("/")[-1] or "?") + "]"
            else:
                ft = fsch.get("type", "?")
            c = fmt_constraints(fsch, fname in req)
            c = "" if c == "—" else f"({c})"
            parts.append(f"{fname}:{ft}{'*' if fname in req else ''}{c}")
        return f"`{name}` " + "、".join(parts)
    if best.get("type") == "array":
        return "body: JSON 数组"
    return "body"


def params_summary(op):
    parts = []
    for p in op.get("parameters") or []:
        sch = p.get("schema") or {}
        t = sch.get("type", "?")
        cons = []
        if p.get("required"):
            cons.append("必填")
        if sch.get("minLength") is not None or sch.get("maxLength") is not None:
            cons.append(f"长度{sch.get('minLength') or 0}..{sch.get('maxLength', '∞')}")
        if sch.get("pattern"):
            cons.append(f"正则 `{sch['pattern']}`")
        if sch.get("enum"):
            cons.append("枚举[" + ",".join(map(str, sch["enum"])) + "]")
        if p.get("in") == "path":
            cons.append("路径")
        if p.get("description"):
            cons.append(p["description"])
        parts.append(f"`{p['name']}`:{t}" + (f"({'; '.join(cons)})" if cons else ""))
    return "、".join(parts)


def render_api(api, perms, source_note):
    ops = []
    for path, methods in api.get("paths", {}).items():
        for verb, op in methods.items():
            if verb not in ("get", "post", "put", "delete", "patch"):
                continue
            tags = op.get("tags") or ["未分类"]
            ops.append({"path": path, "verb": verb.upper(), "op": op, "tag": tags[0]})
    tag_order = list(OrderedDict((o["tag"], None) for o in ops).keys())
    by_tag = OrderedDict((t, []) for t in tag_order)
    for o in ops:
        by_tag[o["tag"]].append(o)

    out = []
    out.append(nl("# ihomy 接口明细(自动生成,勿手改)"))
    out.append(nl())
    out.append(nl("> 由 `python scripts/docs-gen/build_markdown_detail.py` 生成:路径/参数/请求体/约束取自运行中后端的 `/api/v3/api-docs`,"))
    out.append(nl("> 「权限」列取自控制器 `@RequirePermission`,其余写「登录」的接口仍可能在服务层做档位/归属校验(见 `docs/需求设计说明书.md` §4 各功能)。"))
    out.append(nl(">"))
    out.append(nl(f"> {source_note}共 **{len(ops)} 个操作**、**{len(by_tag)} 个分组**、**{len(api['components']['schemas'])} 个请求/响应结构**。必填字段以 `*` 标注;类型后括号是 Bean Validation 约束(长度/范围/正则/枚举)。"))
    out.append(nl())
    out.append(nl("## 分组目录"))
    out.append(nl())
    for t in tag_order:
        out.append(nl(f"- [{t}](#{_slug(t)})({len(by_tag[t])})"))
    out.append(nl())

    for tag in tag_order:
        out.append(nl(f"## {tag}({len(by_tag[tag])})"))
        out.append(nl())
        out.append(nl("| 方法 | 路径 | 权限 | 参数 | 说明 |"))
        out.append(nl("|------|------|------|------|------|"))
        for o in sorted(by_tag[tag], key=lambda x: (x["path"], x["verb"])):
            perm = perms.get((o["verb"].lower(), o["path"])) or ""
            perm_txt = f"`{perm}`" if perm else "登录"
            ps = params_summary(o["op"])
            bs = body_summary(api, o["op"])
            params = "；".join(x for x in [bs, ps] if x) or "—"
            summary = (o["op"].get("summary") or "(无 @Operation 摘要)").replace("|", "\\|")
            out.append(nl(f"| {o['verb']} | `{o['path']}` | {perm_txt} | {params.replace('|', '\\|')} | {summary} |"))
        out.append(nl())

    # request-body schema detail
    used = set()
    for o in ops:
        rb = o["op"].get("requestBody") or {}
        for c in (rb.get("content") or {}).values():
            ref = (c.get("schema") or {}).get("$ref")
            if ref:
                used.add(ref.split("/")[-1])
    out.append(nl(f"## 请求体结构明细({len(used)} 个)"))
    out.append(nl())
    out.append(nl("> 仅列出现在请求体里的 DTO;`→Xxx` 表示继续引用下一个结构。约束来自 Bean Validation 注解。"))
    out.append(nl())
    for name in sorted(used):
        sch = api["components"]["schemas"].get(name) or {}
        req = set(sch.get("required") or [])
        out.append(nl(f"### `{name}`"))
        out.append(nl())
        out.append(nl("| 字段 | 类型 | 约束 | 说明 |"))
        out.append(nl("|------|------|------|------|"))
        for fname, fsch in (sch.get("properties") or {}).items():
            if "$ref" in fsch:
                ftype = "→" + fsch["$ref"].split("/")[-1]
            elif fsch.get("type") == "array":
                item = fsch.get("items") or {}
                ftype = "array<" + (item.get("$ref", "").split("/")[-1] or item.get("type") or "?") + ">"
            else:
                ftype = fsch.get("type", "?")
            cons = fmt_constraints(fsch, fname in req)
            out.append(nl(f"| `{fname}` | {ftype} | {cons} | {fsch.get('description') or '—'} |"))
        out.append(nl())
    return "".join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apidocs", required=True, help="path to /api/v3/api-docs JSON dump")
    ap.add_argument("--api-source", default="", help="free-text note about where the dump came from")
    args = ap.parse_args()

    tables = parse_schema()
    OUT_DB.write_text(render_db(tables), encoding="utf-8", newline="")
    print(f"wrote {OUT_DB.relative_to(ROOT)}  tables={len(tables)} fields={sum(len(t['cols']) for t in tables)}")

    api = json.loads(Path(args.apidocs).read_text(encoding="utf-8"))
    perms = load_permissions()
    note = (args.api_source + "、") if args.api_source else ""
    OUT_API.write_text(render_api(api, perms, note), encoding="utf-8", newline="")
    print(f"wrote {OUT_API.relative_to(ROOT)}  ops={sum(len(v) for v in api['paths'].values())}")


if __name__ == "__main__":
    main()
