"""Source contracts only. Device permissions and delivery require iOS."""
import plistlib
import re
import unittest
from pathlib import Path
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[2]
IOS = ROOT / "frontend/ios-native"
APP = IOS / "Ihomy"


def read(path):
    return path.read_text(encoding="utf-8-sig")


class FamilySystem(unittest.TestCase):
    def test_shortcut_destinations(self):
        code = read(APP / "Core/System/FamilyShortcuts.swift")
        widget = read(IOS / "IhomyWidgets/IhomyWidgets.swift")
        web = read(ROOT / "frontend/src/router/index.js")
        paths = re.findall(r'FamilyShortcut.open\("([^"]+)"\)', code)
        self.assertEqual(paths, ["/book?new=1", "/wish?shopping=1", "/reminder"])
        self.assertEqual(code.count(".requiresAuthentication"), len(paths))
        for path in paths:
            self.assertIn("path: '" + urlsplit(path).path + "'", web)
        for path in paths[:2]:
            self.assertIn("ihomy:/" + path, widget)
        self.assertNotRegex(code, r"HTTPClient|UserDefaults|\.post\(")
        for guard in ("!session.isReview", "session.isLoggedIn", ".ready", "!env.appLock.requiresLock"):
            self.assertLess(code.index(guard), code.index("env.handle(link:"))

    def test_explicit_export(self):
        source = read(APP / "Core/System/ReminderExport.swift")
        info = plistlib.loads((APP / "Resources/Info.plist").read_bytes())
        self.assertIn("提醒", info["NSRemindersFullAccessUsageDescription"])
        for gate in ("!session.isReview", "session.sessionGeneration == generation",
                     "LocalSchedules.activeScope == scope", "requestFullAccessToReminders",
                     "env.appLock.confirmExport", "destination.allowsContentModifications"):
            self.assertLess(source.index(gate), source.index("try store.save("))
        self.assertNotRegex(source, r"fetchReminders|HTTPClient\(|\.post\(|UserDefaults")
        self.assertIn("item.shared != true", read(APP / "Core/System/LocalSchedules.swift"))

    def test_countdown_lifecycle(self):
        source = read(APP / "Core/System/KitchenCountdown.swift")
        self.assertIn("!session.isReview", source)
        self.assertIn("LiveActivityController.reconcileTimer", source)
        self.assertIn("LiveActivityController.endTimer()", source)
        self.assertIn("generation == env.session.sessionGeneration", source)
        self.assertIn('"scope": env.session.familyScopeKey', source)
        self.assertIn("KitchenCountdown.shared.reset()", read(APP / "Core/Auth/SessionStore.swift"))
        self.assertNotIn("mealTitle:", source)

    def test_widget_snapshot_identity(self):
        code = read(IOS / "IhomyWidgets/IhomyWidgets.swift")
        self.assertIn("IhomyToggleReminderIntent(key: item.key, scope: entry.scope)", code)
        self.assertIn("entry.scope != IhomyPrefs.scope", code)
        self.assertIn("scope == IhomyPrefs.scope", code)
        self.assertGreaterEqual(code.count(".privacySensitive()"), 5)

    def test_photo_pause_only_after_checkpoint(self):
        code = read(APP / "Features/ShareInbox/ShareInboxView.swift")
        loop = code[code.index("for i in batch.done..<images.count"):code.index("await finish(.albumDetail(target)")]
        self.assertIn("generation == env.session.sessionGeneration", loop)
        self.assertIn('"shareId":', loop)
        self.assertLess(loop.index("try await env.api.uploadVoid"), loop.index("savePhotoBatch(batch)"))
        self.assertLess(loop.index("savePhotoBatch(batch)"), loop.index("if pauseRequested"))

    def test_review_excludes_system_actions(self):
        for path in (APP / "Features/Auth").glob("*Review*.swift"):
            self.assertNotRegex(read(path), r"FamilyShortcut|KitchenCountdown|ReminderExport|EKEventStore")
        self.assertIn("!env.session.isReview", read(APP / "Features/ShareInbox/ShareInboxView.swift"))
        self.assertIn("!session.isReview", read(APP / "Core/System/DeviceCalendar.swift"))
