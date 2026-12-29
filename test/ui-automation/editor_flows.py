"""验证易丢数据的交互。只读本机虚构账号的真实数据，截获页面的所有写请求。"""
import argparse
import io
import zipfile
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import time
from urllib.parse import parse_qs, urlsplit

from android_matrix import MODES, select
from matrix_fixture import DEFAULT_INSTANCE, instance_origin, owner_session
from web_matrix import APPLE_MODES, CONTENT_PROBES, DESKTOP_MODES, error_group, open_browser_context

IMAGE = Path(__file__).resolve().parents[2] / "frontend/src/assets/lighting/window-aperture.png"
COVER = "/files/automation/editor-sample.png"
DIARY_PHOTOS = ["/files/automation/private.png", "/files/automation/circle.png", "/files/automation/family.png", "/files/automation/public.png"]
ROUTES = select("blog-edit,diary-edit,diary-book,album-view,book-new,wish-shopping,cinema-item,share,games-flash,mindmap-edit,health-shared,tools-light-lab,cascade,item,games-mahjong3d,app,settings-profile,games-embed-space-cadet,settings-health,games-huarong,games-2048,games-tetris,games-minesweeper")
ROUTES["settings-health"] = "/settings/health/import"
ROUTES["diary-book"] += "?entry=73004"
MAP_PATH = "/api/mindmap/73001"
DETAILS = {"blog-edit": "/api/blog/73004", "diary-edit": "/api/diary/73004", "cascade": "/api/photo/cascade",
           "item": "/api/item/floor-plan"}


def reply(route, data=None):
    route.fulfill(json={"code": 0, "data": data, "message": "ok"})


class Sandbox:
    def __init__(self, base, label):
        self.base = base
        self.plan_test = label == "item"
        self.install_test = label == "app"
        self.app_loads = 0
        self.profile_test = label == "settings-profile"
        self.profile_reads = set()
        self.wish_test = label == "wish-shopping"
        self.fail_once = "/ruffle/ruffle.js" if label == "games-flash" else DETAILS.get(label)
        self.health_loads = 0
        self.pending = {}
        self.actions = []
        self.errors = []

    def handle(self, route):
        request = route.request
        if not request.url.startswith(self.base + "/"):
            return route.fallback()
        path = urlsplit(request.url).path
        if request.method in ("GET", "HEAD"):
            if self.profile_test and path in ("/api/profile", "/api/profile/label"):
                if path not in self.profile_reads:
                    self.profile_reads.add(path)
                    return route.fulfill(json={"code": 500, "message": "QA unavailable", "data": None})
                if path.endswith("/label"):
                    return reply(route, {"label": "家人", "color": "#C9807A"})
                return reply(route, {"id": 73001, "familyId": 73001, "nickname": "QA owner", "gender": 0,
                                     "avatar": "", "birthday": None, "presenceStatus": "ONLINE"})
            if self.install_test and path == "/api/public/app/latest":
                self.app_loads += 1
                if self.app_loads == 1:
                    return route.fulfill(status=503, json={"code": 503, "message": "QA unavailable"})
                return reply(route, {"version": "V1.23", "url": "/files/app/qa android.apk"})
            if self.install_test and path == "/files/app/qa%20android.apk":
                assert request.method == "HEAD"
                return route.fulfill(status=200, headers={"Content-Length": "15728640"}, body="")
            if self.wish_test and path == "/api/family/share-default":
                assert path not in self.pending
                self.pending[path] = route
                return
            if path.startswith("/api/public/health/share/"):
                self.health_loads += 1
                if self.health_loads == 1:
                    return route.fulfill(status=503, json={"code": 503, "message": "QA unavailable"})
                if self.health_loads == 3:
                    return route.fulfill(json={"code": 404, "message": "QA expired", "data": None})
                return route.fallback()
            if self.plan_test and path == "/api/item/room/list":
                rooms = route.fetch().json()["data"]
                # 地下室有房间，但房子的 floorPlans 尚未录入该层。
                basement = dict(rooms[0], id=73990, name="QA Cellar", floor=-1,
                                geometry=json.dumps([{"x": x, "y": y} for x, y in
                                                    [(-300, 180), (-110, 180), (-110, 800), (-300, 800)]]))
                self.basement = basement
                return reply(route, [*rooms, basement])
            if (self.plan_test and path == DETAILS["item"]
                    and parse_qs(urlsplit(request.url).query).get("floor") == ["-1"]):
                return reply(route, {"rooms": [self.basement], "furnitures": [], "items": [], "scale": 100})
            if path == MAP_PATH:
                family = self.actions.count(("PUT", MAP_PATH)) >= 3
                tree = {"root": {"data": {"text": "早餐"}, "children": [{"data": {"text": "燕麦"}}]}}
                return reply(route, {"id": 73001, "title": "家人的早餐" if family else "早餐脑图",
                                     "updatedAt": "2026-03-01T10:00:03" if family else "2026-03-01T10:00:00",
                                     "data": json.dumps(tree, ensure_ascii=False)})
            if path == self.fail_once:
                self.fail_once = None
                if path == "/ruffle/ruffle.js":
                    return route.fulfill(status=503, content_type="application/javascript", body="")
                # 验证加载失败后必须重试，不能把空表单保存到原记录。
                return route.fulfill(json={"code": 500, "message": "QA unavailable", "data": None})
            if path == COVER:
                return route.fulfill(path=IMAGE, content_type="image/png")
            return route.fallback()
        action = (request.method, path)
        self.actions.append(action)
        editing_book = request.method == "PUT" and path in (
            "/api/book/accounts/73001", "/api/book/budget/73001", "/api/book/recurring/73001")
        if editing_book or path in ("/api/album/73001/photos", *DETAILS.values(), MAP_PATH, "/api/health/ingest", "/api/profile", "/api/profile/label", "/api/member/presence", "/api/wish", "/api/wish/73009/audience", "/api/book", "/api/book/recurring", "/api/file/upload"):
            if path in self.pending:
                self.errors.append("duplicate write")
                return reply(route)
            self.pending[path] = route
            return
        return reply(route)

    def held(self, page, method, path, count=1):
        until = time.monotonic() + 16
        while path not in self.pending and time.monotonic() < until:
            page.wait_for_timeout(50)
        assert self.actions.count((method, path)) == count and path in self.pending, "missing or duplicate write"
        return self.pending.pop(path)


def album_upload(page, sandbox, expect):
    button = page.get_by_role("button", name="上传照片", exact=True)
    expect(button).to_be_visible()
    photo = page.locator(".photo-wrap, .photo-list .rl-thumb").first
    expect(photo).to_be_visible()
    path = "/api/album/73001/photos"
    still = {"name": "weekend.png", "mimeType": "image/png", "buffer": IMAGE.read_bytes()}
    clip = {"name": "weekend.MOV", "mimeType": "video/quicktime", "buffer": b"synthetic"}
    saved = {"id": 73992, "albumId": 73001}

    def choose(files):
        with page.expect_file_chooser() as picker:
            button.click()
        assert picker.value.is_multiple()
        picker.value.set_files(files)

    # 没有静态图的短片不可提交。选回同名照片后，用后端实际返回的归属和 ID 判断成功。
    choose([clip])
    expect(page.locator(".el-message--warning").filter(has_text="同名照片").last).to_be_visible()
    assert ("POST", path) not in sandbox.actions
    other = {**still, "name": "another.png"}
    for index, (files, rows, message) in enumerate((
        ([still], [], "已确认 0 张，共选中 1 张"),
        ([still], [{**saved, "albumId": 73002}], "已确认 0 张，共选中 1 张"),
        ([still, other], [saved, saved], "已确认 1 张，共选中 2 张"),
        ([still, clip], [saved], "上传成功"),
    ), start=1):
        choose(files)
        route = sandbox.held(page, "POST", path, index)
        body = route.request.post_data_buffer
        assert body.count(b'name="files"') == len(files)
        assert all(f["name"].encode() in body for f in files)
        with page.expect_response(lambda r: r.request.method == "GET" and urlsplit(r.url).path == "/api/album/73001"):
            reply(route, rows)
        expected = ".el-message--success" if index == 4 else ".el-message--error"
        expect(page.locator(expected).filter(has_text=message).last).to_be_visible()
        if index < 4:
            expect(page.locator(".el-message--success")).to_have_count(0)
        expect(button).to_be_enabled()
    assert sandbox.actions.count(("POST", path)) == 4
    # 即使登录的是所有者，共享只读详情也不能显示上传入口。
    def shared(route):
        reply(route, {"readOnly": True, "sharedFrom": {"familyName": "QA shared"},
                      "album": {"id": 73001, "name": "QA shared", "visibility": "CIRCLE"},
                      "photos": [{"id": 73001, "albumId": 73001, "url": COVER, "title": "QA photo"}]})
    page.route("**/api/album/73001", shared)
    page.reload(wait_until="domcontentloaded")
    expect(photo).to_be_visible()
    expect(button).to_have_count(0)
    assert sandbox.actions.count(("POST", path)) == 4


def retry_editor(page, label):
    retry, submit = ((".editor-retry", ".form-footer") if label == "blog-edit"
                     else (".diary-retry", ".paper-footer"))
    page.locator(retry).wait_for()
    button = page.locator(submit + " .el-button--primary")
    assert not button.is_visible(), "empty editor exposed"
    with page.expect_response(lambda r: urlsplit(r.url).path == DETAILS[label] and r.request.method == "GET") as result:
        page.locator(retry + " button").click()
    original = result.value.json()["data"]
    button.wait_for()
    assert original["id"] == 73004
    return button, original


