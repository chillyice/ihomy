"""校验导入配置、各分支可达的动作、上报字段。无需连接手机、数据库或签名服务。"""

import json
import plistlib
import re
import unittest
from pathlib import Path

import build_shortcuts as sc


def params(action):
    return action["WFWorkflowActionParameters"]


def path(doc, token, enabled=None, has_result=True, response="0/0"):
    """静态展开条件和一次循环，检查可达的查询及网络动作，不模拟 HealthKit。"""
    actions = doc["WFWorkflowActions"]
    values = {params(actions[1])["UUID"]: token}
    settings = params(actions[3])
    if "WFTextActionText" in settings:
        values[settings["UUID"]] = settings["WFTextActionText"] if enabled is None else enabled
    active = [True]
    appended = set()
    for action in actions:
        name = action["WFWorkflowActionIdentifier"].split(".")[-1]
        opts = params(action)
        if name != "conditional":
            if all(active):
                if name == "quantity" and isinstance(has_result, set):
                    rows = opts["WFContentItemFilter"]["Value"]["WFActionParameterFilterTemplates"]
                    values[opts["UUID"]] = rows[0]["Values"]["Enumeration"]["Value"] in has_result
                if name == "appendvariable":
                    appended.add(opts["WFVariableName"])
                if name == "combine" and "VariableName" in opts["text"]["Value"]:
                    values[opts["UUID"]] = opts["text"]["Value"]["VariableName"] in appended
                yield name, opts
            continue
        mode = opts["WFControlFlowMode"]
        if mode == 0:
            ref = opts["WFInput"]["Variable"]["Value"]["OutputUUID"]
            value = values.get(ref, has_result)
            if opts["WFCondition"] == 99:
                active.append(opts["WFConditionalActionString"] in value)
            elif opts["WFCondition"] == 5:
                active.append(response != opts["WFConditionalActionString"])
            elif opts["WFCondition"] == 100:
                active.append(bool(value))
            else:
                raise ValueError(opts["WFCondition"])
        elif mode == 1:
            active[-1] = not active[-1]
        else:
            active.pop()
    assert active == [True]


