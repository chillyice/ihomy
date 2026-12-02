# -*- coding: utf-8 -*-
"""Generate the field-level companion docs:

  docs/表结构明细.md  <- backend/src/main/resources/schema.sql (all CREATE TABLE)
  docs/接口明细.md    <- /api/v3/api-docs + controller annotations from the same revision

The requirement spec (需求设计说明书 §6/§7) stays the curated source of truth for
capabilities and access rules; these two files carry the machine-accurate detail
(columns, constraints, regex, defaults, permission annotations) and are never
hand-edited.

Usage:
  python scripts/docs-gen/build_markdown_detail.py    # schema only
  python scripts/docs-gen/build_markdown_detail.py --apidocs C:/tmp/apidocs.json
  # apidocs.json: curl -s http://127.0.0.1:8080/api/v3/api-docs -o apidocs.json
"""
import argparse
import json
import re
from pathlib import Path
from parse_endpoints import parse_endpoints

ROOT = Path(__file__).resolve().parents[2]
SCHEMA = ROOT / "backend" / "src" / "main" / "resources" / "schema.sql"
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
COMMENT_RE = re.compile(r"\bCOMMENT\s*=?\s*'((?:[^'\\]|\\.|'')*)'", re.I)


def nl(s=""):
    return s + "\r\n"