def blog(page, sandbox, expect):
    save, original = retry_editor(page, "blog-edit")
    expect(save).to_be_enabled()
    page.locator('.cover-uploader input[type=file]').set_input_files(IMAGE)
    upload = sandbox.held(page, "POST", "/api/file/upload")
    assert save.is_disabled(), "save during image upload"
    reply(upload, {"url": COVER})
    expect(page.locator("img.cover-preview")).to_have_attribute("src", COVER)
    page.locator(".cover-uploader .el-button--danger").click()
    expect(page.locator("img.cover-preview")).to_have_count(0)
    save.click()
    write = sandbox.held(page, "PUT", DETAILS["blog-edit"])
    data = write.request.post_data_json
    assert data["coverImage"] == "" and data["title"] == original["title"].strip()
    assert data["content"] == original["content"] and data["visibility"] == original["visibility"]
    assert save.is_disabled()
    reply(write)


def diary_book(page, sandbox, expect):
    expect(page.locator(".sheet-body .page-text").filter(has_text="QA PRIVATE")).to_be_visible()
    images = page.locator(".diary-photo-grid img")
    if images.count() == 0:
        page.locator(".book-toolbar > button.ghost-btn").last.click()
    expect(images).to_have_count(4)
    assert images.evaluate_all("imgs => imgs.map(i => i.getAttribute('src'))") == DIARY_PHOTOS
    page.wait_for_function("""() => [...document.querySelectorAll('.diary-photo-grid img')]
        .every(img => img.complete && img.naturalWidth > 0 && img.getBoundingClientRect().width > 65)""")


def diary(page, sandbox, expect):
    save, original = retry_editor(page, "diary-edit")
    assert json.loads(original["images"]) == DIARY_PHOTOS
    previews = page.locator(".diary-thumbnail img")
    expect(previews).to_have_count(4)
    expect(page.locator(".page-num")).to_contain_text("2 页")
    photo = page.locator(".diary-photos input[type=file]")
    photo.set_input_files(IMAGE)
    upload = sandbox.held(page, "POST", "/api/file/upload")
    assert save.is_disabled(), "save during diary image upload"
    reply(upload, {"url": COVER})
    expect(previews).to_have_count(5)
    expect(page.locator(".page-num")).to_contain_text("3 页")
    page.locator(".diary-thumbnail button").nth(1).click()
    expect(previews).to_have_count(4)
    expect(page.locator(".page-num")).to_contain_text("2 页")
    retained = [DIARY_PHOTOS[0], *DIARY_PHOTOS[2:], COVER]
    assert previews.evaluate_all("imgs => imgs.map(i => i.getAttribute('src'))") == retained
    page.wait_for_function("""() => [...document.querySelectorAll('.diary-thumbnail img')]
        .every(img => img.complete && img.naturalWidth > 0)""")
    editor = page.locator(".paper-textarea")
    expect(editor).to_have_value(original["content"])
    editor.fill(original["content"] + " · QA")
    toggle = page.locator(".tray-toggle")
    if toggle.is_visible() and not page.locator(".pen-item").first.is_visible():
        toggle.click()
    page.locator(".pen-item").first.click()
    canvas = page.locator(".doodle-live")
    canvas.scroll_into_view_if_needed()
    box = canvas.bounding_box()
    x, y = box["x"] + box["width"] * .33, box["y"] + box["height"] * .40
    page.mouse.move(x, y)
    page.mouse.down()
    page.mouse.move(x + 24, y + 15, steps=4)
    page.mouse.up()
    undo, redo = (page.locator(".doodle-area .ghost-btn").nth(i) for i in range(2))
    if toggle.is_visible() and not undo.is_visible():
        toggle.click()
    expect(undo).to_be_enabled()
    undo.click()
    expect(redo).to_be_enabled()
    redo.click()
    undo.click()
    if toggle.is_visible() and undo.is_visible():
        toggle.click()
    save.click()
    write = sandbox.held(page, "PUT", DETAILS["diary-edit"])
    data = write.request.post_data_json
    assert data["content"] == original["content"] + " · QA" and data["visibility"] == original["visibility"]
    assert json.loads(data["images"]) == retained
    before = json.loads(original.get("doodle") or "{}").get("strokes") or []
    assert json.loads(data["doodle"])["strokes"] == before, "undo failed to restore original strokes"
    reply(write)


def entry(page, sandbox, expect, today, recurring):
    if recurring:
        page.locator(".bc-right").get_by_text("周期账目", exact=True).click()
        row = page.locator(".rc-item, .rc-bar + div .el-table__row").first
        expect(row).to_be_visible()
        expect(row).to_contain_text("通信")
        if page.viewport_size["width"] < 600:
            expect(page.locator(".rc-list")).to_be_visible()
            assert row.evaluate("el => el.scrollWidth <= el.clientWidth + 1")
            assert row.locator(".rc-commands button").evaluate_all(
                "buttons => buttons.length === 3 && buttons.every(b => b.offsetHeight >= 44 && b.offsetWidth >= 44)")
        page.locator(".rc-actions .el-button--primary").click()
    dialog = page.locator(".el-dialog:visible").filter(has=page.locator(".book-money")).last
    money = dialog.locator(".book-money input").first
    expect(money).to_have_value("")
    date = dialog.locator(".el-date-editor input").first
    expect(date).to_have_value(today)
    save = dialog.locator(".el-dialog__footer .el-button--primary")
    path = "/api/book/recurring" if recurring else "/api/book"
    save.click()
    expect(page.locator(".el-message--warning").last).to_be_visible()
    assert ("POST", path) not in sandbox.actions, "empty amount was saved"
    dialog.locator(".book-money .el-input-group__append button").first.click()
    assert float(money.input_value()) == (100 if recurring else 10)
    for invalid in ("19.086", "-9", "1e3", "100000000"):
        money.fill(invalid)
        save.click()
        expect(money).to_have_value(invalid)
        assert ("POST", path) not in sandbox.actions
    money.fill("19.08")
    money.blur()
    save.dblclick()
    write = sandbox.held(page, "POST", path)
    data = write.request.post_data_json
    assert data["amount"] == 19.08 and data["startDate" if recurring else "recordDate"] == today
    assert save.is_disabled()
    reply(write, {"generated": 0} if recurring else None)
    expect(money).not_to_be_visible()
    assert sandbox.actions.count(("POST", path)) == 1
    if recurring:
        # 隔离库预先有一条 68 元的通信模板。写请求在 Sandbox.handle 内截获，页面读回的仍为原数据。
        controls = row.locator(".rc-commands button, td:last-child button")
        expect(controls).to_have_count(3)
        controls.first.click()
        expect(money).to_be_visible()
        assert float(money.input_value()) == 68
        end = dialog.locator(".el-date-editor input").last
        assert end.input_value()
        end.fill("")
        end.press("Enter")
        note = dialog.locator('input[maxlength="200"]')
        expect(note).to_have_value("套餐")
        note.fill("")
        expect(end).to_have_value("")
        save.dblclick()
        edit = sandbox.held(page, "PUT", "/api/book/recurring/73001")
        changes = edit.request.post_data_json
        assert changes["endDate"] is None and changes["remark"] == ""
        assert changes["accountId"] == 73001 and changes["amount"] == 68
        assert save.is_disabled()
        reply(edit, 0)
        expect(money).not_to_be_visible()
        controls.nth(1).click()
        page.wait_for_function("() => !!document.querySelector('.el-message--success')")
        controls.last.click()
        page.locator(".el-message-box__btns .el-button--primary").click()
        until = time.monotonic() + 10
        template = "/api/book/recurring/73001"
        while ("DELETE", template) not in sandbox.actions and time.monotonic() < until:
            page.wait_for_timeout(50)
        assert sandbox.actions.count(("PUT", template + "/enabled")) == 1
        assert sandbox.actions.count(("DELETE", template)) == 1
        manager = page.locator(".el-dialog:visible").filter(has=page.locator(".rc-bar"))
        manager.locator(".el-dialog__footer button").last.click()
        expect(manager).not_to_be_visible()


