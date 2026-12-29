"""P1 source invariants. Does not launch the app or contact a workspace."""
import plistlib
import re
import unittest

import check

APP = check.APP


class ReadinessTests(unittest.TestCase):
    def test_ipad_and_identity_prompt_declarations(self):
        info = plistlib.loads((APP / "Resources/Info.plist").read_bytes())
        orientations = info["UISupportedInterfaceOrientations~ipad"]
        for orientation in ["LandscapeLeft", "LandscapeRight", "Portrait", "PortraitUpsideDown"]:
            self.assertIn("UIInterfaceOrientation" + orientation, orientations)
        self.assertNotEqual(info.get("UIRequiresFullScreen"), True)
        for purpose in ("记账本", "个人健康"):
            self.assertIn(purpose, info["NSFaceIDUsageDescription"])

    def test_sensitive_views_gate_before_construction(self):
        for file, section, content in [("Book/BookListView", "book", "BookShellView"),
                                       ("Health/HealthView", "health", "HealthContentView")]:
            source = check.read(APP / ("Features/" + file + ".swift"))
            self.assertRegex(source, rf"ProtectedPage\(section: \.{section}\)\s*\{{\s*{content}\(")
        gate = check.read(APP / "Core/System/ProtectedPage.swift")
        self.assertLess(gate.index("if session.isReview"), gate.index("content()"))
        self.assertIn("guard request == identity", gate)
        self.assertIn("session.sessionGeneration", gate)
        self.assertNotIn("connectedScenes", gate)
        self.assertIn("object: scene", gate)
        lock = check.read(APP / "Core/System/DeviceAppLock.swift")
        proof = lock.split("private func verifyPage", 1)[1].split("func confirmPage", 1)[0]
        self.assertIn("!session.isReview", proof)
        self.assertIn("generation == session.sessionGeneration", proof)
        self.assertIn("scope == session.familyScopeKey", proof)

    def test_shortcut_does_not_queue_across_login(self):
        source = check.read(APP / "Core/System/FamilyShortcuts.swift")
        for gate in ("!session.isReview", "session.isLoggedIn", "session === bound.session",
                     "session.sessionGeneration == bound.generation", "session.familyScopeKey == bound.scope",
                     "session.accountGate.phase == .ready"):
            self.assertLess(source.index(gate), source.index("env.handle(link:"))
        self.assertIn("phase == .checking", source)

    def test_only_audited_daily_reads_retry(self):
        callers = []
        for path in APP.rglob("*.swift"):
            source = check.read(path)
            for _ in re.finditer(r"DailyReadRecovery\.read\(", source):
                callers.append(path.relative_to(APP).as_posix())
        self.assertCountEqual(callers, ["Core/System/BackgroundRefresh.swift"] * 3 +
                              ["Core/System/LocalSchedules.swift"])
        bg = check.read(APP / "Core/System/BackgroundRefresh.swift")
        self.assertNotIn("ensureAuthorization()", bg)
        for fetch in ("IhomyWidgetStore.fetchUnread", "IhomyWeather.fetch", "IhomyWidgetStore.fetchOccurrences"):
            self.assertIn("get: { try await " + fetch, bg)
        source = check.read(APP / "Core/System/LocalSchedules.swift")
        self.assertIn("!session.isReview", source)
        self.assertIn("session.sessionGeneration == generation", source)
        self.assertIn("self.revision == version", source)
        self.assertIn('try await http.get("/schedule/occurrences"', source)

    def test_review_has_no_direct_daily_bridge(self):
        auth = APP / "Features/Auth"
        for path in [auth / "NativeReviewView.swift", auth / "NativeReviewWorkspace.swift", auth / "ReviewChat.swift"]:
            code = check.read(path)
            for symbol in ("FamilyShortcut", "DailyReadRecovery", "ScheduleReconnect", "DeviceAppLock",
                           "ProtectedPage(", "KitchenCountdown", "IhomyPrefs.", "DailyPush.shared"):
                self.assertNotIn(symbol, code, path.name)
        boundary = check.read(auth / "NativeReviewWorkspace.swift")
        for endpoint in ["/api/notification/device", "/api/ai/workspace", "/api/health/", "/api/book/"]:
            self.assertNotIn(endpoint, boundary)

    def test_accessibility_and_keyboard_entry_points(self):
        shelf = check.read(APP / "Features/Library/LibraryHomeView.swift")
        self.assertIn('keyboardShortcut("f", modifiers: .command)', shelf)
        self.assertIn(".keyboardShortcut(.cancelAction)", shelf)
        self.assertIn("typeSize.isAccessibilitySize", shelf)
        editor = check.read(APP / "Core/DesignSystem/EditorSheetStyle.swift")
        self.assertIn('keyboardShortcut("s", modifiers: .command)', editor)
        self.assertIn("typeSize.isAccessibilitySize", editor)