def cell(value):
    return str(value).replace("|", r"\|").replace("\n", " ")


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
            comment = COMMENT_RE.search(rest)
            attrs = rest[:comment.start()] if comment else rest
            on_update = re.search(r"\bON UPDATE\s+(\w+(?:\(\d*\))?)", attrs, re.I)
            cols.append(
                {
                    "name": cname,
                    "type": (ctype + csize).upper(),
                    "nullable": not re.search(r"\bNOT NULL\b", attrs, re.I),
                    "auto": bool(re.search(r"\bAUTO_INCREMENT\b", attrs, re.I)),
                    "on_update": on_update.group(1) if on_update else "",
                    "default": parse_default(attrs, ctype + csize),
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
    out.append(nl("> 运行 `python scripts/docs-gen/build_markdown_detail.py` 可从 `backend/src/main/resources/schema.sql` 重新生成 ihomy 库字段与索引。外部 games 库单独维护。业务口径见[需求设计说明书](需求设计说明书.md) §6。"))
    out.append(nl(">"))
    out.append(nl(f"> 共 **{len(tables)} 张表**、**{sum(len(t['cols']) for t in tables)} 个字段**。"))
    out.append(nl())
    out.append(nl("## 目录"))
    out.append(nl())
    for prefix, label in PREFIX_ORDER:
        names = [t["name"] for t in tables if t["name"].startswith(prefix)]
        if names:
            out.append(nl(f"- [{prefix} 前缀](#{prefix}-前缀)（{len(names)} 张） — {label}"))
    others = [t["name"] for t in tables if not any(t["name"].startswith(p) for p, _ in PREFIX_ORDER)]
    if others:
        out.append(nl(f"- [其他](#其他)（{len(others)} 张） — " + "、".join(others)))
    out.append(nl())

    def emit(title, subset):
        if not subset:
            return
        out.append(nl(f"## {title}"))
        out.append(nl())
        for t in subset:
            out.append(nl(f"### `{t['name']}` — {t['comment'] or '(无表注释)'}"))
            out.append(nl())
            out.append(nl("| # | 字段 | 类型 | 可空 | 默认 / 自动赋值 | 说明 |"))
            out.append(nl("|---|------|------|------|------|------|"))
            for i, c in enumerate(t["cols"], 1):
                dflt = c["default"]
                if c["auto"]:
                    dflt = (dflt + " · 自增") if dflt else "自增"
                if c["on_update"]:
                    dflt += f" · ON UPDATE {c['on_update']}"
                out.append(
                    nl(
                        f"| {i} | `{c['name']}` | {c['type']} | {'是' if c['nullable'] else '否'} "
                        f"| {cell(dflt or '—')} | {cell(c['comment'] or '—')} |"
                    )
                )
            out.append(nl())
            if t["keys"]:
                out.append(nl("索引　" + " · ".join(f"`` {k} ``" for k in t["keys"])))
                out.append(nl())

    for prefix, label in PREFIX_ORDER:
        subset = [t for t in tables if t["name"].startswith(prefix)]
        emit(f"{prefix} 前缀", subset)
    emit("其他", [t for t in tables if t["name"] in others])
    return "".join(out)


def type_name(sch):
    if "$ref" in sch:
        return sch["$ref"].split("/")[-1]
    if sch.get("type") == "array":
        return f"array<{type_name(sch.get('items', {}))}>"
    if "additionalProperties" in sch:
        values = sch["additionalProperties"]
        return f"map<string, {type_name(values) if isinstance(values, dict) else 'any'}>"
    return sch.get("format") or sch.get("type", "any")


def constraints(sch, required):
    bits = ["必填"] if required else []
    if "default" in sch:
        bits.append("默认 " + json.dumps(sch["default"], ensure_ascii=False))
    for lo, hi, label in [
        ("minLength", "maxLength", "长度"),
        ("minItems", "maxItems", "项数"),
        ("minimum", "maximum", "范围"),
    ]:
        if lo in sch or hi in sch:
            low = sch.get(lo, "-∞" if lo == "minimum" else 0)
            bits.append(f"{label} {low}..{sch.get(hi, '+∞')}")
    if "exclusiveMinimum" in sch:
        bits.append(f"大于 {sch['exclusiveMinimum']}")
    if "exclusiveMaximum" in sch:
        bits.append(f"小于 {sch['exclusiveMaximum']}")
    if "pattern" in sch:
        bits.append(f"正则 `{sch['pattern']}`")
    if "enum" in sch:
        bits.append("枚举 " + "、".join(map(str, sch["enum"])))
    return "，".join(bits)


def body_type(schema):
    if "$ref" in schema:
        name = type_name(schema)
        return f"[`{name}`](#{name.lower()})"
    if schema.get("type") == "array":
        return "数组，元素 " + body_type(schema.get("items") or {})
    return f"`{type_name(schema)}`"


def field_text(name, schema, required):
    rule = constraints(schema, required)
    return f"`{name}` {body_type(schema)}" + (f"（{rule}）" if rule else "")


def inputs(op, endpoint):
    parts = []
    body = op.get("requestBody", {})
    # Springdoc may describe MultipartFile under application/json. The Spring
    # handler signature identifies a multipart upload regardless of that label.
    multipart = any("MultipartFile" in p["type"] for p in endpoint["params"])
    content = body.get("content", {})
    if content:
        shape = (content.get("application/json") or next(iter(content.values()))).get("schema", {})
        label = "multipart" if multipart else "请求体"
        if body.get("required"):
            label += "（必填）"
        if shape.get("properties"):
            fields = [
                field_text(name, field, name in shape.get("required", []))
                for name, field in shape["properties"].items()
            ]
            parts.append(label + " " + "、".join(fields))
        else:
            parts.append(label + " " + body_type(shape))
    locations = {"path": "路径", "query": "查询", "header": "请求头", "cookie": "Cookie"}
    for p in op.get("parameters", []):
        param = field_text(p["name"], p.get("schema", {}), p.get("required"))
        parts.append(f"{locations.get(p['in'], p['in'])} {param}")
        if p.get("description"):
            parts[-1] += " " + p["description"]
    return "；".join(parts) or "—"


def schema_refs(node):
    if isinstance(node, dict):
        if "$ref" in node:
            yield node["$ref"].split("/")[-1]
        for child in node.values():
            yield from schema_refs(child)
    elif isinstance(node, list):
        for child in node:
            yield from schema_refs(child)


def render_api(api, endpoints, source_note):
    by_key = {(e["verb"].lower(), e["path"][4:]): e for e in endpoints}
    ops = {
        (verb, path): op
        for path, methods in api["paths"].items()
        for verb, op in methods.items()
        if verb in ("get", "post", "put", "delete", "patch", "head", "options", "trace")
    }
    if ops.keys() != by_key.keys():
        raise ValueError(f"OpenAPI 与源码路由不一致。仅源码 {sorted(by_key.keys() - ops.keys())}，"
                         f"仅 OpenAPI {sorted(ops.keys() - by_key.keys())}")
    groups = {}
    schemas = api["components"]["schemas"]
    used = set()
    for key, op in ops.items():
        tag = (op.get("tags") or ["未分类"])[0]
        groups.setdefault(tag, []).append(key)
        used.update(schema_refs(op.get("requestBody", {})))
    pending = list(used)
    while pending:
        for name in schema_refs(schemas[pending.pop()]):
            if name not in used:
                used.add(name)
                pending.append(name)

    out = [
        "# ihomy 接口明细（自动生成，勿手改）", "",
        "> 路径相对于 `/api`。方法、参数和结构取自对应代码版本的 `/api/v3/api-docs`，权限码取自控制器方法的 `@RequirePermission`。"
        "“—”表示此方法未声明权限码。游客入口、登录要求及服务层的归属和档位校验见[需求设计说明书](需求设计说明书.md) §2、§7。",
        ">",
        f"> {source_note}共 **{len(ops)} 个操作**、**{len(groups)} 个分组**。OpenAPI 含 {len(schemas)} 个请求与响应结构，"
        f"下文列出请求体直接或嵌套引用的 {len(used)} 个命名结构。", "",
        "## 分组目录", "",
    ]
    tags = sorted(groups)
    for i, tag in enumerate(tags, 1):
        out.append(f"- [{tag}](#api-group-{i})（{len(groups[tag])}）")
    out.extend(["- [请求体结构明细](#请求体结构明细)", ""])
    for i, tag in enumerate(tags, 1):
        out.extend([f'<a id="api-group-{i}"></a>', "", f"## {tag}", "",
                    "| 方法 | 路径 | 权限注解 | 入参 | 说明 |", "|---|---|---|---|---|"])
        for verb, path in sorted(groups[tag], key=lambda k: (k[1], k[0])):
            op = ops[verb, path]
            endpoint = by_key[verb, path]
            permission = endpoint["permission"]
            perm = f"`{permission}`" if permission else "—"
            params = cell(inputs(op, endpoint))
            summary = op.get("summary") or f"`{endpoint['controller']}.{endpoint['method']}`"
            out.append(f"| {verb.upper()} | `{path}` | {perm} | {params} | {cell(summary)} |")
        out.append("")

    out.extend(["## 请求体结构明细", "",
                "> 约束取自 OpenAPI 导出。动态对象仅标出值类型，业务必填键和服务端校验以对应接口实现为准。", ""])
    for name in sorted(used):
        sch = schemas[name]
        properties = sch.get("properties", {})
        has_descriptions = any(field.get("description") for field in properties.values())
        out.extend([f"### `{name}`", "", "| 字段 | 类型 | 约束 |" + (" 说明 |" if has_descriptions else ""),
                    "|---|---|---|" + ("---|" if has_descriptions else "")])
        for field, info in properties.items():
            rule = constraints(info, field in sch.get("required", []))
            desc = f" {cell(info.get('description') or '—')} |" if has_descriptions else ""
            out.append(f"| `{field}` | {body_type(info)} | {cell(rule or '—')} |{desc}")
        out.append("")
    return "".join(nl(line) for line in out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apidocs", help="same-revision /api/v3/api-docs JSON (omit for schema only)")
    ap.add_argument("--api-source", default="", help="revision or provenance of the OpenAPI snapshot")
    args = ap.parse_args()

    if args.apidocs:
        api = json.loads(Path(args.apidocs).read_text(encoding="utf-8-sig"))
        note = args.api_source + "。" if args.api_source else ""
        rendered = render_api(api, parse_endpoints(), note)
        OUT_API.write_text(rendered, encoding="utf-8", newline="")
        print(f"wrote {OUT_API.relative_to(ROOT)}")

    tables = parse_schema()
    OUT_DB.write_text(render_db(tables), encoding="utf-8", newline="")
    print(f"wrote {OUT_DB.relative_to(ROOT)}  tables={len(tables)} fields={sum(len(t['cols']) for t in tables)}")


if __name__ == "__main__":
    main()
