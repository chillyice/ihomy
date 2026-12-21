import Capacitor
import Foundation
import WidgetKit
import ActivityKit
import UIKit

@objc(IhomyStorePlugin)
final class IhomyStorePlugin: CAPPlugin, CAPBridgedPlugin {
    let identifier = "IhomyStorePlugin"
    let jsName = "IhomyStore"
    let pluginMethods = ["setScope", "snapshot", "timer", "settings"]
        .map { CAPPluginMethod(name: $0, returnType: CAPPluginReturnPromise) }

    @objc func settings(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard let url = URL(string: UIApplication.openSettingsURLString) else { call.reject("settings"); return }
            UIApplication.shared.open(url) { ok in
                if ok { call.resolve() } else { call.reject("settings") }
            }
        }
    }

    // Scoped to the signed-in member and family. The extension never gets an access token.
    @objc func setScope(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            let prefs = IhomyAppGroup.defaults
            let scope = call.getString("scope") ?? ""
            let share = call.getBool("share") == true ? scope : ""
            if share.isEmpty || prefs.string(forKey: "store.owner") != share {
                IhomyShareStore.clear()
            }
            prefs.set(share, forKey: "store.owner")
            if scope.isEmpty || prefs.string(forKey: "store.scope") != scope || call.getBool("widgets") != true {
                prefs.removeObject(forKey: "store.snapshotUntil")
                for key in ["today", "reminder", "countdown", "book"] { IhomyPrefs.putCache(key, "") }
                IhomyPrefs.todayInfo = ""
                IhomyWidgetStore.reloadWidgets()
            }
            prefs.set(scope, forKey: "store.scope")
            prefs.set(call.getBool("widgets") == true, forKey: "store.widgets")
            IhomyPrefs.clearToken()
            call.resolve()
        }
    }

    @objc func snapshot(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            let prefs = IhomyAppGroup.defaults
            guard let scope = call.getString("scope"), !scope.isEmpty,
                  scope == prefs.string(forKey: "store.scope"), prefs.bool(forKey: "store.widgets") else {
                call.reject("scope"); return
            }
            let rows = (call.getArray("items", JSObject.self) ?? []).prefix(100)
            let items = rows.compactMap { IhomyOccurrence(json: $0) }.filter {
                ["REMINDER", "TASK", "PLAN", "ANNIVERSARY"].contains($0.kind)
            }
            for key in ["today", "reminder", "countdown"] { IhomyWidgetStore.cache(items: items, for: key) }
            prefs.set(Date().addingTimeInterval(86400).timeIntervalSince1970, forKey: "store.snapshotUntil")
            IhomyWidgetStore.reloadWidgets()
            call.resolve()
        }
    }

    @objc func timer(_ call: CAPPluginCall) {
        guard #available(iOS 16.2, *) else { call.resolve(["active": false]); return }
        Task { @MainActor in
            let end = Date(timeIntervalSince1970: (call.getDouble("until") ?? 0) / 1000)
            for activity in Activity<IhomyTimerAttributes>.activities {
                if activity.attributes.end == end && end > Date() { call.resolve(["active": true]); return }
                await activity.end(nil, dismissalPolicy: .immediate)
            }
            guard end > Date(), end.timeIntervalSinceNow <= 7200, ActivityAuthorizationInfo().areActivitiesEnabled else {
                call.resolve(["active": false]); return
            }
            do {
                let state = ActivityContent(state: IhomyTimerAttributes.ContentState(), staleDate: end)
                _ = try Activity.request(attributes: IhomyTimerAttributes(start: Date(), end: end), content: state, pushType: nil)
                call.resolve(["active": true])
            } catch {
                call.resolve(["active": false])
            }
        }
    }
}
