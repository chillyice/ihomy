"""两端共用的本地测试身份。只读取模拟数据，不在采集器内创建分享、接受协议或改动账号。"""
import json
from pathlib import Path
import re
from urllib.parse import urlsplit
from urllib.request import build_opener, HTTPRedirectHandler, ProxyHandler, Request


DEFAULT_INSTANCE = Path(__file__).resolve().parents[2] / "data" / "automation"
OWNER = "qa-owner@automation.invalid"


def health_link(shares):
    for item in shares:
        token = item.get("token", "")
        if item.get("cards") == ["steps_7d"] and item.get("includeSensitive") is False and re.fullmatch(r"[a-zA-Z0-9_-]{12,64}", token):
            return "/health/shared/" + token
    raise ValueError("没有找到隔离实例的步数快照，请先执行自动化实例数据准备")


def instance_origin(credentials):
    base = credentials["baseUrl"]
    if not re.fullmatch(r"http://127\.0\.0\.1:[1-9]\d{3,4}", base) or not 1024 <= urlsplit(base).port <= 65535:
        raise ValueError("只允许本机隔离实例的 HTTP 端口")
    if not any(row["email"] == OWNER and row["role"] == "OWNER" for row in credentials["accounts"]):
        raise ValueError("未找到测试家庭")
    return base


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def owner_session(base, credentials, pages):
    if base != instance_origin(credentials):
        raise ValueError("实例端口不同")
    client = build_opener(ProxyHandler({}), NoRedirect())

    def request(path, payload=None, token=None):
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = "Bearer " + token
        body = json.dumps(payload).encode() if payload is not None else None
        with client.open(Request(base + "/api" + path, data=body, headers=headers), timeout=30) as reply:
            result = json.load(reply)
        if result.get("code") != 0:
            raise RuntimeError(f"测试接口 {path} 失败，业务码 {result.get('code')}")
        return result["data"]

    value = request("/auth/login", {
        "email": OWNER, "password": credentials["password"], "captchaCode": credentials["captcha"],
        "captchaId": request("/auth/captcha")["captchaId"],
    })
    user = value["user"]
    if (user.get("id"), user.get("familyId"), user.get("role")) != (73001, 73001, "OWNER"):
        raise ValueError("当前用户与测试家庭不符")
    agreement = request("/store/agreement", token=value["accessToken"])
    if agreement.get("userId") != 73001 or agreement.get("accepted") is not True:
        raise ValueError("请先在隔离实例完成虚构账号的协议用例")
    if "health-shared" in pages:
        pages["health-shared"] = health_link(request("/health/share", token=value["accessToken"]))
    return {"token": value["accessToken"], "refreshToken": value["refreshToken"], "userInfo": json.dumps(user)}
