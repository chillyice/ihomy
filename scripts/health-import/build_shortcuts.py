"""离线生成两份无凭证、未签名的 iOS 快捷指令。签名及导入见 README.md。"""

import argparse
import json
import plistlib
import re
import uuid
from pathlib import Path

# 中文启用词、实机“查找健康样本”的内部值、ihomy 指标、分组、指定单位。
# Stand Time 是站立分钟。步频和体能训练的占位 Steps 不能作为数据源。
METRICS = (
    ("睡眠", "Sleep", "SLEEP", "", ""),
    ("步数", "Steps", "STEPS", "Day", ""),
    ("距离", "Walking + Running Distance", "DISTANCE", "Day", "km"),
    ("能量", "Active Calories", "ACTIVE_ENERGY", "Day", "kcal"),
    ("体重", "Weight", "WEIGHT", "", "kg"),
    ("身高", "Height", "HEIGHT", "", "cm"),
    ("小时心率", "Heart Rate", "HEART_RATE", "Hour", "count/min"),
    ("静息心率", "Resting Heart Rate", "RESTING_HR", "Day", "count/min"),
    ("锻炼", "Exercise Time", "EXERCISE_MIN", "Day", "min"),
    ("血氧", "Oxygen Saturation", "SPO2", "", "%"),
    ("体温", "Body Temperature", "BODY_TEMP", "", "degC"),
    ("变异性", "Heart Rate Variability", "HRV", "Day", "ms"),
    ("呼吸", "Respiratory Rate", "RESP_RATE", "Day", "count/min"),
    ("摄氧量", "VO2 Max", "VO2MAX", "Day", ""),
    ("楼层", "Flights Climbed", "FLIGHTS", "Day", ""),
    ("收缩压", "Systolic Blood Pressure", "BP_SYSTOLIC", "", "mmHg"),
    ("舒张压", "Diastolic Blood Pressure", "BP_DIASTOLIC", "", "mmHg"),
    ("血糖", "Blood Glucose", "BLOOD_GLUCOSE", "", "mmol/L"),
    ("体脂", "Body Fat Percentage", "BODY_FAT", "", "%"),
    ("BMI", "Body Mass Index", "BMI", "", ""),
    ("腰围", "Waist Circumference", "WAIST", "", "cm"),
    ("步行速度", "Walking Speed", "WALKING_SPEED", "Day", "km/hr"),
    ("步行步长", "Step Length", "WALKING_STEP_LENGTH", "Day", "cm"),
    ("双足支撑", "Double Support Time", "WALKING_DOUBLE_SUPPORT", "Day", "%"),
    ("不对称", "Walking Asymmetry", "WALKING_ASYMMETRY", "Day", "%"),
    ("稳定性", "Walking Steadiness", "WALKING_STEADINESS", "Day", "%"),
    ("站立分钟", "Stand Time", "STAND_TIME_MIN", "Day", "min"),
    ("基础温度", "Basal Body Temperature", "BASAL_TEMP", "Day", "degC"),
    ("耳机音量", "Headphone Audio Exposure", "HEADPHONE_AUDIO", "Day", ""),
    ("环境音量", "Environmental Audio Exposure", "AMBIENT_AUDIO", "Day", ""),
    ("跑步速度", "Running Speed", "RUNNING_SPEED", "Day", "km/hr"),
    ("跑步功率", "Running Power", "RUNNING_POWER", "Day", "W"),
    ("跑步步长", "Running Stride Length", "RUNNING_STRIDE_LENGTH", "Day", "m"),
    ("触地时间", "Running Ground Contact Time", "RUNNING_GROUND_CONTACT_TIME", "Day", "ms"),
    ("垂直振幅", "Running Vertical Oscillation", "RUNNING_VERTICAL_OSCILLATION", "Day", "cm"),
    ("心率恢复", "Heart Rate Recovery, 1 min", "HEART_RATE_RECOVERY", "Day", "count"),
)
DEFAULT = "步数 距离 能量 睡眠 小时心率 静息心率 体重 身高 锻炼"
# 统一指令移除这五项容易在无样本时卡住的查询，保留锻炼、跑步等其余 31 项
DEFAULT_EXCLUDE = "血氧 体温 变异性 呼吸 摄氧量"
SLOT = "\ufffc"
ENDPOINT = "https://ihomy.top/api/health/ingest"


