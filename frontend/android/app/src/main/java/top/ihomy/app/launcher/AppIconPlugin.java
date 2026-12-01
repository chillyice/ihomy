package top.ihomy.app.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.ArrayList;
import java.util.List;

@CapacitorPlugin(name = "IhomyAppIcon")
public class AppIconPlugin extends Plugin {
    private static final String PENDING_ICON = "pendingIcon";
    private boolean stopped;

    private enum Icon {
        WINDOW_DARK("window-dark", "WindowDarkLauncher"),
        WINDOW_LIGHT("window-light", "WindowLightLauncher"),
        LEAF_DARK("leaf-dark", "LeafDarkLauncher"),
        LEAF_LIGHT("leaf-light", "LeafLightLauncher");

        final String id;
        final String alias;

        Icon(String id, String alias) {
            this.id = id;
            this.alias = alias;
        }

        static Icon fromId(String id) {
            for (Icon icon : values()) {
                if (icon.id.equals(id)) return icon;
            }
            return null;
        }
    }

    private ComponentName component(Icon icon) {
        return ComponentName.createRelative(getContext(), "." + icon.alias);
    }

    private boolean isEnabled(Icon icon) {
        int state = getContext().getPackageManager().getComponentEnabledSetting(component(icon));
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            || (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == Icon.WINDOW_DARK);
    }

    private static void resolve(PluginCall call, Icon icon) {
        JSObject selection = new JSObject();
        selection.put("id", icon.id);
        call.resolve(selection);
    }

    @PluginMethod
    public synchronized void getIcon(PluginCall call) {
        Icon pending = Icon.fromId(preferences().getString(PENDING_ICON, null));
        if (pending != null) {
            resolve(call, pending);
            return;
        }
        for (Icon icon : Icon.values()) {
            if (isEnabled(icon)) {
                resolve(call, icon);
                return;
            }
        }
        call.reject("Launcher icon unavailable");
    }

    @PluginMethod
    public synchronized void setIcon(PluginCall call) {
        Icon selected = Icon.fromId(call.getString("id"));
        if (selected == null) {
            call.reject("Unknown launcher icon");
            return;
        }
        // A launcher may finish a task rooted at an alias when that alias is disabled.
        // Persist the choice before acknowledging it, even if the app dies before onStop.
        if (!preferences().edit().putString(PENDING_ICON, selected.id).commit()) {
            call.reject("Could not save the launcher icon");
            return;
        }
        if (stopped) applyPendingIcon();
        resolve(call, selected);
    }

    private SharedPreferences preferences() {
        return getContext().getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    @Override
    protected synchronized void handleOnStart() {
        stopped = false;
    }

    @Override
    protected synchronized void handleOnStop() {
        if (getActivity().isChangingConfigurations()) return;
        stopped = true;
        applyPendingIcon();
    }

    private void applyPendingIcon() {
        SharedPreferences prefs = preferences();
        Icon selected = Icon.fromId(prefs.getString(PENDING_ICON, null));
        if (selected == null || anotherActivityCoversHost()) return;
        try {
            switchTo(selected);
            prefs.edit().remove(PENDING_ICON).apply();
        } catch (RuntimeException error) {
            // Retain the choice so the next stop can complete a partial Android 10–12 switch.
            Log.w("IhomyAppIcon", "Could not apply the pending launcher icon", error);
        }
    }

    private boolean anotherActivityCoversHost() {
        Activity activity = getActivity();
        if (activity.isFinishing()) return false;
        // A camera or permission activity can stop the WebView while its task still
        // owns an outstanding result. Leave that task intact until the next stop.
        ActivityManager manager = activity.getSystemService(ActivityManager.class);
        try {
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (info.taskId == activity.getTaskId()) return info.numActivities > 1;
            }
        } catch (RuntimeException error) {
            // Some launchers remove the task as it stops. Fall back to the stop signal.
            Log.w("IhomyAppIcon", "Could not read the stopped task", error);
        }
        return false;
    }

    private void switchTo(Icon selected) {
        PackageManager manager = getContext().getPackageManager();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            List<PackageManager.ComponentEnabledSetting> changes = new ArrayList<>();
            for (Icon icon : Icon.values()) {
                boolean enable = icon == selected;
                if (enable != isEnabled(icon)) {
                    int state = enable ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
                    changes.add(new PackageManager.ComponentEnabledSetting(
                        component(icon), state, PackageManager.DONT_KILL_APP));
                }
            }
            if (!changes.isEmpty()) manager.setComponentEnabledSettings(changes);
            return;
        }

        // Android 10–12 cannot switch atomically. Keep a working launcher at every step.
        if (!isEnabled(selected)) {
            manager.setComponentEnabledSetting(component(selected),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        }
        for (Icon icon : Icon.values()) {
            if (icon != selected && isEnabled(icon)) {
                manager.setComponentEnabledSetting(component(icon),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            }
        }
    }
}
