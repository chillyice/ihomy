package com.ihomy.common;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import javax.net.ssl.SSLException;

/**
 * 出站网络异常 → 给用户看的原因短句(带主机名)。
 *
 * 用于「家庭自己填地址」的接入场景(Home Assistant / 媒体服务器 / WebDAV):
 * 域名写错、端口没开、超时、证书问题要能区分开,而不是统一「连不上」。
 * 调用方在短句前拼产品名(如「Home Assistant 」)形成完整提示。
 *
 * 未知 IOException 保留原始消息,便于排查;堆栈仍由 ThirdPartyHttp 落 thirdparty 日志。
 */
public final class NetErrorText {

    private NetErrorText() {
    }

    /** 例:地址无法解析(ha.example.com),请检查填写地址是否正确 */
    public static String of(String baseUrl, IOException e) {
        String host = host(baseUrl);
        if (e instanceof UnknownHostException) {
            return "地址无法解析(" + host + "),请检查填写地址是否正确";
        }
        if (e instanceof ConnectException) {
            return "连接被拒绝(" + host + "),请确认服务已启动且端口正确";
        }
        if (e instanceof SocketTimeoutException) {
            return "连接超时(" + host + "),请检查网络或服务是否繁忙";
        }
        if (e instanceof SSLException) {
            return "证书校验失败(" + host + "),请使用受信任证书或改用 http 访问";
        }
        return "无法连接(" + host + "):" + e.getMessage();
    }

    /** 从站点地址取主机名;解析失败原样返回,保证提示仍可读 */
    public static String host(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? url : h;
        } catch (Exception e) {
            return url;
        }
    }
}