def uid():
    return str(uuid.uuid4()).upper()


def action(name, **params):
    return {"WFWorkflowActionIdentifier": "is.workflow.actions." + name,
            "WFWorkflowActionParameters": params}


def state(kind, value):
    return {"WFSerializationType": kind, "Value": value}


def output(item, prop=None):
    if item is None:
        ref = {"Type": "Variable", "VariableName": "Repeat Item"}
    else:
        ref = {"Type": "ActionOutput", "OutputUUID": item["WFWorkflowActionParameters"]["UUID"]}
    if prop:
        ref["Aggrandizements"] = [{"Type": "WFPropertyVariableAggrandizement", "PropertyName": prop}]
    return ref


def attach(item):
    return state("WFTextTokenAttachment", output(item))


def tokens(template, *refs):
    # Shortcuts 使用 UTF-16 偏移；文本中的 @ 只用作模板占位。
    value = {"string": template.replace("@", SLOT)}
    offsets = [len(template[:m.start()].encode("utf-16-le")) // 2 for m in re.finditer("@", template)]
    if len(offsets) != len(refs):
        raise ValueError(template)
    if refs:
        value["attachmentsByRange"] = {f"{{{i}, 1}}": ref for i, ref in zip(offsets, refs)}
    return state("WFTextTokenString", value)


def text(value):
    return action("gettext", UUID=uid(), WFTextActionText=value)


def comment(value):
    return action("comment", WFCommentActionText=value)


def branch(item, yes, no=None, word=None, *, unless_equal=None):
    group = uid()
    opts = {"WFCondition": 100}
    if word:
        opts = {"WFCondition": 99, "WFConditionalActionString": word}
    elif unless_equal is not None:
        opts = {"WFCondition": 5, "WFConditionalActionString": unless_equal}
    start = action("conditional", GroupingIdentifier=group, WFControlFlowMode=0,
                   WFInput={"Type": "Variable", "Variable": attach(item)}, **opts)
    actions = [start, *yes]
    if no:
        actions += [action("conditional", GroupingIdentifier=group, WFControlFlowMode=1), *no]
    return [*actions, action("conditional", GroupingIdentifier=group, WFControlFlowMode=2, UUID=uid())]


def find(label, group, unit, preview):
    rows = [
        dict(Property="Type", Operator=4, Bounded=True, Removable=False,
             Values={"Enumeration": state("WFStringSubstitutableState", label)}),
        dict(Property="Start Date", Operator=1001, Bounded=True, Removable=False,
             Values={"Number": "7", "Unit": 16}),
    ]
    criteria = dict(WFActionParameterFilterPrefix=1, WFContentPredicateBoundedDate=False,
                    WFActionParameterFilterTemplates=rows)
    opts = {}
    if preview:
        opts["WFContentItemLimitNumber"] = 1
    elif group:
        opts.update(WFHKSampleFilteringGroupBy=group, WFHKSampleFilteringFillMissing=False)
    if unit:
        opts["WFHKSampleFilteringUnit"] = unit
    return action("filter.health.quantity", UUID=uid(), WFContentItemLimitEnabled=preview,
                  WFContentItemFilter=state("WFContentPredicateTableTemplate", criteria), **opts)


def append(name, value):
    line = text(value)
    return [line, action("appendvariable", WFInput=attach(line), WFVariableName=name)]


def combine(name, separator=","):
    return action("text.combine", UUID=uid(), WFTextSeparator="Custom", WFTextCustomSeparator=separator,
                  text=state("WFTextTokenAttachment", {"Type": "Variable", "VariableName": name}))


def preview_row(key, label, unit):
    query = find(label, "", unit, True)
    first = action("getitemfromlist", UUID=uid(), WFItemSpecifier="First Item", WFInput=attach(query))
    line = tokens(key + " → @", output(first, "Type")) if label == "Sleep" else tokens(
        key + " → @  @", output(first, "Type"), output(first, "Unit"))
    return [query, *branch(query, [first, *append("类型清单", line)])]


def date(ref, day=False):
    return action("format.date", UUID=uid(), WFDateFormatStyle="Custom",
                  WFDateFormat="yyyy-MM-dd" if day else "yyyy-MM-dd'T'HH:mm:ss", WFDate=tokens("@", ref))


def upload_rows(query, code, group):
    loop = uid()
    rows = [action("repeat.each", GroupingIdentifier=loop, WFControlFlowMode=0, WFInput=attach(query))]
    start = date(output(None, "Start Date"), group == "Day")
    rows.append(start)
    if code == "SLEEP" or group == "Hour":
        end = date(output(None, "End Date"))
        rows.append(end)
    if code == "SLEEP":
        line = tokens('{"stage":"@","start":"@","end":"@","source":"APPLE"}',
                      output(None), output(start), output(end))
    else:
        sample = dict(metric=code, period="DAY" if group == "Day" else "POINT", source="APPLE")
        if group == "Hour":
            sample.update(start="@", end="@")
            fields = [output(start), output(end)]
        else:
            sample["date" if group == "Day" else "at"] = "@"
            fields = [output(start)]
        line = tokens(json.dumps(sample)[:-1] + ',"value":@}', *fields, output(None, "Value"))
    # 每个循环最后的文本是本轮输出。用本循环的结果，避免不同指标共用列表。
    rows.append(text(line))
    return [*rows, action("repeat.each", GroupingIdentifier=loop, WFControlFlowMode=2, UUID=uid())]


def request_action(token, body):
    headers = [
        dict(WFItemType=0, WFKey=tokens("Authorization"), WFValue=tokens("Bearer @", output(token))),
        dict(WFItemType=0, WFKey=tokens("Content-Type"), WFValue=tokens("application/json")),
    ]
    return action("downloadurl", UUID=uid(), WFHTTPMethod="POST", WFHTTPBodyType="File",
                  WFRequestVariable=attach(body), WFURL=ENDPOINT, ShowHeaders=True,
                  WFHTTPHeaders=state("WFDictionaryFieldValue", {"WFDictionaryFieldValueItems": headers}))


def upload_metric(token, key, label, code, group, unit):
    # 系统可能在“查找”动作内部中断，后置判断只能处理正常返回的空列表。
    # 每项查询后立即提交一个批次，后续项目失败不影响已提交的批次。
    query = find(label, group, unit, False)
    rows = upload_rows(query, code, group)
    joined = action("text.combine", UUID=uid(), WFTextSeparator="Custom",
                    WFTextCustomSeparator=",", text=attach(rows[-1]))
    field = "sleep" if code == "SLEEP" else "samples"
    body = text(tokens('{"provider":"SHORTCUT","timezone":"+08:00","' + field + '":[@]}', output(joined)))
    request = request_action(token, body)
    status = action("getvalueforkey", UUID=uid(), WFDictionaryKey="code", WFInput=attach(request))
    rejected = action("getvalueforkey", UUID=uid(), WFDictionaryKey="data.rejected", WFInput=attach(request))
    result = text(tokens("@/@", output(status), output(rejected)))
    error = action("showresult", Text=tokens(key + " 上报异常：@", output(request)))
    send = [body, request, status, rejected, result, *branch(result, [error], unless_equal="0/0")]
    return [query, *branch(query, [*rows, joined, *branch(joined, send)])]


def health(token, only=None, exclude=""):
    by_key = {row[0]: row for row in METRICS}
    keys = list(dict.fromkeys(only.split())) if only is not None else list(dict.fromkeys([*DEFAULT.split(), *by_key]))
    skip = set(exclude.split())
    keys = [key for key in keys if key not in skip]
    if not keys or (set(keys) | skip) - by_key.keys():
        raise ValueError("需指定已有的指标关键词：" + " ".join(by_key))
    enabled = text(" ".join(key for key in keys if only is not None or key in DEFAULT.split()))
    intro = comment("第二处文本是启用清单，词之间留空格。运行顺序按下方列表。"
                    "每项近 7 天的数据单独上报。若 iOS 提示未找到样本，请从启用清单删除对应的词。"
                    "\n本文件可用词：\n" + " ".join(keys))
    upload, preview = [], []
    for key in keys:
        _, label, code, group, unit = by_key[key]
        upload += branch(enabled, upload_metric(token, key, label, code, group, unit), word=key)
        preview += branch(enabled, preview_row(key, label, unit), word=key)
    summary = combine("类型清单", "\n")
    show = action("showresult", Text=tokens("仅本机检查，每项最多 1 条，未上报。\n@", output(summary)))
    preview += [summary, *branch(summary, [show])]
    return [intro, enabled, *branch(token, upload, preview), action("nothing")]


def workout(token):
    # 只有本人确认的起止时间、距离可作为单次跑步。不用全天步数或步行＋跑步距离猜测。
    start, end = [action("ask", UUID=uid(), WFInputType="Date and Time", WFAskActionPrompt=label)
                  for label in ("本次跑步开始日期和时间", "本次跑步结束日期和时间")]
    km = action("ask", UUID=uid(), WFInputType="Number", WFAskActionPrompt="本次跑步距离（公里）",
                WFAskActionAllowsDecimalNumbers=True, WFAskActionAllowsNegativeNumbers=False)
    begin, finish = date(output(start)), date(output(end))
    summary = tokens("开始 @\n结束 @\n距离 @ 公里", output(begin), output(finish), output(km))
    body = text(tokens('{"provider":"SHORTCUT","timezone":"+08:00","workouts":['
                       '{"type":"RUNNING","start":"@","end":"@","distanceKm":@,'
                       '"source":"OTHER","sourceApp":"IHOMY_MANUAL"}]}',
                       output(begin), output(finish), output(km)))
    confirm = action("alert", WFAlertActionTitle="确认向 ihomy 补录这次跑步？",
                     WFAlertActionMessage=summary, WFAlertActionCancelButtonShown=True)
    request = request_action(token, body)
    result = action("showresult", Text=tokens("@", output(request)))
    return [comment("只补录未导入的跑步。时长按起止时间计算。请勿与导出包重复录入。"),
            start, end, km, begin, finish, *branch(token, [confirm, body, request, result],
                                                  [action("showresult", Text=summary)])]


def build(factory):
    token = text("")
    intro = comment("下方文本留空只预览，填入健康上报令牌后发送至 ihomy.top（东八区）。"
                    "无需写 Bearer。请勿分享填有令牌的版本。")
    question = dict(Category="Parameter", ActionIndex=1, ParameterKey="WFTextActionText",
                    Text="填写 ihomy 健康上报令牌，留空先预览", DefaultValue="")
    return dict(WFWorkflowMinimumClientVersion=900, WFWorkflowMinimumClientVersionString="900",
                WFWorkflowClientVersion="4046.0.2.1.102", WFWorkflowImportQuestions=[question],
                WFWorkflowIcon=dict(WFWorkflowIconStartColor=-12365313, WFWorkflowIconGlyphNumber=61440),
                WFWorkflowTypes=["WFWorkflowTypeShowInSearch"], WFWorkflowInputContentItemClasses=[],
                WFWorkflowOutputContentItemClasses=[], WFWorkflowHasShortcutInputVariables=False,
                WFWorkflowActions=[intro, token, *factory(token)])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path, help="未签名文件的输出目录")
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--only", help="只生成这些类型的查询并默认启用，按空格分隔，按输入顺序上报")
    group.add_argument("--exclude", default=None, help="从指令中移除这些类型的查询，按空格分隔；不指定时移除预设五项")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    exclude = "" if args.only is not None else (DEFAULT_EXCLUDE if args.exclude is None else args.exclude)
    for name, factory in [("ihomy-health", lambda t: health(t, args.only, exclude)), ("ihomy-Run-Manual", workout)]:
        path = args.out / (name + "-unsigned.shortcut")
        path.write_bytes(plistlib.dumps(build(factory), fmt=plistlib.FMT_BINARY))
        print(path)
