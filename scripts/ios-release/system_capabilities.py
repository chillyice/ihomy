"""Offline capability inventory. Reads repository declarations, never provisioning profiles or device state."""
import json
import plistlib
import re
import check


def inventory():
    ios = check.IOS
    app = check.APP
    sources = [check.read(app / "Features/Auth" / name) for name in
               ("ReviewChat.swift", "NativeReviewView.swift", "NativeReviewWorkspace.swift")]
    info = plistlib.loads((app / "Resources/Info.plist").read_bytes())
    targets = ("Ihomy/Resources/Ihomy", "IhomyWidgets/IhomyWidgets", "IhomyShare/IhomyShare")
    grants = [plistlib.loads((ios / (name + ".entitlements")).read_bytes()) for name in targets]
    widget = check.read(ios / "IhomyWidgets/IhomyWidgets.swift")
    main = check.read(app / "App/AppEnvironment.swift")
    delegate = check.read(app / "Core/System/BackgroundRefresh.swift")
    daily = check.read(app / "Core/System/LiveActivityController.swift")
    forbidden = ("UserDefaults.standard", "URLSession.shared", "IhomyShareStore", "IhomyPrefs.",
                 "AppConfig.apiBaseURL", "AppConfig.serverOrigin", "WidgetCredentials.", "WidgetCenter.",
                 "UNUserNotificationCenter", "registerForRemoteNotifications", "HKHealthStore",
                 "AVCaptureDevice", "AVAudioSession", "Activity.request", "ChatStore.shared",
                 "WebModuleView(", "CXProvider", "PHPhotoLibrary", "UIApplication.shared",
                 "FamilyShortcut", "ReminderExport", "KitchenCountdown", "EKEventStore",
                 "DeviceCalendar.shared", "LocalSchedules.shared", "DailyPush.shared")
    return {
        "appGroupAllTargets": all("group.top.ihomy.app" in item.get("com.apple.security.application-groups", [])
                                  for item in grants),
        "apnsCallbacks": "registerForRemoteNotifications()" in main and "didRegisterForRemoteNotifications" in delegate,
        "apnsEntitlementDeclared": "aps-environment" in grants[0],
        "liveActivities": info.get("NSSupportsLiveActivities") is True and "Activity.request" in daily,
        "widgetEntries": sorted(set(re.findall(r"\b(Ihomy\w+Widget)\(\)", widget))),
        "reminderIntent": "IhomyToggleReminderIntent: AppIntent" in widget,
        "reminderCopy": bool(info.get("NSRemindersFullAccessUsageDescription")) and
                        "requestFullAccessToReminders" in check.read(app / "Core/System/ReminderExport.swift"),
        "kitchenTimerWired": "LiveActivityController.reconcileTimer" in
                             check.read(app / "Core/System/KitchenCountdown.swift"),
        "shortcutProviderSource": any("AppShortcutsProvider" in check.read(path)
                                      for root in (app, ios / "IhomyWidgets", ios / "Shared")
                                      for path in root.rglob("*.swift")),
        "videoUsage": "视频通话" in info.get("NSCameraUsageDescription", "") and
                      "通话" in info.get("NSMicrophoneUsageDescription", ""),
        "reviewDirectSystemReferences": sorted(word for word in forbidden if any(word in src for src in sources))
    }


def issues(facts):
    missing = [key for key in ("appGroupAllTargets", "liveActivities", "reminderIntent", "videoUsage")
               if not facts.get(key)]
    if not facts.get("widgetEntries"):
        missing.append("widgetEntries")
    if facts.get("reviewDirectSystemReferences"):
        missing.append("reviewDirectSystemReferences")
    return missing


if __name__ == "__main__":
    facts = inventory()
    print(json.dumps(facts, indent=2))
    print("Source only. Verify signed capabilities, server delivery, permissions and device isolation separately.")
    raise SystemExit(1 if issues(facts) else 0)
