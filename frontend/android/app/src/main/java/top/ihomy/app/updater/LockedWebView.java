package top.ihomy.app.updater;

import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** 替换 Capacitor 默认的同名插件，只允许原生启动流程选择已验证的资源目录。 */
@CapacitorPlugin(name = "WebView")
public class LockedWebView extends com.getcapacitor.plugin.WebView {
    @Override
    @PluginMethod
    public void setServerBasePath(PluginCall call) {
        call.reject("signed-update-required");
    }

    @Override
    @PluginMethod
    public void persistServerBasePath(PluginCall call) {
        call.reject("signed-update-required");
    }

    @Override
    @PluginMethod
    public void setServerAssetPath(PluginCall call) {
        call.reject("signed-update-required");
    }
}