def account_and_budget(page, sandbox, expect):
    # 同一台设备从账本依次进入两个弹窗，桌面右侧固定操作列，移动端直接点击行内按钮。
    for account, trigger, title, action in (
            (True, ".bs-actions .el-button", "工资卡", "/api/book/accounts/73001"),
            (False, ".budget-head .el-button", "餐饮", "/api/book/budget/73001")):
        page.locator(trigger).click()
        manager = page.locator(".el-dialog:visible").filter(has=page.locator(".acct-bar" if account else ".bdg-bar"))
        row = manager.locator(".book-manager-row, .el-table__row").filter(has_text=title).first
        expect(row).to_be_visible()
        buttons = row.locator(".commands button, td:last-child button")
        expect(buttons).to_have_count(2)
        if page.viewport_size["width"] < 600:
            expect(manager.locator(".book-manager-list")).to_be_visible()
            assert row.evaluate("el => el.scrollWidth <= el.clientWidth + 1")
            assert buttons.evaluate_all("list => list.every(b => b.offsetHeight >= 44 && b.offsetWidth >= 44)")
        buttons.first.click()
        form = page.locator(".el-dialog:visible").filter(has=page.locator(".book-money")).last
        money = form.locator(".book-money input")
        save = form.locator(".el-dialog__footer .el-button--primary")
        expect(money).to_be_visible()
        money.fill("1,23" if account else "-12")
        save.click()
        assert ("PUT", action) not in sandbox.actions
        expect(money).to_have_value("1,23" if account else "-12")
        money.fill("1,002.03" if account else "1150.09")
        if account:
            form.locator(".book-money .el-input-group__append button").click()
            expect(money).to_have_value("-1,002.03")
            for width in (10, 60):
                field = form.locator(f'input[maxlength="{width}"]')
                assert field.input_value()
                field.fill("")
        note = form.locator('input[maxlength="200"]')
        assert note.input_value()
        note.fill(" ")
        save.click()
        write = sandbox.held(page, "PUT", action)
        data = write.request.post_data_json
        assert data["note"] == ""
        if account:
            assert data["initialBalance"] == -1002.03 and data["cardTail"] == "" and data["institution"] == ""
        else:
            assert data["amount"] == 1150.09
        assert save.is_disabled()
        page.keyboard.press("Escape")
        expect(form).to_be_visible()
        write.fulfill(json={"code": 500, "message": "QA unavailable", "data": None})
        expect(save).to_be_enabled()
        expect(money).to_have_value("-1,002.03" if account else "1150.09")
        save.click()
        retry = sandbox.held(page, "PUT", action, 2)
        assert retry.request.post_data_json == data
        if not account:
            # 写已成功，只让管理列表的无月份 GET 失败一次。当月预算应能独立刷新。
            page.route(sandbox.base + "/api/book/budget", lambda route: route.fulfill(
                json={"code": 500, "message": "QA unavailable", "data": None}), times=1)
        reply(retry)
        expect(money).not_to_be_visible()
        if not account:
            refresh = manager.locator(".el-empty button")
            expect(refresh).to_be_visible()
            refresh.click()
            expect(row).to_be_visible()
            assert sandbox.actions.count(("PUT", action)) == 2
        manager.locator(".el-dialog__footer button").last.click()
        expect(manager).not_to_be_visible()


def wish(page, sandbox, expect):
    dialog = page.locator(".el-dialog:visible").filter(has=page.locator(".el-select")).last
    title = dialog.locator(".el-input__inner").first
    tags = dialog.locator(".el-select .el-tag")
    category = dialog.locator(".el-select input").first
    save = dialog.locator(".el-dialog__footer .el-button--primary")
    expect(tags).to_have_count(1)
    expect(tags.first).to_contain_text("购物清单")
    expect(page.locator(".el-select-dropdown:visible")).to_have_count(0)
    title.fill("  周末  ")
    dialog.locator("textarea").fill("  备好行李  ")
    dialog.locator(".el-select__wrapper").click()
    page.locator(".el-select-dropdown__item:visible").get_by_text("数码设备", exact=True).click()
    expect(tags).to_have_count(2)
    tags.last.locator(".el-tag__close").click()
    expect(tags).to_have_count(1)
    if category.get_attribute("aria-expanded") != "true":
        dialog.locator(".el-select__wrapper").click()
    category.fill("旅行")
    page.locator(".el-select-dropdown__item:visible").get_by_text("旅行", exact=True).click()
    title.click()
    expect(tags).to_have_count(2)
    expect(tags.last).to_contain_text("旅行")
    # 验证默认家庭还在加载时不能把空清单保存成亲友圈，也不能替换另一个选项。
    visibility = dialog.locator(".el-radio")
    expect(visibility).to_have_count(4)
    visibility.nth(1).click()
    expect(save).to_be_disabled()
    defaults = sandbox.pending.pop("/api/family/share-default")
    reply(defaults, {"families": [{"familyId": 81, "familyName": "家庭甲"}, {"familyId": 82, "familyName": "家庭乙"}],
                     "targetFamilyIds": [81]})
    families = dialog.locator(".ap-families .el-checkbox")
    expect(families).to_have_count(2)
    expect(families.first.locator("input")).to_be_checked()
    families.first.click()
    families.last.click()
    expect(families.last.locator("input")).to_be_checked()
    # 长分类不可写入。去掉超长项，再直接保存尚未按下回车的输入。
    dialog.locator(".el-select__wrapper").click()
    category.fill("长" * 51)
    category.press("Enter")
    expect(tags).to_have_count(3)
    title.click()
    save.click()
    expect(page.locator(".el-message--warning").last).to_be_visible()
    assert ("POST", "/api/wish") not in sandbox.actions
    tags.last.locator(".el-tag__close").click()
    category.fill("春游，旅行, 春游")
    save.dblclick()
    write = sandbox.held(page, "POST", "/api/wish")
    data = write.request.post_data_json
    assert data["category"] == "购物清单,旅行,春游" and data["visibility"] == "CIRCLE"
    assert data["title"] == "周末" and data["reason"] == "备好行李"
    assert save.is_disabled() and title.is_disabled() and families.last.locator("input").is_disabled()
    reply(write, {"id": 73009})
    audience = sandbox.held(page, "PUT", "/api/wish/73009/audience")
    assert audience.request.post_data_json == {"targetFamilyIds": [82]}
    reply(audience, {"targetCount": 1})
    expect(title).not_to_be_visible()
    assert sandbox.actions.count(("POST", "/api/wish")) == 1


def cinema(page, sandbox, expect):
    play = page.locator(".actions .el-button--primary").first
    with page.expect_response(lambda r: urlsplit(r.url).path == "/api/video/73001/play-url") as response:
        play.click()
    assert response.value.json()["code"] == 0
    player = page.locator("video.player-video")
    expect(player).to_be_visible()
    assert player.evaluate("v => v.controls && v.playsInline && !!v.getAttribute('src')")
    page.keyboard.press("Escape")
    expect(player).not_to_be_visible()


def share(page, sandbox, expect):
    # 该入口是系统分享和网页手动选图的共同落点。只选图、预览，不保存。
    picker = page.locator(".photo-drop input[type=file]")
    picker.wait_for(state="attached")
    picker.focus()
    expect(picker).to_be_focused()
    assert picker.evaluate("el => getComputedStyle(el).opacity === '0' && el.clientHeight >= 44")
    assert page.locator(".photo-drop").evaluate(
        "el => getComputedStyle(el).outlineStyle !== 'none' && el.scrollWidth <= el.clientWidth + 1")
    picker.set_input_files([{"name": f"sample-{n}.png", "mimeType": "image/png", "buffer": b"x"} for n in range(11)])
    expect(page.locator(".el-message--warning").first).to_be_visible()
    expect(picker).to_have_value("")
    expect(page.locator(".share-thumbs")).to_have_count(0)
    with page.expect_file_chooser() as picker_opened:
        picker.click()
    chooser = picker_opened.value
    assert chooser.is_multiple()
    chooser.set_files(IMAGE)
    image = page.locator(".share-thumbs img")
    expect(image).to_be_visible()
    expect(image).to_have_attribute("alt", IMAGE.name)
    page.wait_for_function("() => document.querySelector('.share-thumbs img')?.naturalWidth > 0")
    assert ("POST", "/api/file/upload") not in sandbox.actions