class ShortcutTest(unittest.TestCase):
    def setUp(self):
        self.health = sc.build(sc.health)
        self.workout = sc.build(sc.workout)

    def test_artifacts(self):
        for doc in (self.health, self.workout):
            data = plistlib.dumps(doc)
            self.assertNotIn(b"hk_", data)
            requests = [params(a)["WFURL"] for a in doc["WFWorkflowActions"] if "WFURL" in params(a)]
            self.assertEqual(len(requests), len(sc.METRICS) if doc is self.health else 1)
            self.assertEqual(set(requests), {"https://ihomy.top/api/health/ingest"})
            question, = doc["WFWorkflowImportQuestions"]
            self.assertEqual(question["DefaultValue"], "")
            self.assertEqual(params(doc["WFWorkflowActions"][question["ActionIndex"]])[question["ParameterKey"]], "")
            seen, stack = set(), []
            for item in doc["WFWorkflowActions"]:
                opts = params(item)
                for ref in re.findall(r"'OutputUUID': '([^']+)'", str(opts)):
                    self.assertIn(ref, seen)
                if "UUID" in opts:
                    self.assertNotIn(opts["UUID"], seen)
                    seen.add(opts["UUID"])
                if "WFControlFlowMode" in opts:
                    if opts["WFControlFlowMode"] == 0:
                        stack.append(opts["GroupingIdentifier"])
                    elif opts["WFControlFlowMode"] == 2:
                        self.assertEqual(stack.pop(), opts["GroupingIdentifier"])
                    else:
                        self.assertEqual(stack[-1], opts["GroupingIdentifier"])
            self.assertFalse(stack)

    def test_each_keyword(self):
        catalog = Path(__file__).resolve().parents[2] / "backend/src/main/java/com/ihomy/common/HealthMetric.java"
        periods = dict(re.findall(r'put\("(\w+)", "\w+", PERIOD_(\w+),', catalog.read_text(encoding="utf-8")))
        self.assertEqual(len({m[1] for m in sc.METRICS}), len(sc.METRICS))
        self.assertEqual(len({m[2] for m in sc.METRICS}), len(sc.METRICS))
        for key, label, code, group, unit in sc.METRICS:
            for token in ("", "test"):
                for present in (False, True):
                    with self.subTest(key=key, token=token, present=present):
                        steps = list(path(self.health, token, key, present))
                        query, = [args for name, args in steps if name == "quantity"]
                        rows = query["WFContentItemFilter"]["Value"]["WFActionParameterFilterTemplates"]
                        self.assertEqual(rows[0]["Values"]["Enumeration"]["Value"], label)
                        self.assertEqual(rows[1]["Operator"], 1001)
                        self.assertEqual(rows[1]["Values"], {"Number": "7", "Unit": 16})
                        self.assertEqual(query.get("WFHKSampleFilteringUnit", ""), unit)
                        self.assertEqual(query.get("WFHKSampleFilteringGroupBy", ""), group if token else "")
                        self.assertEqual(sum(name == "downloadurl" for name, _ in steps), int(bool(token) and present))
                        self.assertEqual(sum(name == "showresult" for name, _ in steps), int(not token and present))
                        if not present:
                            self.assertNotIn("repeat.each", str(steps))
                            self.assertNotIn("getitemfromlist", str(steps))
                            continue
                        if not token:
                            self.assertTrue(query["WFContentItemLimitEnabled"])
                            self.assertEqual(query["WFContentItemLimitNumber"], 1)
                            self.assertNotIn("repeat.each", str(steps))
                            self.assertNotIn("'PropertyName': 'Value'", str(steps))
                            continue
                        row, = [opts["WFTextActionText"]["Value"]["string"] for name, opts in steps
                                if name == "gettext" and ('"metric"' in str(opts) or '"stage"' in str(opts))]
                        sample = json.loads(row.replace(sc.SLOT, "1"))
                        if code == "SLEEP":
                            self.assertEqual(set(sample), {"stage", "start", "end", "source"})
                        else:
                            self.assertEqual(sample["metric"], code)
                            self.assertEqual(sample["period"], periods[code])
                            self.assertEqual(sample["value"], 1)

    def test_partial_data_posts_before_next_query(self):
        doc = sc.build(lambda token: sc.health(token, only="步数 睡眠 锻炼 体重"))
        steps = list(path(doc, "test", has_result={"Steps", "Sleep", "Weight"}))
        events = []
        for name, args in steps:
            if name == "quantity":
                filters = args["WFContentItemFilter"]["Value"]["WFActionParameterFilterTemplates"]
                events.append(filters[0]["Values"]["Enumeration"]["Value"])
            elif name == "downloadurl":
                events.append("POST")
        self.assertEqual(events, ["Steps", "POST", "Sleep", "POST", "Exercise Time", "Weight", "POST"])
        templates = [a["WFTextActionText"]["Value"]["string"] for op, a in steps
                     if op == "gettext" and '"provider"' in str(a)]
        bodies = [json.loads(t.replace(sc.SLOT, '{"test":1}')) for t in templates]
        self.assertEqual([sorted(b.keys() - {"provider", "timezone"}) for b in bodies],
                         [["samples"], ["sleep"], ["samples"]])
        self.assertNotIn("showresult", dict(steps))
        self.assertIn("showresult", dict(path(self.health, "test", "步数", response="0/1")))
        self.assertIn("showresult", dict(path(self.health, "test", "步数", response="401/")))

    def test_omitted_queries_are_absent_even_during_preview(self):
        doc = sc.build(lambda token: sc.health(token, exclude="锻炼 血氧 体温 变异性 呼吸 摄氧量"))
        for missing in ("Exercise Time", "Oxygen Saturation", "Body Temperature",
                        "Heart Rate Variability", "Respiratory Rate", "VO2 Max"):
            self.assertNotIn(f"<string>{missing}</string>".encode(), plistlib.dumps(doc))
        for token in ("", "test"):
            self.assertEqual(sum(op == "quantity" for op, _ in path(doc, token)), 8)
            self.assertNotIn("quantity", dict(path(doc, token, "锻炼")))
            self.assertNotIn("showresult", dict(path(doc, token, has_result=False)))
            self.assertNotIn("downloadurl", dict(path(doc, token, has_result=False)))
            self.assertNotIn("showresult", dict(path(doc, token, "步数", {"Weight"})))
        single = sc.build(lambda token: sc.health(token, only="锻炼"))
        self.assertEqual(sum(op == "quantity" for op, _ in path(single, "test")), 1)
        with self.assertRaises(ValueError):
            sc.health(sc.text(""), only="未知指标")

    def test_unified_shortcut_merges_exercise(self):
        doc = sc.build(lambda token: sc.health(token, exclude=sc.DEFAULT_EXCLUDE))
        enabled = params(doc["WFWorkflowActions"][3])["WFTextActionText"].split()
        self.assertEqual(enabled, ["步数", "距离", "能量", "睡眠", "小时心率", "静息心率", "体重", "身高", "锻炼"])
        self.assertEqual(sum(op == "quantity" for op, _ in path(doc, "test")), 9)
        requests = [a for a in doc["WFWorkflowActions"] if "WFURL" in params(a)]
        self.assertEqual(len(requests), len(sc.METRICS) - len(sc.DEFAULT_EXCLUDE.split()))
        self.assertNotIn(b"hk_", plistlib.dumps(doc))

    def test_running_and_workouts(self):
        labels = {code: name for _, name, code, _, _ in sc.METRICS}
        self.assertEqual(labels["WALKING_STEP_LENGTH"], "Step Length")
        self.assertEqual(labels["WALKING_DOUBLE_SUPPORT"], "Double Support Time")
        self.assertEqual(labels["STAND_TIME_MIN"], "Stand Time")
        self.assertEqual(labels["RUNNING_STRIDE_LENGTH"], "Running Stride Length")
        self.assertNotIn("RUNNING_CADENCE", labels)
        self.assertNotIn('"workouts"', str(self.health))
        self.assertNotIn("downloadurl", dict(path(self.workout, "")))
        actions = list(path(self.workout, "test"))
        names = [name for name, _ in actions]
        self.assertNotIn("quantity", names)
        self.assertLess(names.index("alert"), names.index("downloadurl"))
        body = dict(actions)["gettext"]["WFTextActionText"]["Value"]["string"]
        record, = json.loads(body.replace(sc.SLOT, "1"))["workouts"]
        self.assertEqual(record["type"], "RUNNING")
        self.assertIn("distanceKm", record)
