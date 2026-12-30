"""对页面检查工具进行离线测试，无需安装 Android SDK。"""
import json
import struct
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
import xml.etree.ElementTree as ET

import android_matrix as matrix
from board_pixels import huarong_painted


class MatrixTests(unittest.TestCase):
    def setUp(self):
        self.pkg = "top.ihomy.app.qa"
        self.device = matrix.ReviewDevice("adb", "emulator-5554", self.pkg)

    def test_wait_for_launcher_after_restoring_resolution(self):
        launcher = "mCurrentFocus=Window{80a u0 com.google.android.apps.nexuslauncher/.NexusLauncherActivity}"
        with patch.object(self.device, "shell", return_value="1"), \
                patch.object(self.device, "focus", side_effect=["mCurrentFocus=null", "", launcher]), \
                patch.object(matrix.time, "sleep") as pause:
            self.device.check(capture=True)
        self.assertEqual(pause.call_count, 2)

    def test_do_not_resume_over_an_unrelated_window_or_lookalike(self):
        for focus in ["mCurrentFocus=Window{80a u0 other.launcher/.Main}", "mCurrentFocus=null",
                      "mCurrentFocus=Window{80a u0 Application Not Responding: com.android.systemui}"]:
            with patch.object(self.device, "shell", return_value="1"), \
                    patch.object(self.device, "focus", return_value=focus), \
                    patch.object(matrix.time, "sleep"), self.assertRaisesRegex(RuntimeError, "先回到模拟器桌面"):
                self.device.check(capture=True)

    def test_masked_input_regression_is_detected_without_password_access(self):
        def dump(toggle=False, focus=False, visible=False):
            action = "隐藏" if visible else "显示"
            label = f'<node package="{self.pkg}" text="{action}" bounds="[195,4][220,69]"/>' if toggle else ""
            mask, value = ("false", "Probe83") if visible else ("true", "")
            return (f'<hierarchy><node package="{self.pkg}" class="android.widget.EditText" password="{mask}" '
                    f'enabled="true" focused="{str(focus).lower()}" text="{value}" bounds="[11,5][210,69]"/>'
                    f'{label}<node package="other" text="显示"/></hierarchy>').encode()

        with patch.object(self.device, "call", side_effect=[
            dump(), dump(focus=True), dump(True), dump(True, True, True), dump(True, True), dump(),
        ]), \
                patch.object(self.device, "shell") as shell:
            self.device.probe_password()
            self.assertIn("input text Probe83", shell.call_args_list[1].args[0])
            self.assertTrue(all(self.device.guard in call.args[0] for call in shell.call_args_list))
            self.assertEqual(2, sum("input tap 207 36" in c.args[0] for c in shell.call_args_list))
        with patch.object(self.device, "call", side_effect=[dump(), dump(focus=True), dump(True), dump(True)]), \
                patch.object(self.device, "shell"):
            with self.assertRaisesRegex(RuntimeError, "未正确显示"):
                self.device.probe_password()
        with patch.object(self.device, "call", side_effect=[dump(), dump(focus=True), dump(focus=True)]), \
                patch.object(self.device, "shell"):
            with self.assertRaisesRegex(RuntimeError, "输入后仍为空"):
                self.device.probe_password()

    def test_adb_failure_stays_retryable_without_recording_arguments(self):
        failure = subprocess.CalledProcessError(1, ["adb", "shell", "temporary-fixture-link"])
        with patch("android_matrix.subprocess.check_output", side_effect=failure):
            with self.assertRaises(subprocess.SubprocessError) as caught:
                self.device.call("shell", "temporary-fixture-link")
        self.assertNotIn("temporary-fixture-link", str(caught.exception))

    def test_late_cold_start_requires_a_live_focused_application(self):
        launcher = "mCurrentFocus=Window{1 u0 com.android.launcher/com.android.launcher.Main}"
        with patch.object(matrix.time, "sleep"), patch.object(self.device, "shell", return_value="107") as shell, \
                patch.object(self.device, "focus", side_effect=[launcher, self.pkg + "/.MainActivity"]):
            self.device.confirm_startup("Status: timeout")
            shell.assert_called_once_with(f"pidof {self.pkg} || true")
        with patch.object(self.device, "focus", return_value=launcher), patch.object(self.device, "shell", return_value=""):
            with self.assertRaises(RuntimeError):
                self.device.confirm_startup("Status: timeout")
        with self.assertRaises(RuntimeError):
            self.device.confirm_startup("Error: not found")

    def test_do_not_cold_start_during_severe_memory_pressure(self):
        with patch.object(matrix, "windows_available_mib", side_effect=[340, 1070, 1700]), \
                patch.object(matrix.time, "sleep") as pause:
            matrix.wait_for_cold_start()
            self.assertEqual(pause.call_count, 2)

    def test_desktop_load_requires_actual_home_and_idle_rendering(self):
        idle = "4\n0.33 1.10 2.60 1/100 123\nmCurrentFocus=Window{1 u0 com.google.android.apps.nexuslauncher/.Main}"
        self.assertTrue(matrix.desktop_load(idle))
        for bad in (idle.replace("0.33", "7.89"), idle.replace("1/100", "8/100"),
                    idle.replace("nexuslauncher", "settings"), idle.replace("4\n", ""), ""):
            self.assertFalse(matrix.desktop_load(bad))

    def test_desktop_load_requires_three_consecutive_probes(self):
        idle = b"4\n0.33 1.10 2.60 1/100 123\nmCurrentFocus=Window{1 u0 com.android.launcher3/.Main}"
        with patch.object(matrix.sys, "platform", "win32"), patch.object(matrix.time, "sleep"), \
                patch.object(matrix, "windows_available_mib", side_effect=[3120, 1700, 2250, 2220, 2410]), \
                patch.object(self.device, "call", return_value=idle) as probe:
            matrix.wait_for_desktop(self.device, resized=True)
            self.assertEqual(probe.call_count, 5)

    def test_desktop_wait_does_not_press_system_dialog(self):
        with patch.object(matrix.sys, "platform", "win32"), patch.object(matrix.time, "sleep"), \
                patch.object(self.device, "call", return_value=b"Application Not Responding: android"), \
                patch.object(self.device, "shell") as shell:
            with self.assertRaisesRegex(RuntimeError, "出现系统"):
                matrix.wait_for_desktop(self.device, resized=False)
            shell.assert_not_called()

    def test_editor_routes_require_the_actual_editor_with_shopping_selection(self):
        for label, wrong, valid in (("wish-shopping", "愿望单 添加愿望", "添加愿望 购物清单 可见范围 保存"),
                                    ("book-new", "记一笔 收入", "记一笔 金额 日期 转账 保存")):
            for text in (wrong, valid):
                tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="{text}" /></hierarchy>')
                _, flags = matrix.inspect_tree(tree, label, self.pkg)
                self.assertEqual("unexpected-page" in flags, text == wrong)

    def test_tool_pages_require_view_specific_content_on_phone_and_tablet(self):
        for label, good, wrong in (
            ("tools-ai-playground", "AI 聊天 今天想聊点什么？ 选择图片提问 语音输入", "AI 聊天 语音输入"),
            ("tools-ai-playground", "今天想聊点什么？ 分析文件与查看成果 语音输入", "AI 测试台 系统提示词"),
            ("tools-almanac", "下一节气 十二时辰 历法详情", "公历 农历 老黄历"),
            ("tools-almanac", "老黄历 农历 · 宜忌 · 十二时辰", "日历 农历 下一节气"),
        ):
            for text in (good, wrong):
                tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="{text}" /></hierarchy>')
                _, flags = matrix.inspect_tree(tree, label, self.pkg)
                self.assertEqual("unexpected-page" in flags, text == wrong)

    def test_editor_clicks_never_tap_save_or_clear_the_original_category(self):
        def tree(values):
            parts = [f'<node package="{self.pkg}" text="{name}" bounds="[{i*10},40][{i*10+8},60]" />'
                     for i, name in enumerate(["保存", "移除分类购物清单", *values])]
            return ("<hierarchy>" + "".join(parts) + "</hierarchy>").encode()
        states = [tree(row) for row in [["展开分类"], ["旅行", "收起分类"], ["移除分类旅行", "收起分类"],
                                        ["移除分类旅行", "展开分类"], ["展开分类"]]]
        with patch.object(self.device, "call", side_effect=states), patch.object(self.device, "shell") as shell:
            self.device.probe_editor("wish-shopping")
            events = [entry.args[0].split("input ")[-1].split(";")[0] for entry in shell.call_args_list]
            self.assertEqual(events, ["tap 24 50", "tap 24 50", "tap 34 50", "tap 24 50", "keyevent 4"])

    def test_isolated_app_only(self):
        for serial, app in [("emulator-5554", "top.ihomy.app"), ("ABCD", self.pkg), ("emulator-5554", "top.ihomy.app.qa;id")]:
            with self.assertRaises(ValueError):
                matrix.ReviewDevice("adb", serial, app)

    def test_known_paths_are_local_and_labels_unique(self):
        names = [name for group in matrix.PAGES.values() for name in group]
        self.assertEqual(len(names), len(set(names)))
        self.assertFalse(set(names) & set(matrix.PAGES))
        for name, path in matrix.select(",".join(matrix.PAGES)).items():
            self.assertRegex(name, r"^[A-Za-z0-9-]+$")
            self.assertRegex(path, r"^/[^/]")
        with self.assertRaises(ValueError):
            matrix.select("../../home")
        with self.assertRaises(ValueError):
            self.device.intent("//example.org")

    def test_display_state(self):
        self.assertEqual(matrix.display_override("Physical size: 1080x2340", "size"), "reset")
        custom = "Physical size: 1080x2340\nOverride size: 800x600\nOverride density: 230"
        self.assertEqual(matrix.display_override(custom, "size"), "800x600")
        self.assertEqual(matrix.display_override(custom, "density"), "230")

    def test_protected_and_password_content_is_not_persisted(self):
        xml = f"""<hierarchy rotation="0">
          <node package="{self.pkg}" text="解锁" />
          <node package="{self.pkg}" password="true" text="example-private" />
          <node package="example" text="external" />
        </hierarchy>""".encode()
        with patch.object(self.device, "call", return_value=xml) as adb, tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            words, flagged = self.device.review("phone-dawn", "vault", "/vault", None, target)
            self.assertNotIn("screencap", adb.call_args.args[-1])
            self.assertEqual(words, "解锁")
            self.assertFalse(flagged)
            self.assertEqual([x.name for x in target.iterdir()], ["vault.json"])
            record = (target / "vault.json").read_text("utf-8")
            self.assertTrue(json.loads(record)["protected"])
            self.assertNotIn("解锁", record)
            self.assertNotIn("private", record)

    def test_runway_requires_one_complete_board_on_the_dark_table(self):
        def frame(rows, ink=True, paper=True, buttons=range(140, 148)):
            bg = (23, 37, 34) if ink else (243, 235, 206)
            for y in range(160):
                row = [bg] * 160
                if paper and 49 <= y < 118:
                    row[30:130] = [(240, 237, 218)] * 100
                if y in rows:
                    row[74:86] = [(35, 60, 50)] * 12
                if y in buttons:
                    row[132:152] = [(223, 239, 134)] * 20
                yield row

        center = list(range(77, 85))
        self.assertTrue(matrix.runway_painted(frame(center)))
        self.assertFalse(matrix.runway_painted(frame(center, ink=False)))
        self.assertFalse(matrix.runway_painted(frame(center, paper=False)))
        self.assertFalse(matrix.runway_painted(frame([])))
        self.assertFalse(matrix.runway_painted(frame(center + list(range(116, 124)))))
        self.assertFalse(matrix.runway_painted(frame(center, buttons=())))
        self.assertTrue(matrix.runway_painted(frame(center, buttons=range(63, 73))))

    def test_runway_distinguishes_two_legend_glyphs_from_the_dice_button(self):
        # 160 × 160 手机缩图中第 112 行恰好有 4 + 3 个图例像素。
        def phone(button):
            for y in range(160):
                row = [(23, 37, 34)] * 160
                row[10:150] = [(240, 237, 218)] * 140
                if 72 <= y <= 79:
                    row[74:86] = [(35, 60, 50)] * 12
                if 112 <= y <= 115:
                    row[11:15] = [(223, 239, 134)] * 4
                    row[90:93] = [(223, 239, 134)] * 3
                if button and 143 <= y <= 149:
                    row[120:148] = [(223, 239, 134)] * 28
                yield row

        self.assertTrue(matrix.runway_painted(phone(True)))
        self.assertFalse(matrix.runway_painted(phone(False)))

    def test_runway_rejects_repeated_tablet_sidebar_even_with_one_center(self):
        def tablet():
            for y in range(160):
                row = [(23, 37, 34)] * 160
                row[33:100] = [(240, 237, 218)] * 67
                if 86 <= y <= 95:
                    row[61:71] = [(35, 60, 50)] * 10
                if y % 41 in range(22, 32):
                    row[126:152] = [(223, 239, 134)] * 26
                yield row

        self.assertFalse(matrix.runway_painted(tablet()))

    def test_huarong_has_one_frame_and_exposed_pieces(self):
        def frame(start, end, extra=()):
            wood, piece, paper = (118, 65, 38), (44, 80, 122), (240, 237, 218)
            for y in range(220):
                row = [paper] * 156
                if start <= y < end:
                    row[28:128] = [wood] * 100
                if 46 <= y < 158 and y not in extra:
                    row[33:123] = [piece] * 90
                    if 65 <= y < 143:
                        row[43:57] = [wood] * 14
                yield row

        self.assertTrue(huarong_painted(frame(40, 168)))
        self.assertFalse(huarong_painted(frame(4, 213)))
        self.assertFalse(huarong_painted(frame(40, 168, range(53, 101))))
        self.assertFalse(huarong_painted(frame(53, 95)))
        self.assertFalse(huarong_painted([]))

    def test_huarong_and_2048_do_not_reuse_the_same_chat_accessibility_text(self):
        for name in ("2048", "huarong"):
            path, label = "/games/" + name, "games-" + name
            self.assertIn(label, matrix.CONTENT_VERIFIED)
            record = f"1220 dusk {path} visible"
            self.assertFalse(matrix.confirmed_render(record, path, "phone-dusk", 1100))
            self.assertFalse(matrix.confirmed_render(record + " board", path, "phone-dawn", 1100))
            self.assertFalse(matrix.confirmed_render(record + " board", path, "phone-dusk", 1250))
            self.assertFalse(matrix.confirmed_render(record + " board", "/games/mahjong", "phone-dusk", 1100))
            self.assertTrue(matrix.confirmed_render(record + " board", path, "phone-dusk", 1100))

    def test_native_book_amount_preserves_currency_spacing_and_never_taps_save(self):
        def snapshot(*labels):
            nodes = "".join(
                f'<node package="{self.pkg}" {attr}="{value}" bounds="[{i * 40},0][{i * 40 + 40},40]"/>'
                for i, (attr, value) in enumerate(labels)
            )
            return ("<hierarchy>" + nodes + "</hierarchy>").encode()

        views = [
            snapshot(("content-desc", "增加 10 元"), ("text", "转账"), ("text", "保存")),
            snapshot(("text", "10.00"), ("content-desc", "减少 10 元")),
            snapshot(("text", "0.01"), ("text", "转账")),
            snapshot(("text", "转出账户"), ("text", "转入账户"), ("text", "支出")),
            snapshot(("text", "账户"), ("text", "0.01")),
        ]
        with patch.object(self.device, "call", side_effect=views), patch.object(self.device, "shell") as actions:
            self.device.probe_editor("book-new")
        self.assertEqual([call.args[0].split("; input ")[-1].split(";")[0] for call in actions.call_args_list],
                         ["tap 20 20", "tap 60 20", "tap 60 20", "tap 100 20", "keyevent 4"])

    def test_native_games_requires_management_and_populated_categories(self):
        self.assertNotIn("/games", matrix.VIEWPORT_TOOLS)
        self.assertNotIn("games", matrix.CONTENT_VERIFIED)
        for label, valid in (("小游戏 一起玩与管理 动作 · 1 益智 · 7 棋类 · 4", True),
                             ("小游戏 一起玩与管理", False),
                             ("动作 · 1 益智 · 7 棋类 · 4", False),
                             ("一起玩与管理 动作 · 0 益智 · 7 棋类 · 4", False)):
            with self.subTest(label=label):
                tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="{label}"/></hierarchy>')
                _, flags = matrix.inspect_tree(tree, "games", self.pkg)
                self.assertEqual(not flags, valid)

    def test_hosted_games_needs_current_categories_not_a_previous_page_or_retry(self):
        proof = "73218 dawn /games visible"
        self.assertFalse(matrix.confirmed_render(proof, "/games", "tablet-dawn", 73108))
        self.assertFalse(matrix.confirmed_render(proof + " product", "/games", "tablet-dawn", 73108))
        self.assertTrue(matrix.confirmed_render(proof + " categories", "/games", "tablet-dawn", 73108))
        self.assertFalse(matrix.confirmed_render(proof + " categories", "/games", "tablet-dusk", 73108))
        self.assertFalse(matrix.confirmed_render(proof + " categories", "/games", "tablet-dawn", 73300))
        self.assertFalse(matrix.confirmed_render(proof + " categories", "/games/ludo", "tablet-dawn", 73108))

    def test_product_requires_visible_controls_and_requested_appearance(self):
        proof = "73218 dawn /kada visible"
        self.assertFalse(matrix.confirmed_render(proof, "/kada", "phone-dawn", 73108))
        self.assertTrue(matrix.confirmed_render(proof + " product", "/kada", "phone-dawn", 73108))
        self.assertFalse(matrix.confirmed_render(proof + " product", "/kada", "phone-dusk", 73108))
        self.assertFalse(matrix.confirmed_render(proof + " product", "/kada", "phone-dawn", 73512))

    def test_rejects_loader_or_error_page_for_board_routes(self):
        for path in [*matrix.BOARDS, "/games/pool"]:
            with self.subTest(path=path):
                final = "/games/eight-ball" if path == "/games/pool" else path
                record = f"73218 dawn {final} visible"
                self.assertFalse(matrix.confirmed_render(record, path, "tablet-dawn", 73100))
                self.assertTrue(matrix.confirmed_render(record + " board", path, "tablet-dawn", 73100))
                self.assertFalse(matrix.confirmed_render(record + " board", path, "tablet-dawn", 74000))

    def test_animated_frame_requires_current_process_route_time_and_appearance(self):
        proof = "73218 dawn /games/mahjong3d visible rules"
        self.assertFalse(matrix.confirmed_render("73218 dawn /games/mahjong3d", "/games/mahjong3d", "tablet-dawn", 73108))
        self.assertTrue(matrix.confirmed_render("24 dawn /tools/gba visible", "/tools/gba", "phone-dawn", 20))
        self.assertTrue(matrix.confirmed_render(proof, "/games/mahjong3d", "tablet-dawn", 73108))
        self.assertFalse(matrix.confirmed_render(proof, "/games/mahjong3d", "phone-dusk", 73108))
        self.assertFalse(matrix.confirmed_render(proof, "/games/mahjong3d", "tablet-dawn", 73512))
        self.assertFalse(matrix.confirmed_render(proof, "/games/mahjong", "phone-dawn", 70121))
        self.assertFalse(matrix.confirmed_render(proof + "\n73225 dawn /games/cards visible", "/games/mahjong3d", "tablet-dawn", 73108))
        self.assertFalse(matrix.confirmed_render("24 dawn /vault", "/vault", "phone-dawn", 20))
        self.assertTrue(matrix.confirmed_render("24 dusk /tools/light-lab visible", "/tools/light-lab", "tablet-dusk", 20))

    def test_matching_entry_buttons_also_need_correct_lobby_and_action(self):
        for path in matrix.CARD_LOBBIES:
            good = "1200 dawn " + path + " visible card"
            self.assertTrue(matrix.confirmed_render(good, path, "phone-dawn", 1000))
            self.assertFalse(matrix.confirmed_render(good[:-5], path, "phone-dawn", 1000))
            self.assertFalse(matrix.confirmed_render(good, path, "phone-dusk", 1000))
            self.assertFalse(matrix.confirmed_render(good, path, "phone-dawn", 1201))
            for other in matrix.CARD_LOBBIES - {path}:
                self.assertFalse(matrix.confirmed_render(good, other, "phone-dawn", 1000))
        device = matrix.ReviewDevice("adb", "emulator-5554", "top.ihomy.app.reviews26")
        with patch.object(device, "call", return_value=self.sample_phone_frame()), \
             patch.object(device, "capture", return_value=("开始牌局", None, [])), \
             patch.object(device, "shell", side_effect=["1", "1200 dawn /games/gouji visible card"]), \
             tempfile.TemporaryDirectory() as folder:
            _, flagged = device.review("phone-dawn", "games-gouji", "/games/gouji", "开始牌局", Path(folder))
            self.assertFalse(flagged)

    def test_nested_web_and_flash_require_actual_child_content(self):
        for path, kind in [("/games/web/73004", "frame"), ("/games/play/73002", "movie")]:
            row = f"1210 dusk {path} visible"
            self.assertFalse(matrix.confirmed_render(row, path, "phone-dusk", 1180))
            self.assertFalse(matrix.confirmed_render(row + " card", path, "phone-dusk", 1180))
            self.assertFalse(matrix.confirmed_render(row + " " + kind, path, "phone-dawn", 1180))
            self.assertFalse(matrix.confirmed_render(row + " " + kind, path, "phone-dusk", 1220))
            self.assertTrue(matrix.confirmed_render(row + " " + kind, path, "phone-dusk", 1180))

    def test_game_shell_alone_does_not_confirm_the_setup_or_menu(self):
        for path, kind in [("/games/mahjong3d", "rules"), ("/games/embed/bubble", "menu")]:
            row = f"1210 dusk {path} visible"
            self.assertFalse(matrix.confirmed_render(row, path, "tablet-dusk", 1170))
            self.assertFalse(matrix.confirmed_render(row + " frame", path, "tablet-dusk", 1170))
            self.assertTrue(matrix.confirmed_render(row + " " + kind, path, "tablet-dusk", 1170))

    def test_wallpaper_requires_clock_and_a_live_non_overlapping_scene(self):
        row = "1188 dawn /wallpaper visible"
        self.assertFalse(matrix.confirmed_render(row, "/wallpaper", "phone-dawn", 1000))
        self.assertFalse(matrix.confirmed_render(row + " clock", "/wallpaper", "phone-dusk", 1000))
        self.assertTrue(matrix.confirmed_render(row + " clock", "/wallpaper", "phone-dawn", 1000))

    def test_member_share_keeps_the_navigation_and_storage_callback_title(self):
        for label, title in [("health-shared", "健康数据"), ("album-shared", "相册详情")]:
            self.assertFalse(matrix.member_share_ready("phone-dusk", label, title))
            self.assertTrue(matrix.member_share_ready("phone-dusk", label, title + " 首页 我的"))
        self.assertFalse(matrix.member_share_ready("phone-dawn", "storage-callback", "ihomy 返回存储设置"))
        self.assertTrue(matrix.member_share_ready("phone-dawn", "storage-callback", "百度网盘授权 返回存储设置"))

    def test_phone_epub_requires_a_visible_text_layer(self):
        path = matrix.PAGES["more"]["library-reader"]
        self.assertTrue(matrix.confirmed_render("731 dawn /library/reader visible", path, "phone-dawn", 650))
        self.assertFalse(matrix.confirmed_render("731 dawn /library visible", path, "phone-dawn", 650))
        self.assertFalse(matrix.confirmed_render("731 dawn /library/reader visible", path, "tablet-dawn", 650))
        self.assertFalse(matrix.confirmed_render("731 dawn /library/reader visible", path, "phone-dusk", 650))

    def test_format_bookmarks_require_a_new_canonical_render(self):
        for path in ("/bit-pouch/tools/json", "/bit-pouch/tools/markup", "/bit-pouch/tools/format"):
            proof = "931 dawn /bit-pouch/tools/format visible"
            self.assertTrue(matrix.confirmed_render(proof, path, "phone-dawn", 930))
            self.assertFalse(matrix.confirmed_render(proof, path, "phone-dusk", 930))
            self.assertFalse(matrix.confirmed_render(proof, path, "phone-dawn", 932))
            self.assertFalse(matrix.confirmed_render("931 dawn /bit-pouch/tools/json visible", path, "phone-dawn", 930))

    def sample_phone_frame(self):
        size = struct.pack(">II", *matrix.PROFILES["phone"][:2])
        return matrix.PNG + b"\0" * 8 + size + b"\0" * 10 + b"IEND\xaeB\x60\x82"

    def test_game_screenshot_follows_layout_confirmation(self):
        device = matrix.ReviewDevice("adb", "emulator-5554", "top.ihomy.app.reviews26")
        steps = []

        def observe(*args, **kwargs):
            if "screencap" in args[-1]:
                steps.append("screenshot")
                return self.sample_phone_frame()
            if "logcat" in args[-1]:
                steps.append("layout")
                return b"1200 dawn /games/sudoku visible"
            if "uptime" in args[-1]:
                return b"1"
            steps.append("tree")
            return b"<hierarchy></hierarchy>"

        with patch.object(device, "call", side_effect=observe), tempfile.TemporaryDirectory() as folder:
            _, flagged = device.review("phone-dawn", "games-sudoku", "/games/sudoku", None, Path(folder))
            self.assertFalse(flagged)
            self.assertEqual(steps, ["tree", "layout", "screenshot"])
            self.assertEqual((Path(folder) / "games-sudoku.png").read_bytes(), self.sample_phone_frame())

    def test_duplicate_accessibility_chrome_still_needs_two_distinct_rendered_pages(self):
        device = matrix.ReviewDevice("adb", "emulator-5554", "top.ihomy.app.reviews26")
        with patch.object(device, "call", return_value=self.sample_phone_frame()), \
             patch.object(device, "capture", return_value=("聊天", None, [])), \
             patch.object(matrix, "runway_screenshot_ok", return_value=True) as painted, \
             patch.object(device, "shell", side_effect=["1", "1200 dawn /games/ludo visible",
                                                       "2", "2400 dawn /games/sudoku visible"]), \
             tempfile.TemporaryDirectory() as folder:
            text, flagged = device.review("phone-dawn", "games-ludo", "/games/ludo", "聊天", Path(folder))
            painted.assert_called_once_with(self.sample_phone_frame())
            self.assertFalse(flagged)
            later, flagged = device.review("phone-dawn", "games-sudoku", "/games/sudoku", text, Path(folder))
            self.assertNotEqual(text, later)
            self.assertFalse(flagged)

    def test_runway_bad_paint_overrides_valid_dom_signal_and_preserves_frame(self):
        device = matrix.ReviewDevice("adb", "emulator-5554", "top.ihomy.app.reviews26")
        with patch.object(device, "call", return_value=self.sample_phone_frame()), \
             patch.object(device, "capture", return_value=("聊天", None, [])), \
             patch.object(device, "shell", side_effect=["1", "1200 dawn /games/ludo visible"]), \
             patch.object(matrix, "runway_screenshot_ok", return_value=False), \
             tempfile.TemporaryDirectory() as folder:
            _, flagged = device.review("phone-dawn", "games-ludo", "/games/ludo", "聊天", Path(folder))
            self.assertTrue(flagged)
            self.assertEqual((Path(folder) / "games-ludo.png").read_bytes(), self.sample_phone_frame())
            status = json.loads((Path(folder) / "games-ludo.json").read_text(encoding="utf-8"))
            self.assertEqual(status["flags"], ["incomplete-board"])

    def test_text_or_route_alone_cannot_pass_hidden_game(self):
        self.device = matrix.ReviewDevice("adb", "emulator-5554", "top.ihomy.app.reviews26")
        with patch.object(self.device, "call", return_value=self.sample_phone_frame()), \
             patch.object(self.device, "capture", side_effect=lambda *args: ("设置", None, [])), \
             patch.object(self.device, "shell", side_effect=["1"] + ["1200 dawn /games/sudoku"] * 3), \
             tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            _, flagged = self.device.review("phone-dawn", "games-sudoku", "/games/sudoku", None, target)
            self.assertTrue(flagged)
            record = json.loads((target / "games-sudoku.json").read_text("utf-8"))
            self.assertEqual(record["flags"], ["missing-viewport"])

    def test_floor_plan_needs_real_geometry_and_centering(self):
        for label in ("item", "item-map"):
            for count, suffix, ready in ((0, "，已居中适配", False), (1, "", False), (1, "，已居中适配", True)):
                desc = f"户型图，已绘制 {count} 个房间{suffix}"
                tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="物品定位"/>'
                                     f'<node package="{self.pkg}" content-desc="{desc}"/></hierarchy>')
                self.assertEqual(not matrix.inspect_tree(tree, label, self.pkg)[1], ready)

    def test_native_mindmap_needs_a_populated_canvas_and_visible_controls(self):
        def flags(label, header, canvas=""):
            tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="{header}"/>'
                                 f'<node package="{self.pkg}" content-desc="{canvas}"/></hierarchy>')
            return matrix.inspect_tree(tree, label, self.pkg)[1]

        self.assertFalse(flags("tools-mindmap", "回收站 新建脑图 早餐脑图"))
        self.assertTrue(flags("tools-mindmap", "回收站 新建脑图"))
        toolbar = "早餐脑图 保存 导入 导出"
        self.assertTrue(flags("mindmap-edit", toolbar))
        self.assertTrue(flags("mindmap-edit", toolbar, "思维导图，根节点 早餐，节点 1"))
        self.assertTrue(flags("mindmap-edit", toolbar, "思维导图，根节点 早餐，节点 2"))
        self.assertFalse(flags("mindmap-edit", toolbar, "思维导图，根节点 早餐，节点 2，全部节点可见"))
        self.assertTrue(flags("mindmap-edit", "早餐脑图 保存", "思维导图，根节点 早餐，节点 2，全部节点可见"))

    def test_tablet_can_identify_panels_without_phone_header(self):
        for page, marker in (("settings-capabilities", "系统权限"), ("iot", "搜索设备或房间"), ("vault", "新增保密文本")):
            tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="{marker}"/></hierarchy>')
            self.assertEqual(matrix.inspect_tree(tree, page, self.pkg)[1], [])
            self.assertIn("unexpected-page", matrix.inspect_tree(tree, "weather", self.pkg)[1])

    def test_loading_stale_and_truncated_frames(self):
        tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="加载中…" class="android.widget.ProgressBar"/></hierarchy>')
        _, flags = matrix.inspect_tree(tree, "anniversary", self.pkg)
        self.assertEqual(flags, ["loading", "progress", "unexpected-page"])
        with self.assertRaises(RuntimeError):
            matrix.split_dump(b"<hierarchy/>" + matrix.PNG + b"incomplete", False)

    def test_detect_blocked_access_before_writing_credentials_or_screenshots(self):
        for label in ["暂时无法确认协议版本，请检查网络后重试。", "不同意，退出登录", "欢迎回家 注册"]:
            tree = ET.fromstring(f'<hierarchy><node package="{self.pkg}" text="{label}"/></hierarchy>')
            with self.assertRaises(matrix.AccountNotReady):
                matrix.inspect_tree(tree, "home", self.pkg)

    def test_restore_even_when_capture_fails(self):
        screen = "Physical size: 1080x2340\nPhysical density: 440\nOverride density: 384"
        with patch.object(self.device, "shell", return_value=screen) as shell, \
                patch.object(self.device, "check", return_value={}), \
                patch.object(self.device, "prepare", side_effect=RuntimeError("test")), \
                tempfile.TemporaryDirectory() as folder:
            with self.assertRaisesRegex(RuntimeError, "test"):
                matrix.run(self.device, {"home": "/home"}, ["phone-dawn"], "warm", Path(folder), False)
            self.assertIn("wm density 384; wm size reset", shell.call_args_list[-2].args[0])

    def test_incident_delta_excludes_history(self):
        old = f"01:20 am_anr: [3,0,{self.pkg}]"
        new = f"02:10 am_crash: [4,0,{self.pkg}]"
        with patch.object(self.device, "shell", side_effect=[old, old + "\n" + new + "\n02:20 am_anr: [5,0,other]"]):
            before = self.device.incidents()
            self.assertEqual(list(self.device.incidents() - before), [new])


if __name__ == "__main__":
    unittest.main()