def floor_plan(page, sandbox, expect):
    alert = page.locator(".fp-main [role=alert]")
    expect(alert).to_be_visible()
    expect(page.locator(".fp-edit-btn")).to_be_disabled()
    expect(page.locator(".fp-canvas, .fp-guide")).to_have_count(0)
    with page.expect_response(lambda r: urlsplit(r.url).path == DETAILS["item"] and r.request.method == "GET"):
        alert.get_by_role("button").click()
    expect(page.locator(".fp-edit-btn")).to_be_enabled()
    page.wait_for_function(CONTENT_PROBES["item"])
    if sandbox.form in ("mac", "ipad"):
        # Apple 安装提示有 4 秒延时。保持指针在页内直到延时结束，直接点击最下层。
        page.wait_for_timeout(4500)
        expect(page.locator(".install-prompt")).to_have_count(0)
    touch = sandbox.form not in ("desktop", "mac")
    overview = page.locator(".fp-thumb-map")
    fit = page.locator(".fp-fit")
    # 缩略图为每套房独立保存的可选图层。走真实入口，切层和旋转屏幕后仍应可用。
    toggle = page.locator(".plan-layer-button")
    toggle.tap() if touch else toggle.click()
    panel = page.locator(".plan-layer-pop")
    option = panel.get_by_role("checkbox", name="缩略图", exact=True)
    option.check()
    expect(option).to_be_checked()
    toggle.tap() if touch else toggle.click()
    expect(panel).to_be_hidden()
    expect(overview).to_be_visible()
    for floor in ("-1F", "1F"):
        page.locator(".fp-floors").get_by_text(floor, exact=True).click()
        expect(page.locator(".fp-floor.on")).to_have_text(floor)
        page.wait_for_function(CONTENT_PROBES["item"])
        bounds = page.locator("svg.fp-svg polygon.fp-room").first.bounding_box()
        assert (bounds["height"] > bounds["width"]) == (floor == "-1F")
        if floor == "-1F":
            # 细长的地下室在 SVG 中左右留白。点左侧留白应居中到左墙，不能按整个控件宽度偏移。
            edge = {"x": 20, "y": 45}
            overview.tap(position=edge) if touch else overview.click(position=edge)
            page.wait_for_function("""() => {
                const svg = document.querySelector('.fp-canvas svg.fp-svg')
                const box = svg.getBoundingClientRect()
                const wall = svg.querySelector('polygon.fp-room').getBoundingClientRect().left
                return Math.abs(wall - box.left - box.width / 2) < 3
            }""")
            fit.tap() if touch else fit.click()
            page.wait_for_function(CONTENT_PROBES["item"])
    # 切换楼层后从小地图定位，再按触摸或鼠标命中情况检查复位，不能被聊天浮窗盖住。
    grip = page.locator(".fp-thumb-drag")
    grip.tap() if touch else grip.click()
    expect(overview).to_have_count(0)
    grip.tap() if touch else grip.click()
    expect(overview).to_be_visible()
    point = {"x": 28, "y": 24}
    overview.tap(position=point) if touch else overview.click(position=point)
    page.wait_for_function("() => !(" + CONTENT_PROBES["item"] + ")()")
    assert fit.evaluate("""button => {
        const {left, top, width, height} = button.getBoundingClientRect()
        return [.25, .5, .75].every(f =>
            button.contains(document.elementFromPoint(left + width / 2, top + height * f)))
    }"""), "户型复位键被其他悬浮控件遮挡"
    fit.tap() if touch else fit.click()
    page.wait_for_function(CONTENT_PROBES["item"])
    # 用鼠标拖动时不可误触折叠。键盘仍能独立开关手柄。
    start = grip.bounding_box()
    x, y = start["x"] + start["width"] / 2, start["y"] + start["height"] / 2
    page.mouse.move(x, y)
    page.mouse.down()
    page.mouse.move(x - 30, y + 60, steps=6)
    page.mouse.up()
    expect(overview).to_be_visible()
    end = grip.bounding_box()
    # 矮画布中缩略图可能已经到达纵向下界，水平方向应跟手，纵向不得越过底边。
    assert end["x"] < start["x"] - 20
    canvas = page.locator(".fp-canvas").bounding_box()
    frame = page.locator(".fp-thumb").bounding_box()
    assert frame["y"] + frame["height"] <= canvas["y"] + canvas["height"] + 1
    if canvas["height"] > frame["height"] + 116:
        assert end["y"] > start["y"] + 20
    grip.press("Enter")
    expect(overview).to_have_count(0)
    grip.press("Enter")
    expect(overview).to_be_visible()
    if sandbox.form in ("phone", "iphone"):
        # 手机横向超过 768px 仍有顶栏、底部导航和聊天入口。验证切层、复位不会触发页面滚动。
        portrait = page.viewport_size
        page.set_viewport_size({"width": 844, "height": 390})
        page.wait_for_function(CONTENT_PROBES["item"])
        page.wait_for_function("""() => {
            const box = selector => document.querySelector(selector)?.getBoundingClientRect()
            const top = box('.mobile-header'), bottom = box('.mobile-tabbar'), map = box('.fp-main')
            if (!top || !bottom || !map || map.top < top.bottom - 1 || map.bottom > bottom.top + 1) return false
            const buttons = [...document.querySelectorAll('.fp-fit, .fp-floors .fp-floor')]
            return buttons.length === 3 && buttons.every(button => {
                const b = button.getBoundingClientRect()
                return button.contains(document.elementFromPoint(b.left + b.width / 2, b.top + b.height / 2))
            })
        }""")
        for floor in ("-1F", "1F"):
            page.locator(".fp-floors").get_by_text(floor, exact=True).tap()
            expect(page.locator(".fp-floor.on")).to_have_text(floor)
            page.wait_for_function(CONTENT_PROBES["item"])
        overview.tap(position={"x": 20, "y": 15})
        page.wait_for_function("() => !(" + CONTENT_PROBES["item"] + ")()")
        fit.tap()
        page.wait_for_function(CONTENT_PROBES["item"])
        assert abs(page.evaluate("window.scrollY")) < 2
        # 再手动定位地下室左墙，换层后转回竖屏。自动适配随画布变化，手动视图保留中心和倍率。
        def choose_floor(label):
            page.locator(".fp-floors").get_by_text(label, exact=True).tap()
            expect(page.locator(".fp-floor.on")).to_have_text(label)

        choose_floor("-1F")
        page.wait_for_function(CONTENT_PROBES["item"])
        room = page.locator("svg.fp-svg polygon.fp-room").first
        # 同一几何口径，避免把浏览器返回的墙线描边宽度算进缩放倍率。
        height = room.evaluate("el => el.getBoundingClientRect().height")
        overview.tap(position={"x": 20, "y": 45})
        centered = """height => {
            const svg = document.querySelector('.fp-canvas svg.fp-svg')
            const box = svg?.getBoundingClientRect()
            const wall = svg?.querySelector('polygon.fp-room')?.getBoundingClientRect()
            return wall && !svg.matches('[class*="fp-floor-"]') && Math.abs(wall.left - box.left - box.width / 2) < 3
              && Math.abs(wall.height - height) < 2
        }"""
        page.wait_for_function(centered, arg=height)
        choose_floor("1F")
        page.wait_for_function(CONTENT_PROBES["item"])
        page.set_viewport_size(portrait)
        page.wait_for_function(CONTENT_PROBES["item"])
        choose_floor("-1F")
        page.wait_for_function(centered, arg=height)
        fit.tap()
        page.wait_for_function(CONTENT_PROBES["item"])
        choose_floor("1F")
        page.wait_for_function(CONTENT_PROBES["item"])
    assert not sandbox.actions


def cascade(page, sandbox, expect):
    overlay = page.locator(".pc-overlay")
    alert = overlay.locator(".cascade-empty[role=alert]")
    expect(alert).to_be_visible()
    expect(overlay.locator(".leaf-card")).to_have_count(0)
    with page.expect_response(lambda r: urlsplit(r.url).path == DETAILS["cascade"] and r.request.method == "GET") as result:
        alert.get_by_role("button", name="重试").click()
    assert result.value.ok and len(result.value.json()["data"]) == 4
    page.wait_for_function(CONTENT_PROBES["cascade"])
    # 飘动的卡片不会停在同一坐标，按可见图片中心命中，不能用脚本直接调用组件事件。
    point = page.wait_for_function("""() => {
        for (const image of document.querySelectorAll('.pc-overlay .leaf-card img')) {
            if (!image.complete || !image.naturalWidth) continue;
            const r = image.getBoundingClientRect();
            const x = r.left + r.width / 2, y = r.top + r.height / 2;
            if (y > 65 && y < innerHeight - 20 && document.elementFromPoint(x, y)?.closest('.leaf-card')
                === image.closest('.leaf-card')) return { x, y };
        }
    }""").json_value()
    page.mouse.click(point["x"], point["y"])
    viewer = page.locator(".photo-viewer")
    expect(viewer).to_be_visible()
    expect(viewer.locator(".pv-total")).to_have_text("4")
    page.wait_for_function("""() => {
        const image = document.querySelector('.photo-viewer .pv-photo-frame img');
        return image?.complete && image.naturalWidth > 0 && image.offsetWidth > 0;
    }""")
    viewer.locator("button[title='关闭']").click()
    expect(viewer).to_be_hidden()
    page.wait_for_function(CONTENT_PROBES["cascade"])
    page.emulate_media(reduced_motion="reduce")
    still = overlay.locator(".cascade-stage.still .leaf-card")
    expect(still).to_have_count(4)
    page.wait_for_function(CONTENT_PROBES["cascade"])
    expect(still.first).to_have_css("animation-name", "none")
    still.last.click()
    expect(viewer.locator(".pv-cur")).to_have_text("4")
    viewer.locator("button[title='关闭']").click()
    expect(viewer).to_be_hidden()
    page.emulate_media(reduced_motion="no-preference")
    expect(overlay.locator(".cascade-stage.still")).to_have_count(0)
    page.wait_for_function(CONTENT_PROBES["cascade"])
    overlay.locator(".pc-close").click()
    expect(overlay).to_be_hidden()


def check_board(page, label, covered):
    probe = CONTENT_PROBES[label]
    page.wait_for_function(probe, timeout=30000)
    # 模拟遮住关键操作的悬浮层。壳、路由、文字仍在，此时不得报告可玩。
    page.locator(covered).evaluate("""el => {
        const r = el.getBoundingClientRect()
        const cover = document.createElement('div')
        cover.id = 'qa-board-cover'
        Object.assign(cover.style, { position: 'fixed', inset: 'auto', zIndex: '2147483000',
            left: r.left + 'px', top: r.top + 'px', width: r.width + 'px', height: r.height + 'px' })
        document.body.append(cover)
    }""")
    try:
        assert not page.evaluate(probe)
    finally:
        page.locator("#qa-board-cover").evaluate("el => el.remove()")
    page.wait_for_function(probe)


