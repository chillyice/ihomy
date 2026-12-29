"""Cross-target checks for extensions and system handoffs. Actual Apple UI is tested in Xcode."""
from pathlib import Path
import plistlib
import re
import unittest

FRONT = Path(__file__).resolve().parents[2] / "frontend"
IOS = FRONT / "ios-native"
APP = IOS / "Ihomy"
SYSTEM = APP / "Core/System"
WIDGETS = IOS / "IhomyWidgets"


def read(path):
    return path.read_text(encoding="utf-8-sig")


class NativeHandoffTests(unittest.TestCase):
    def test_controls_share_the_same_open_intent(self):
        main = read(IOS / "project.yml").split("\n  Ihomy:\n", 1)[1].split("\n  IhomyWidgets:\n", 1)[0]
        self.assertIn("IhomyWidgets/FamilyOpenIntent.swift", main)
        intent = read(WIDGETS / "FamilyOpenIntent.swift")
        controls = read(WIDGETS / "FamilyControls.swift")
        kinds = re.findall(r'StaticControlConfiguration\(kind: "([^"]+)"', controls)
        self.assertEqual(len(set(kinds)), 3)
        self.assertIn("requiresAuthentication", intent)
        self.assertIn("OpenIntent", intent)
        bundle = read(WIDGETS / "IhomyWidgets.swift")
        for control in re.findall(r"struct (\w+): ControlWidget ", controls):
            self.assertIn(control + "()", bundle)
        opened = read(APP / "App/IhomyApp.swift")
        self.assertIn("FamilyShortcut.ready()", opened)
        for target in ("book", "timer", "scan"):
            self.assertIn(f"FamilyOpenIntent(.{target})", controls)
            self.assertIn(f"case .{target}:", opened)
        self.assertIn(".supplementalActivityFamilies([.small, .medium])", bundle)
        small = read(WIDGETS / "AdaptiveTimerFace.swift")
        self.assertIn(".privacySensitive()", small)
        self.assertNotIn("Text(context.attributes.mealTitle", small)

    def test_local_actions_cannot_be_triggered_by_remote_alerts(self):
        router = read(SYSTEM / "NotificationRouter.swift")
        self.assertIn("if !remote, category == ReminderNotice.category", router)
        self.assertIn("DailyPush.shared.accepts(info)", router)
        notice = read(SYSTEM / "ReminderNotice.swift")
        for check in (".authenticationRequired", ".foreground", "LocalSchedules.activeScope", "currentReminder"):
            self.assertIn(check, notice)
        actions = read(SYSTEM / "FamilyActions.swift")
        self.assertIn('name: "done", value: "true"', actions)
        self.assertIn("!session.isReview", actions)
        self.assertIn("checkingBeforeSend", actions)
        self.assertIn("requestConfirmation", read(SYSTEM / "FamilyActionIntents.swift"))

    def test_local_scan_and_private_health_are_not_indexed(self):
        info = plistlib.loads((APP / "Resources/Info.plist").read_bytes())
        self.assertIn("收据", info["NSCameraUsageDescription"])
        scan = read(SYSTEM / "FamilyScanView.swift")
        self.assertIn("VNRecognizeTextRequest", scan)
        self.assertIn("TouchLink.code", scan)
        self.assertNotIn("/ai/", scan)
        self.assertNotIn(".upload(", scan)
        spotlight = read(SYSTEM / "FamilySpotlight.swift")
        for name in ("ItemRow", "PhotoItem", "HealthReport", "WristSnapshot", ".api.get", "BookVoiceDraft"):
            self.assertNotIn(name, spotlight)
        health = APP / "Features/Health"
        consumers = [file.name for file in health.glob("*.swift") if "PersonalWeekReview(" in read(file)]
        self.assertEqual(consumers, ["HealthView.swift"])
        self.assertIn(".privacySensitive()", read(health / "PersonalWeekReview.swift"))

    def test_call_requires_active_native_chat_and_playback_baseline(self):
        host = read(APP / "Core/Web/WebModuleView.swift")
        for check in ("message.frameInfo.isMainFrame", "owner.webView === source", "session.sessionGeneration",
                      "owner.callPage", "!session.isReview", 'current.path == "/chat"', "HostedCallSignal(request)",
                      "finishCall()", "webViewWebContentProcessDidTerminate"):
            self.assertIn(check, host)
        self.assertIn("LiveActivityController.endCall()", read(APP / "Core/Auth/SessionStore.swift"))
        self.assertIn('!isDemoSite && location.pathname === \'/chat\'', read(FRONT / "src/main.js"))
        info = plistlib.loads((APP / "Resources/Info.plist").read_bytes())
        self.assertIn("audio", info["UIBackgroundModes"])
        self.assertTrue(info["NSSupportsLiveActivities"])
        cinema = read(APP / "Features/Cinema/CinemaPlayers.swift")
        self.assertIn("VideoPlayer(player: player)", cinema)
        self.assertIn("mode: .moviePlayback", cinema)
        self.assertNotIn("allowsExternalPlayback = false", cinema)


if __name__ == "__main__":
    unittest.main()
