package com.ihomy.common;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import javax.net.ssl.SSLHandshakeException;

import static org.assertj.core.api.Assertions.assertThat;

/** 出站异常 → 用户提示的纯函数单测:常见失败原因要分开,不能统一「连不上」 */
class NetErrorTextTest {

    private static final String BASE = "https://ha.example.com:8123";

    @Test
    void unknownHostPointsAtTheAddress() {
        assertThat(NetErrorText.of(BASE, new UnknownHostException("ha.example.com")))
                .isEqualTo("地址无法解析(ha.example.com),请检查填写地址是否正确");
    }

    @Test
    void connectionRefusedMentionsServiceAndPort() {
        assertThat(NetErrorText.of(BASE, new ConnectException("Connection refused")))
                .isEqualTo("连接被拒绝(ha.example.com),请确认服务已启动且端口正确");
    }

    @Test
    void timeoutSuggestsNetworkOrLoad() {
        assertThat(NetErrorText.of(BASE, new SocketTimeoutException("Read timed out")))
                .isEqualTo("连接超时(ha.example.com),请检查网络或服务是否繁忙");
    }

    @Test
    void sslFailureSuggestsTrustedCertificate() {
        assertThat(NetErrorText.of(BASE, new SSLHandshakeException("PKIX path building failed")))
                .isEqualTo("证书校验失败(ha.example.com),请使用受信任证书或改用 http 访问");
    }

    @Test
    void unknownIoKeepsOriginalReason() {
        assertThat(NetErrorText.of(BASE, new IOException("boom")))
                .isEqualTo("无法连接(ha.example.com):boom");
    }

    @Test
    void hostIsExtractedFromTypicalServerUrls() {
        assertThat(NetErrorText.host("http://192.168.1.5:8096/api")).isEqualTo("192.168.1.5");
        assertThat(NetErrorText.host("https://dav.example.com/remote.php")).isEqualTo("dav.example.com");
    }

    @Test
    void unparsableUrlFallsBackToRawText() {
        assertThat(NetErrorText.host("not a url")).isEqualTo("not a url");
        assertThat(NetErrorText.of("not a url", new ConnectException("refused")))
                .isEqualTo("连接被拒绝(not a url),请确认服务已启动且端口正确");
    }
}