def slide_puzzle(page, sandbox, expect):
    check_board(page, "games-huarong", ".hr-actions button:last-child")
    count = page.locator(".hr-stats dd").first
    buttons = page.locator(".hr-actions button")
    original = page.locator(".hr-chapter h2").inner_text()
    page.locator(".hr-choose").click()
    page.locator(".hr-level").nth(1).click()
    expect(page.locator(".hr-chapter h2")).not_to_have_text(original)
    page.locator(".hr-choose").click()
    page.locator(".hr-level").first.click()
    expect(page.locator(".hr-chapter h2")).to_have_text(original)
    piece = page.locator(".hr-grid .hr-piece.free").first
    touch = sandbox.form not in ("desktop", "mac")
    piece.tap() if touch else piece.click()
    target = page.locator(".hr-grid .hr-target").first
    target.tap() if touch else target.click()
    expect(count).to_have_text("1")
    buttons.first.click()
    expect(count).to_have_text("0")
    buttons.nth(1).click()
    expect(count).to_have_text("1")
    page.reload(wait_until="domcontentloaded")
    expect(count).to_have_text("1")
    buttons.first.click()
    buttons.nth(2).click()
    # 演示要能前进，退出演示要回到用户自己的局面。
    seek = page.locator(".hr-demo input")
    expect(seek).to_be_visible()
    page.wait_for_function("() => Number(document.querySelector('.hr-demo input')?.value) > 0")
    page.locator(".hr-transport button").last.click()
    expect(count).to_have_text("0")
    for step in range(1, 5):
        buttons.last.click()
        expect(page.locator(".hr-objective.is-hint")).to_be_visible()
        buttons.last.click()
        expect(count).to_have_text(str(step))
    expect(page.locator(".hr-finish")).to_be_visible()
    expect(page.locator(".hr-stats dd").last).to_have_text("4")


def game_chat(page, sandbox, expect):
    # 标题内的聊天入口不可遮挡棋盘。轻触展开再收起时，游戏区高度和用户的浮窗偏好都不应变化。
    ball = page.locator(".gs-chat-slot .chat-float-ball")
    expect(ball).to_be_visible()
    area = page.locator(".gs-body")
    before = area.bounding_box()
    button = ball.bounding_box()
    assert button["x"] >= 0 and button["x"] + button["width"] <= page.viewport_size["width"] + 1
    assert (button["y"] + button["height"] <= before["y"] + 1 or
            button["x"] + button["width"] <= before["x"] + 1)
    ball.tap() if sandbox.form not in ("desktop", "mac") else ball.click()
    close = page.locator(".float-head-actions .el-button:visible").last
    expect(close).to_be_visible()
    assert abs(area.bounding_box()["height"] - before["height"]) < 2
    close.click()
    expect(ball).to_be_visible()


def falling_blocks(page, sandbox, expect):
    # 验证 200 个格子、暂存、一次落定及暂停后恢复。随机出块不参与断言。
    board = page.locator(".tt-board")
    pad = page.locator(".tt-pad")
    expect(board).to_be_visible()
    expect(board.locator(".tt-cell")).to_have_count(200)
    buttons = pad.locator("button")
    expect(buttons).to_have_count(6)
    assert pad.evaluate("""el => {
        const board = document.querySelector('.tt-board-wrap').getBoundingClientRect()
        return [...el.querySelectorAll('button')].every(b => {
            const r = b.getBoundingClientRect()
            return r.width > 0 && r.height > 0 && (board.bottom <= r.top + 1 || board.right <= r.left + 1) &&
                b.contains(document.elementFromPoint(r.left+r.width/2, r.top+r.height/2))
        })
    }""")
    # 桌面复制快捷键与输入法确认不可触发暂存和落定。
    key = "ihomy:games:tetris:state:v1"
    page.keyboard.press("Control+c")
    assert page.evaluate("""() => document.dispatchEvent(new KeyboardEvent('keydown', {
        key: ' ', isComposing: true, cancelable: true }))""")
    first = page.locator(".tt-box").first
    tile = first.locator('.tt-mini-cell[class*=" tt-"]')
    expect(tile).to_have_count(0)
    buttons.last.click()
    expect(tile).to_have_count(4)
    pad.locator(".tt-drop").click()
    pause = page.locator(".tt-meta-actions button:visible, .tt-shell .gs-actions button:visible").first
    pause.click()
    expect(page.locator(".tt-overlay")).to_be_visible()
    saved = page.evaluate("k => JSON.parse(localStorage[k])", key)
    assert saved["paused"] and saved["game"]["hold"] and saved["game"]["clearSeq"] >= 1
    page.reload(wait_until="domcontentloaded")
    expect(page.locator(".tt-overlay")).to_be_visible()
    expect(tile).to_have_count(4)
    page.locator(".tt-overlay button").click()
    expect(page.locator(".tt-overlay")).not_to_be_visible()


def compact_game_header(browser, mode, label, session, sandbox):
    if sandbox.form not in ("phone", "iphone"):
        return
    # 窗口处于最大化等状态时，部分 Chromium 不能原地调整尺寸。用独立的小屏会话检查页头。
    ctx = open_browser_context(browser, sandbox.base, mode, "warm", session, view={"width": 320, "height": 568})
    try:
        page = ctx.new_page()
        page.route("**/*", sandbox.handle)
        page.on("pageerror", lambda e: sandbox.errors.append(error_group(e)))
        page.goto(sandbox.base + ROUTES[label], wait_until="domcontentloaded")
        geometry = """() => {
            const names = ['.gs-back', '.gs-title', '.gs-title-extra .el-select', '.gs-new-game', '.gs-rules', '.chat-float-ball.in-toolbar']
            const parts = names.map(s => document.querySelector('.gs-head ' + s))
            const rects = parts.map(e => e?.getBoundingClientRect())
            const boxes = rects.map((r, i) => {
                if (!r?.width || !r.height) return null
                const e = parts[i]
                const hit = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2)
                return {x:r.x, y:r.y, w:r.width, h:r.height, hit:e.contains(hit),
                    fits:i !== 1 || e.scrollWidth <= e.clientWidth + 1}
            })
            // 标题本身比按钮矮，对齐按中心线比较。其余控件仍检查实际点击落点。
            const ok = innerWidth === 320 && boxes.every((b, i) => b && b.fits && (i === 1 || b.hit)
                && b.x >= 0 && b.x + b.w <= innerWidth
                && Math.abs(b.y + b.h / 2 - boxes[0].y - boxes[0].h / 2) <= 3
                && (!i || b.x >= boxes[i - 1].x + boxes[i - 1].w))
            return {ok, width:innerWidth, boxes}
        }"""
        try:
            # 独立小屏会话需要冷加载路由。先等字体和按钮可见，再给布局单独的 6 秒。
            page.wait_for_function("""() => document.fonts.status === 'loaded' &&
                document.querySelector('.gs-head .chat-float-ball.in-toolbar')?.offsetWidth > 0""",
                polling=100, timeout=30000)
            page.wait_for_function("() => (" + geometry + ")().ok", polling=100, timeout=6000)
        except Exception:
            print(mode, label, "compact header", page.evaluate(geometry), flush=True)
            raise
    finally:
        ctx.close()


def mine_field(page, sandbox, expect):
    cells = page.locator(".ms-board .ms-cell")
    expect(cells).to_have_count(81)
    flag = page.locator(".ms-meta-actions button:visible, .ms-flag-side:visible, .ms-flag-btn:visible")
    expect(flag).to_have_count(1)
    flag.click()
    expect(flag).to_have_attribute("aria-pressed", "true")
    cells.first.click()
    expect(page.locator(".ms-cell.flag")).to_have_count(1)
    expect(page.locator(".ms-cell.open")).to_have_count(0)
    cells.first.click()
    expect(page.locator(".ms-cell.flag")).to_have_count(0)
    flag.click()
    cells.nth(40).click()
    expect(page.locator(".ms-cell.open").first).to_be_visible()
    expect(page.locator(".ms-cell.boom")).to_have_count(0)
    for option, total in ((1, 256), (2, 480), (0, 81)):
        page.locator(".ms-level").click()
        page.locator(".el-select-dropdown__item:visible").nth(option).click()
        expect(cells).to_have_count(total)
        expect(page.locator(".ms-cell.open, .ms-cell.flag")).to_have_count(0)
        expect(flag).to_have_attribute("aria-pressed", "false")
        # 困难档在窄屏可横向滚动，最后一格也必须能定位和点击。
        cells.last.click(trial=True)


def number_tiles(page, sandbox, expect):
    check_board(page, "games-2048", ".bf-shell .gs-new-game")
    game_chat(page, sandbox, expect)
    key = "ihomy:games:2048:state:v1"

    def state():
        return page.evaluate("key => JSON.parse(localStorage.getItem(key))", key)

    def layout(saved):
        return sorted((t["row"], t["col"], t["value"]) for t in saved["tiles"])

    start = state()
    assert len(start["tiles"]) == 2 and start["score"] == 0
    left = any(t["col"] >= 2 for t in start["tiles"])
    arrow = "ArrowLeft" if left else "ArrowRight"
    page.locator(".gs-rules").click()
    rules = page.locator(".gs-rules-dialog")
    expect(rules).to_be_visible()
    page.keyboard.press(arrow)
    assert state() == start
    rules.locator(".el-dialog__footer button").click()
    expect(rules).not_to_be_visible()
    board = page.locator(".bf-board")
    # 多指和系统打断都不能落子。组合键交还浏览器。
    accepted = board.evaluate("""(el, left) => {
        const send = (type, id, x) => el.dispatchEvent(new PointerEvent(type, {
            bubbles: true, pointerId: id, pointerType: 'touch', isPrimary: id === 1,
            clientX: x, clientY: 72, button: 0 }))
        send('pointerdown', 1, 120)
        send('pointercancel', 1, 120)
        send('pointerup', 1, left ? 40 : 200)
        send('pointerdown', 1, 120)
        send('pointerdown', 2, 100)
        send('pointerup', 2, 50)
        send('pointerup', 1, left ? 40 : 200)
        return el.dispatchEvent(new KeyboardEvent('keydown', {
            bubbles: true, cancelable: true, key: left ? 'a' : 'd', metaKey: true }))
    }""", left)
    assert accepted and state() == start
    page.keyboard.press(arrow)
    assert layout(state()) != layout(start)
    # 横屏时撤销在左栏，棋盘上方的竖屏按钮仍保留在 DOM。
    undo = page.locator(".bf-meta-actions button:visible, .bf-shell .gs-actions button:visible")
    expect(undo).to_be_enabled()
    undo.click()
    assert state() == start
    box = board.bounding_box()
    x, y = box["x"] + box["width"] / 2, box["y"] + box["height"] / 2
    page.mouse.move(x, y)
    page.mouse.down()
    page.mouse.move(x + (-70 if left else 70), y, steps=6)
    page.mouse.up()
    moved = state()
    assert layout(moved) != layout(start)
    page.reload(wait_until="domcontentloaded")
    page.wait_for_function(CONTENT_PROBES["games-2048"])
    assert state() == moved
    # 不同规格独立保存，换回四列后恢复旧局。
    for n in (8, 4):
        page.locator(".bf-size-select").click()
        page.locator(".el-select-dropdown__item:visible").get_by_text(f"{n}×{n}", exact=True).click()
        expect(page.locator(".bf-slot")).to_have_count(n * n)
        page.wait_for_function(CONTENT_PROBES["games-2048"])
    assert state() == moved


