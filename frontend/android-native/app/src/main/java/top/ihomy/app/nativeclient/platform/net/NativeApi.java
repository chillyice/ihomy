package top.ihomy.app.nativeclient.platform.net;

import top.ihomy.app.nativeclient.core.config.AppConfig;

/** 旧壳静态 ApiBase 的原生替代:取原生 AppConfig 的 API 基址与站点根。 */
public final class NativeApi {
    private NativeApi() {}

    public static String base() {
        return AppConfig.INSTANCE.getApiBase();
    }

    public static String origin() {
        return AppConfig.INSTANCE.getWebOrigin();
    }
}
