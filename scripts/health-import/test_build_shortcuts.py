"""校验导入配置、各分支可达的动作、上报字段。无需连接手机、数据库或签名服务。"""

import json
import plistlib
import re
import unittest
from pathlib import Path

import build_shortcuts as sc


def params(action):
    return action["WFWorkflowActionParameters"]


def path(doc, token, enabled="", has_result=True):
    """静态展开条件和一次循环，检查可达的查询及网络动作，不模拟 HealthKit。"""
    actions = doc["WFWorkflowActions"]
    values = {params(actions[1])["UUID"]: token}
    if enabled:
        values[params(actions[3])["UUID"]] = enabled
    active = [True]
    for action in actions:
        name = action["WFWorkflowActionIdentifier"].split(".")[-1]
        opts = params(action)
        if name != "conditional":
            if all(active):
                yield name, opts
            continue
        mode = opts["WFControlFlowMode"]
        if mode == 0:
            ref = opts["WFInput"]["Variable"]["Value"]["OutputUUID"]
            value = values.get(ref, has_result)
            if opts["WFCondition"] == 99:
                active.append(opts["WFConditionalActionString"] in value)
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
            self.assertEqual(data.count(b"https://"), 1)
            self.assertIn(b"https://ihomy.top/api/health/ingest", data)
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