def mahjong3d(page, sandbox, expect):
    page.wait_for_function(CONTENT_PROBES["games-mahjong3d"])
    cover = page.locator(".m3-shell .m3-cover")
    selected = cover.locator("button.rules-option").last
    selected.click()
    expect(selected).to_have_attribute("aria-checked", "true")
    # 模拟 WebGL 初始化失败，必须留在规则页且保留设置，重试时再使用真实渲染上下文。
    page.evaluate("""() => {
        const proto = HTMLCanvasElement.prototype
        const original = proto.getContext
        window.restoreContext = () => { proto.getContext = original; delete window.restoreContext }
        proto.getContext = function(kind, ...args) {
            return kind.includes('webgl') ? null : original.call(this, kind, ...args)
        }
    }""")
    start = cover.locator("button.m3-start")
    start.click()
    expect(cover.locator("[role=alert]")).to_be_visible()
    expect(selected).to_have_attribute("aria-checked", "true")
    expect(page.locator(".m3-stage canvas")).to_have_count(0)
    page.evaluate("window.restoreContext()")
    start.click()
    page.wait_for_function("""() => {
        const stage = document.querySelector('.m3-stage')
        const stats = stage?.__mahjong3dTable?.stats()
        const canvas = stage?.querySelector('canvas')
        return stats && !stats.loopError && stats.frames > 0 && stats.handMeshes >= 13 &&
          stats.triangles > 0 && canvas?.width > 100 && !canvas.getContext('webgl2').isContextLost()
    }""", timeout=70000)
    expect(page.locator(".m3-stage canvas")).to_have_count(1)
    previous = page.evaluate("document.querySelector('.m3-stage').__mahjong3dTable.stats().frames")
    page.locator("button.m3-view").click()
    page.wait_for_function("""last => {
        const table = document.querySelector('.m3-stage').__mahjong3dTable
        return table.getView() === 'top' && !table.stats().loopError && table.stats().frames > last
    }""", arg=previous)


def delay_webgl(page):
    # WKWebView 首次进入页面时可能不止一次拿不到渲染上下文。只模拟图形资源尚未就绪，不替代真实绘制。
    page.add_init_script("""(() => {
        const proto = HTMLCanvasElement.prototype
        const original = proto.getContext
        let rejected = 0
        proto.getContext = function(kind, ...args) {
            if (kind === 'webgl2' && this.classList.contains('lab-renderer') && rejected < 2) {
                window.rejectedScenes = ++rejected
                if (rejected === 2) proto.getContext = original
                return null
            }
            return original.call(this, kind, ...args)
        }
    })()""")


def light_lab(page, sandbox, expect):
    page.wait_for_function(CONTENT_PROBES["tools-light-lab"], timeout=80000)
    assert page.evaluate("window.rejectedScenes") == 2
    hud = page.locator(".light-lab .hud")
    hud.locator("input[max='90']").fill("28")
    canvas = page.locator(".light-lab-canvas canvas")
    # 有扩展时让驱动丢失上下文；没有扩展的环境也要验证浏览器派发事件后的恢复路径。
    driver = canvas.evaluate("""node => {
        node.dataset.first = 'true'
        const gl = node.getContext('webgl2')
        if (!gl || gl.isContextLost()) throw Error('missing context')
        const loss = gl.getExtension('WEBGL_lose_context')
        if (loss) { loss.loseContext(); return true }
        node.dispatchEvent(new Event('webglcontextlost', {cancelable: true}))
        return false
    }""")
    expect(page.locator("canvas[data-first]")).to_have_count(0)
    page.wait_for_function(CONTENT_PROBES["tools-light-lab"], timeout=80000)
    expect(canvas).to_have_count(1)
    assert canvas.evaluate("node => node.getContext('webgl2')?.isContextLost() === false")
    expect(hud.locator("input[max='90']")).to_have_value("28")
    hud.locator(".hud-seg").first.locator("button").last.click()
    expect(hud.locator(".hud-coords")).to_be_visible()
    hud.locator("button.hud-back").click()
    page.wait_for_function("""() => location.pathname === '/settings' &&
        new URLSearchParams(location.search).get('tab') === 'appearance' && !document.querySelector('.light-lab')""")
    print("Light Lab context recovery", "driver" if driver else "event", flush=True)


def health_import(page, sandbox, expect):
    # 虚构 2001 天的步数，预览 / 暂停 / 失败 / 重试均不向实例写入。
    body = ['<HealthData locale="zh_CN">']
    for index in range(2001):
        day = (datetime(2019, 1, 1) + timedelta(days=index)).date().isoformat()
        body.append(f'<Record type="HKQuantityTypeIdentifierStepCount" sourceName="我的手表" unit="count" '
                    f'startDate="{day} 08:00:00 +0800" endDate="{day} 09:00:00 +0800" value="{index+1}"/>')
    xml = ("\n".join(body) + "\n</HealthData>").encode("utf-8")
    compressed = io.BytesIO()
    with zipfile.ZipFile(compressed, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("apple_health_export/other.xml", "<unrelated/>")
        archive.writestr("apple_health_export/导出.xml", xml)
    card = page.locator(".health-import")
    choose = card.get_by_role("button", name="选择导出包", exact=True)
    start = card.get_by_role("button", name="开始导入", exact=True)
    retry = card.get_by_role("button", name="重试", exact=True)
    path = "/api/health/ingest"

    def select_file(data, name):
        with page.expect_file_chooser() as picker:
            choose.click()
        picker.value.set_files({"name": name, "mimeType": "application/zip" if name.endswith(".zip") else "text/xml",
                                "buffer": data})

    expect(choose).to_be_enabled()
    expect(card.locator("input[type=file]")).to_have_attribute("accept", ".zip,.xml")
    expect(card.locator(".shortcut-hint")).to_have_count(0)
    select_file(xml[:-13], "incomplete.xml")
    expect(page.get_by_text("文件内容不完整", exact=False)).to_be_visible()
    expect(start).to_have_count(0)
    select_file(xml, "导出文件.xml")
    expect(card).to_have_attribute("data-import-phase", "plan")
    expect(card).to_contain_text("样本 2001 行")
    card.get_by_role("button", name="取消", exact=True).click()
    expect(start).to_have_count(0)
    select_file(compressed.getvalue(), "导出文件.zip")
    expect(card).to_have_attribute("data-import-phase", "plan")
    expect(card).to_contain_text("样本 2001 行")
    assert not sandbox.actions
    assert card.evaluate("(e) => e.scrollWidth <= e.clientWidth+1")
    start.click()
    batch1 = sandbox.held(page, "POST", path)
    first = batch1.request.post_data_json
    assert first["provider"] == "SHORTCUT" and len(first["samples"]) == 1000
    card.get_by_role("button", name="暂停后续批次").click()
    reply(batch1, {"accepted": 1000})
    expect(card).to_contain_text("已暂停")
    expect(card).to_contain_text("剩余 2 批")
    assert sandbox.actions == [("POST", path)]
    retry.click()
    batch2 = sandbox.held(page, "POST", path, 2)
    second = batch2.request.post_data_json
    assert len(second["samples"]) == 1000 and first["samples"] != second["samples"]
    batch2.fulfill(json={"code": 500, "message": "QA unavailable", "data": None})
    expect(retry).to_be_visible()
    retry.click()
    repeat = sandbox.held(page, "POST", path, 3)
    assert repeat.request.post_data_json == second
    reply(repeat, {"accepted": 1000})
    batch3 = sandbox.held(page, "POST", path, 4)
    last = batch3.request.post_data_json
    assert len(last["samples"]) == 1
    assert len({s["date"] for b in (first, second, last) for s in b["samples"]}) == 2001
    reply(batch3, {"accepted": 1})
    expect(card).to_contain_text("接收 2001")
    expect(card).to_contain_text("导入完成")
    expect(card.locator(".el-alert")).to_have_count(0)
    expect(page.locator(".el-message--error")).to_have_count(0)
    expect(card.get_by_role("link")).to_have_count(0)
    select_file(xml, "export.xml")
    expect(card).to_have_attribute("data-import-phase", "plan")
    start.click()
    cancelled = sandbox.held(page, "POST", path, 5)
    page.evaluate("window.dispatchEvent(new Event('ihomy-close-health-import'))")
    expect(card).to_have_attribute("data-import-phase", "idle")
    reply(cancelled, {"accepted": 1000})
    expect(card.locator(".import-file, .result-row")).to_have_count(0)
    expect(choose).to_be_enabled()
    assert sandbox.actions == [("POST", path)] * 5 and not sandbox.pending
    assert page.evaluate("() => !localStorage.token && !localStorage.refreshToken")


def health_share(page, sandbox, expect):
    alert = page.locator(".shared-page [role=alert]")
    expect(alert).to_contain_text("暂时无法打开健康报表")
    expect(alert).not_to_contain_text("已过期")
    alert.get_by_role("button", name="重试").click()
    expect(page.locator(".shared-head")).to_contain_text("QA owner")
    expect(alert).to_have_count(0)
    page.reload(wait_until="domcontentloaded")
    expect(alert).to_contain_text("这份报告已过期或已被删除")
    expect(alert.get_by_role("button", name="重试")).to_have_count(0)
    expect(page.locator(".shared-head")).to_have_count(0)
    assert sandbox.health_loads == 3


def flash(page, sandbox, expect):
    retry = page.locator(".flash-status.error button")
    expect(retry).to_be_visible()
    assert sandbox.fail_once is None
    expect(page.locator(".flash-stage-inner > *")).to_have_count(0)
    retry.click()
    page.wait_for_function(CONTENT_PROBES["games-flash"], timeout=80000)
    expect(page.locator(".flash-stage-inner > *")).to_have_count(1)
    expect(retry).to_have_count(0)


def mindmap(page, sandbox, expect):
    """单纯阅读不回写，显式保存携带版本，协作冲突和退出都保留用户的修改。"""
    action = ("PUT", MAP_PATH)
    page.wait_for_function(CONTENT_PROBES["mindmap-edit"])
    expect(page.locator(".mm-canvas[inert]")).to_have_count(0)
    expect(page.locator(".mm-title-text")).to_have_text("早餐脑图")

    def rename(title):
        page.locator(".mm-title").click()
        dialog = page.locator(".el-message-box:visible")
        dialog.locator("input").fill(title)
        dialog.locator(".el-button--primary").click()
        expect(page.locator(".mm-title-text")).to_have_text(title)

    # 等过 1.5 秒自动保存周期，同时覆盖纯文本首次被富文本插件转成段落的情况。
    page.locator(".mm-right > button.is-circle").first.click()
    page.wait_for_timeout(2100)
    assert action not in sandbox.actions
    expect(page.locator(".mm-save-state.saved")).to_be_visible()
    page.locator(".mm-save > button.el-button--primary").click()
    first = sandbox.held(page, *action)
    assert first.request.post_data_json["baseUpdatedAt"] == "2026-03-01T10:00:00"
    await_title = "早餐的新名字"
    rename(await_title)
    assert sandbox.actions.count(action) == 1
    reply(first, {"updatedAt": "2026-03-01T10:00:01"})
    second = sandbox.held(page, *action, count=2)
    sent = second.request.post_data_json
    assert sent["title"] == await_title and sent["baseUpdatedAt"] == "2026-03-01T10:00:01"
    reply(second, {"updatedAt": "2026-03-01T10:00:02"})
    expect(page.locator(".mm-save-state.saved")).to_be_visible()

    rename("冲突草稿")
    conflict = sandbox.held(page, *action, count=3)
    conflict.fulfill(json={"code": 409, "message": "QA conflict"})
    page.get_by_role("button", name="加载家人的版本", exact=True).click()
    expect(page.locator(".mm-title-text")).to_have_text("家人的早餐")
    page.wait_for_timeout(2100)
    assert sandbox.actions.count(action) == 3
    expect(page.locator(".mm-save-state.saved")).to_be_visible()

    # 保存尚未返回时点击返回，不能销毁编辑器或重复写一次。
    rename("退出前的修改")
    pending = sandbox.held(page, *action, count=4)
    assert pending.request.post_data_json["baseUpdatedAt"] == "2026-03-01T10:00:03"
    # 桌面返回列表，手机通过底栏离开，二者都必须等当前保存完成后才退出。
    back = page.locator(".mm-topbar > button.desktop-hint")
    if back.is_visible():
        back.click()
    else:
        page.locator('.mobile-tabbar button[data-home="true"]').tap()
    page.wait_for_timeout(160)
    expect(page.locator(".mm-title-text")).to_have_text("退出前的修改")
    reply(pending, {"updatedAt": "2026-03-01T10:00:04"})
    expect(page.locator(".mm-topbar")).to_have_count(0)
    assert sandbox.actions.count(action) == 4


def embedded_display(page, sandbox, expect):
    # 仅验证页面容器和重建策略。独立的逐页用例加载实际引擎，此处用同源静态画布精确注入丢失事件。
    probe = CONTENT_PROBES["games-embed-space-cadet"]
    # 不支持 Web Audio 的环境会报告 calledRun，却没有一帧内容。阻止空画布误报和复制临时参数。
    expect(page.locator(".wg-cover [role=alert]")).to_contain_text("Web Audio")
    assert not page.evaluate(probe)
    page.evaluate("""() => {
        history.replaceState(null, '', location.pathname + '?via=testing#transient')
        Object.defineProperty(navigator, 'clipboard', {configurable: true, value: {
            writeText: async text => { window.qaCopiedLink = text }
        }})
    }""")
    page.locator(".wg-cover").get_by_role("button", name="复制链接").click()
    assert page.evaluate("() => window.qaCopiedLink === location.origin + location.pathname")
    page.locator(".wg-cover").get_by_role("button", name="重试").click()
    page.wait_for_function(probe)
    frame = page.frame_locator(".wg-frame")
    canvas = frame.locator("canvas")
    counter = lambda: int(canvas.get_attribute("data-instance"))
    lose = """e => e.dispatchEvent(new Event('webglcontextlost', {cancelable: true}))"""
    assert counter() == 1
    canvas.evaluate(lose)
    page.wait_for_function("""() =>
        document.querySelector('.wg-frame')?.contentDocument?.querySelector('canvas')?.dataset.instance === '2'""")
    page.wait_for_function(probe)
    canvas.click()
    canvas.evaluate(lose)
    expect(page.locator(".wg-cover [role=alert]")).to_contain_text("重置")
    # 已经有真实点击，等待超过首次重试延迟后仍须保持原实例。
    page.wait_for_timeout(1750)
    assert counter() == 2
    page.locator(".wg-cover").get_by_role("button", name="重试").click()
    page.wait_for_function(probe)
    # 第三次加载明确失败，页面应当在没有进一步点击的情况下自动恢复。
    assert counter() == 4


def profile(page, sandbox, expect):
    form = page.locator(".profile-form")
    save = form.locator(".form-footer .el-button--primary")
    expect(form.get_by_role("alert")).to_contain_text("个人资料加载失败")
    expect(save).to_have_count(0)
    form.get_by_role("button", name="重试").click()
    name = form.locator('input[autocomplete=nickname]')
    expect(name).to_have_value("QA owner")
    name.fill("  小禾  ")
    expect(form.get_by_role("alert")).to_contain_text("身份标签")
    form.get_by_role("button", name="重试").click()
    expect(form.locator(".label-row")).to_contain_text("家人")
    expect(name).to_have_value("  小禾  ")

    # 状态失败回滚，不影响待保存的昵称。资料保存时不能回写旧状态和家庭。
    form.locator(".el-radio").filter(has_text="忙碌").click()
    change = sandbox.held(page, "PUT", "/api/member/presence")
    assert change.request.post_data_json["status"] == "BUSY"
    assert save.is_disabled()
    change.fulfill(json={"code": 500, "message": "QA offline", "data": None})
    expect(form.locator(".el-radio.is-checked").filter(has_text="在线")).to_be_visible()

    # 本机构造横图，验证窄屏展示、取消不上传与确认仅上传方形 PNG。
    # WebKit 对拦截的 multipart 请求不一定回传文件内容。直接核对浏览器实际提交的 File。
    page.evaluate("""() => {
        const original = FormData.prototype.append
        window.qaAvatarFiles = []
        FormData.prototype.append = function(...args) {
            const result = original.apply(this, args)
            if (args[0] === 'file' && args[1] instanceof File) window.qaAvatarFiles.push(args[1])
            return result
        }
    }""")
    picker = form.locator(".upload-row input[type=file]")
    dialog = page.locator(".el-dialog").filter(has=page.locator(".cropper-box"))
    for accept in (False, True):
        picker.evaluate("""async input=>{
          const canvas=document.createElement('canvas')
          canvas.width=1200;canvas.height=600
          const ctx=canvas.getContext('2d')
          ctx.fillStyle='#A4B18B';ctx.fillRect(0,0,1200,600)
          const data=new DataTransfer()
          data.items.add(new File([await new Promise(r=>canvas.toBlob(r))],'test.png',{type:'image/png'}))
          input.files=data.files;input.dispatchEvent(new Event('change',{bubbles:true}))
        }""")
        expect(dialog.locator(".zoom-value")).to_have_text("100%")
        assert dialog.locator(".cropper-box").evaluate("""e=>{
          const b=e.getBoundingClientRect(), d=e.closest('.el-dialog__body').getBoundingClientRect()
          return b.left>=d.left-1&&b.right<=d.right+1&&b.width>100&&b.height>50
        }""")
        if not accept:
            dialog.get_by_role("button", name="取消").click()
            expect(page.locator(".cropper-box")).to_have_count(0)
            assert ("POST", "/api/file/upload") not in sandbox.actions
    dialog.locator(".el-slider__runway").click(position={"x": 40, "y": 2})
    expect(dialog.locator(".zoom-value")).not_to_have_text("100%")
    dialog.locator(".el-button--primary").click()
    upload = sandbox.held(page, "POST", "/api/file/upload")
    assert save.is_disabled()
    mime, header = page.evaluate("""async () => {
        if (window.qaAvatarFiles.length !== 1) throw new Error('unexpected avatar count')
        const file = window.qaAvatarFiles[0]
        return [file.type, [...new Uint8Array(await file.slice(0, 24).arrayBuffer())]]
    }""")
    raw = bytes(header)
    assert mime == "image/png" and raw.startswith(b"\x89PNG\r\n\x1a\n")
    assert [int.from_bytes(raw[i:i + 4], "big") for i in [16, 20]] == [256, 256]
    if upload.request.post_data_buffer and b"\x89PNG" in upload.request.post_data_buffer:
        assert raw in upload.request.post_data_buffer
    reply(upload, {"url": COVER})
    expect(form.locator(".avatar-preview")).to_be_visible()
    form.locator(".upload-row .el-button").click()
    expect(form.locator(".avatar-preview")).to_have_count(0)

    form.locator(".label-row .el-button--danger").click()
    remove = sandbox.held(page, "DELETE", "/api/profile/label")
    remove.fulfill(json={"code": 500, "message": "QA offline", "data": None})
    expect(form.locator(".label-row")).to_contain_text("家人")
    form.locator(".label-row button").filter(has_text="新建标签").click()
    custom = page.locator(".el-dialog").filter(has_text="新建标签")
    custom.locator("input").fill("春游")
    custom.locator(".el-button--primary").click()
    expect(form.locator(".label-row")).to_contain_text("春游")
    save.click()
    update = sandbox.held(page, "PUT", "/api/profile")
    assert update.request.post_data_json == {"nickname": "小禾", "avatar": "", "birthday": None, "gender": 0}
    assert save.is_disabled()
    reply(update, {"id": 73001, **update.request.post_data_json})
    label = sandbox.held(page, "PUT", "/api/profile/label")
    assert label.request.post_data_json == {"label": "春游", "color": "#C9807A"}
    label.fulfill(json={"code": 500, "message": "QA offline", "data": None})
    expect(page.locator(".el-message--warning").filter(has_text="身份标签未保存")).to_be_visible()
    expect(name).to_have_value("小禾")
    expect(form.locator(".label-row")).to_contain_text("春游")


def install(page, sandbox, expect):
    apple = sandbox.form in ("mac", "iphone", "ipad")
    link = page.locator('.login-links a[href="/app"]')
    expect(link).to_have_text("获取 App" if apple else "安卓客户端下载")
    link.click()
    expect(page).to_have_url(sandbox.base + "/app")
    intro = page.locator(".app-apple")
    toggle = page.locator(".app-android > summary")
    if apple:
        mac = sandbox.form == "mac"
        expect(intro).to_have_attribute("data-platform", "mac" if mac else "ios")
        expect(intro).to_contain_text("添加到程序坞" if mac else "添加到主屏幕")
        if not mac:
            expect(intro).to_contain_text("TestFlight")
        expect(toggle).to_be_visible()
        expect(page.locator(".app-hero")).to_be_hidden()
        assert sandbox.app_loads == 0
        toggle.click()
    else:
        expect(intro).to_have_count(0)
        expect(toggle).to_have_count(0)
    retry = page.locator(".app-retry")
    expect(retry).to_contain_text("暂时无法获取安装包信息")
    retry.get_by_role("button", name="重试").click()
    expect(page.locator(".app-meta")).to_contain_text("15.0 MB")
    download = page.locator(".app-hero a[download]")
    expect(download).to_be_visible()
    assert download.get_attribute("href").endswith("/api/public/product/download?page=app&file=qa%20android.apk")
    assert sandbox.app_loads == 2
    if apple:
        toggle.click()
        expect(download).to_be_hidden()
        toggle.click()
        expect(download).to_be_visible()
        assert sandbox.app_loads == 2
        toggle.click()
        intro.get_by_role("button").click()
        expect(page).to_have_url(sandbox.base + "/home")


def run(args):
    from playwright.sync_api import expect, sync_playwright
    credentials = json.loads((args.instance / "accounts.json").read_text(encoding="utf-8"))
    base = instance_origin(credentials)
    session = owner_session(base, credentials, ROUTES)
    allowed = APPLE_MODES if args.engine == "webkit" else (*MODES, *DESKTOP_MODES)
    modes = args.modes.split(",")
    if not set(modes) <= set(allowed):
        raise ValueError("未知设备")
    checks = {"blog-edit": blog, "diary-edit": diary, "diary-book": diary_book, "album-view": album_upload,
              "book-new": entry, "wish-shopping": wish, "cinema-item": cinema,
              "share": share, "games-flash": flash, "mindmap-edit": mindmap, "health-shared": health_share,
              "tools-light-lab": light_lab, "cascade": cascade, "item": floor_plan, "games-mahjong3d": mahjong3d, "app": install, "settings-profile": profile,
              "games-embed-space-cadet": embedded_display, "settings-health": health_import,
              "games-huarong": slide_puzzle, "games-2048": number_tiles, "games-tetris": falling_blocks,
              "games-minesweeper": mine_field}
    labels = args.pages.split(",") if args.pages else list(checks)
    if not set(labels) <= set(checks):
        raise ValueError("未定义的交互用例")
    failures = 0
    with sync_playwright() as pw:
        browser = (pw.webkit.launch() if args.engine == "webkit" else
                   pw.chromium.launch(args=["--mute-audio", "--disable-background-networking", "--disable-sync"]))
        expect.set_options(timeout=30000)
        for mode in modes:
            for label in labels:
                ctx = open_browser_context(browser, base, mode, "warm", {} if label == "app" else session)
                page = ctx.new_page()
                page.set_default_timeout(60000)
                sandbox = Sandbox(base, label)
                sandbox.form = mode.split('-')[0]
                page.route("**/*", sandbox.handle)
                page.on("pageerror", lambda e: sandbox.errors.append(error_group(e)))
                try:
                    if label == "book-new":
                        # 服务器端令牌仍以真实时间计算，浏览器固定到上海本地凌晨以覆盖 UTC 跨日。
                        now = datetime.now(timezone(timedelta(hours=8))).replace(hour=0, minute=5)
                        page.clock.set_fixed_time(now)
                    if label == "settings-health":
                        identity = {"accessToken": session["token"], "user": json.loads(session["userInfo"])}
                        page.add_init_script("""(() => {
                            if (window.top !== window || location.origin !== """ + json.dumps(base) + """) return;
                            const snapshot = """ + json.dumps(identity) + """;
                            const bridge = { postMessage: async ({action}) => action === 'open' ? snapshot : null };
                            window.webkit ??= {};
                            window.webkit.messageHandlers ??= {};
                            window.webkit.messageHandlers.ihomyHost = bridge;
                        })()""")
                    if label == "games-embed-space-cadet":
                        page.route("**/mini-games/space-cadet/index.html*", lambda route: route.fulfill(
                            content_type="text/html", body="""<!DOCTYPE html><div id="status" hidden></div>
                            <canvas id="canvas" width="160" height="100"></canvas>
                            <script>
                            window.Module={calledRun:true}
                            parent.qaFrameCount=(parent.qaFrameCount??-1)+1
                            const canvas=document.getElementById('canvas')
                            canvas.dataset.instance=String(parent.qaFrameCount)
                            if(!parent.qaFrameCount) {
                                canvas.removeAttribute('width')
                                canvas.removeAttribute('height')
                                Object.defineProperty(window,'AudioContext',{value:undefined})
                                Object.defineProperty(window,'webkitAudioContext',{value:undefined})
                            } else if(parent.qaFrameCount===3) {
                                const status=document.getElementById('status')
                                status.hidden=false
                                status.textContent='载入失败'
                            } else {
                                const ctx=canvas.getContext('2d')
                                ctx.fillStyle='#D3A471'
                                ctx.fillRect(0,0,80,100)
                            }
                            </script>"""))
                    if label == "tools-light-lab":
                        delay_webgl(page)
                    page.goto(base + ("/login" if label == "app" else ROUTES[label]), wait_until="domcontentloaded")
                    if label == "book-new":
                        for recurring in (False, True):
                            entry(page, sandbox, expect, now.date().isoformat(), recurring)
                        account_and_budget(page, sandbox, expect)
                    else:
                        checks[label](page, sandbox, expect)
                    if label in ("games-2048", "games-minesweeper"):
                        compact_game_header(browser, mode, label, session, sandbox)
                    assert not sandbox.errors
                    print(mode, label, "ok", flush=True)
                except Exception as error:
                    import traceback
                    failures += 1
                    frames = [f.lineno for f in traceback.extract_tb(error.__traceback__) if f.filename == __file__]
                    print(mode, label, "failed", type(error).__name__, frames, sandbox.errors[:2], flush=True)
                finally:
                    ctx.close()
        browser.close()
    return int(bool(failures))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--instance", type=Path, default=DEFAULT_INSTANCE)
    parser.add_argument("--engine", choices=("chromium", "webkit"), default="chromium")
    parser.add_argument("--modes", required=True)
    parser.add_argument("--pages")
    raise SystemExit(run(parser.parse_args()))
