package com.ihomy.common;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * 第三方服务出站调用统一封装(thirdparty 日志文件):
 * 出入各一条日志(>>> 请求 / <<< 响应 / !!! 异常),自动打服务名、脱敏 URL、
 * 耗时、状态码、响应摘要(截断 1KB);失败带完整堆栈。
 *
 * tid 取自 MDC(调用方请求的链路号),与 access/server 日志天然关联。
 * 后续新功能调三方 API 一律走这里,不要再手写 HttpURLConnection;
 * 自定义方法(PROPFIND 等)走 request(),GET 走 get() 委托。
 *
 * 百度网盘 dlink / WebDAV 大文件流式下载不适用(响应是 GB 级流,不能整包读成字符串),
 * 由调用方手动打 thirdparty 日志(StorageService.baiduOpen / WebDavClient.open 惯例)。
 */
public final class ThirdPartyHttp {
    /** Web Push 订阅地址含私密凭据。只记录状态及耗时，不记录 URL、头或响应。 */
    private static final HttpClient PUSH = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public static int pushSignal(URI endpoint, String authorization) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(5))
                .header("Authorization", authorization).header("TTL","120").header("Urgency","high")
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        long start = System.currentTimeMillis();
        int status = PUSH.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
        Loggers.thirdParty("kitchen-push").info("Web Push status={} elapsed={}ms",status,System.currentTimeMillis()-start);
        return status;
    }


    /** 响应:状态码 + 响应体字符串(非 2xx 也是错误流内容,便于排查);getCapped 附带重定向 Location 与 Content-Type */
    public record Resp(int status, String body, String location, String contentType) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }

        /** 兼容既有调用:无重定向/内容类型语义的响应 */
        public Resp(int status, String body) {
            this(status, body, null, null);
        }
    }

    /** URL query 敏感参数打码(token 类) */
    private static final Pattern SENSITIVE_QUERY =
            Pattern.compile("(?i)((?:token|access_token|refresh_token|secret|sign|key|password)=)[^&]*");
    /** 请求头敏感值打码 */
    private static final Pattern SENSITIVE_HEADER = Pattern.compile("(?i)^(authorization|.*token.*|.*secret.*)$");

    private static final int MAX_BODY_LOG = 1024;

    /** 模型回复和语音转写可能含本人日记或家庭资料。 */
    private static String responseSummary(String service, String body) {
        return "homeassistant".equals(service) || "ai".equals(service) || "baidu-asr".equals(service) ? "(private)" : truncate(body);
    }

    /** 仅向已配置的 HA 站点握手。令牌在握手完成后的认证帧内发送，不进 URL 或日志。 */
    public static java.util.concurrent.CompletableFuture<java.net.http.WebSocket> homeAssistantSocket(
            String baseUrl, java.net.http.WebSocket.Listener listener) {
        URI endpoint = URI.create(baseUrl + "/api/websocket");
        if (!Set.of("http", "https").contains(endpoint.getScheme()) || endpoint.getHost() == null
                || endpoint.getRawUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null) {
            throw new IllegalArgumentException("Invalid Home Assistant URL");
        }
        URI ws = URI.create("ws" + endpoint.toASCIIString().substring(4));
        return HTTP_CLIENT.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(6)).buildAsync(ws, listener);
    }

    /** Unbuffered private AI response. No redirects, no payload logging. */
    public static void aiStream(String url, Map<String,String> headers, byte[] body, int timeout,
                                java.util.function.Consumer<HttpURLConnection> opened,
                                StreamReader reader) throws IOException {
        var connection = (HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(Math.min(timeout, 10000));
        connection.setReadTimeout(timeout);
        connection.setRequestMethod("POST");
        headers.forEach(connection::setRequestProperty);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "text/event-stream");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(body.length);
        try {
            opened.accept(connection);
            try (var output = connection.getOutputStream()) { output.write(body); }
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("AI HTTP " + status);
            try (var input = connection.getInputStream()) { reader.read(input); }
        } finally {
            connection.disconnect();
        }
    }

    @FunctionalInterface
    public interface StreamReader {
        void read(java.io.InputStream input) throws IOException;
    }

    private ThirdPartyHttp() {
    }

    /** GET(自动处理 gzip);IO 失败抛 IOException 由调用方按业务语义兜底 */
    public static Resp get(String service, String url, Map<String, String> headers, int timeoutMs) throws IOException {
        return request(service, "GET", url, headers, null, timeoutMs);
    }

    /** 通用请求(GET/POST 等标准方法走 HttpURLConnection;PROPFIND 等自定义方法
     *  被 JDK HttpURLConnection 拒绝("Invalid HTTP method"),改走 java.net.http.HttpClient) */
    public static Resp request(String service, String method, String url, Map<String, String> headers,
                               byte[] body, int timeoutMs) throws IOException {
        var log = Loggers.thirdParty(service);
        String maskedUrl = maskUrl(url);
        long start = System.currentTimeMillis();
        log.info(">>> {} {} headers={} bodyLen={}", method, maskedUrl, describeHeaders(headers),
                body == null ? 0 : body.length);
        try {
            int status;
            String respBody;
            if (JDK_METHODS.contains(method)) {
                URL u = URI.create(url).toURL();
                HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                conn.setRequestMethod(method);
                if ("homeassistant".equals(service)) conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(timeoutMs);
                conn.setReadTimeout(timeoutMs);
                if ("ai".equals(service) || "baidu-asr".equals(service)) conn.setInstanceFollowRedirects(false);
                if (headers != null) {
                    headers.forEach(conn::setRequestProperty);
                }
                if (body != null && body.length > 0) {
                    conn.setDoOutput(true);
                    conn.setFixedLengthStreamingMode(body.length);
                    conn.getOutputStream().write(body);
                    conn.getOutputStream().close();
                }
                status = conn.getResponseCode();
                respBody = readResponse(conn, status);
            } else {
                HttpRequest.Builder rb = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofMillis(timeoutMs));
                if (headers != null) {
                    headers.forEach(rb::header);
                }
                rb.method(method, body != null && body.length > 0
                        ? HttpRequest.BodyPublishers.ofByteArray(body)
                        : HttpRequest.BodyPublishers.noBody());
                HttpResponse<byte[]> resp = HTTP_CLIENT.send(rb.build(), HttpResponse.BodyHandlers.ofByteArray());
                status = resp.statusCode();
                byte[] bytes = resp.body();
                if ("gzip".equalsIgnoreCase(resp.headers().firstValue("Content-Encoding").orElse(""))) {
                    bytes = gunzip(bytes);
                }
                respBody = new String(bytes, StandardCharsets.UTF_8);
            }
            log.info("<<< {} {} status={} costMs={} body={}", method, maskedUrl, status,
                    System.currentTimeMillis() - start, responseSummary(service, respBody));
            return new Resp(status, respBody);
        } catch (IOException e) {
            log.error("!!! {} {} failed costMs={}", method, maskedUrl, System.currentTimeMillis() - start, e);
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("!!! {} {} interrupted costMs={}", method, maskedUrl, System.currentTimeMillis() - start, e);
            throw new IOException("请求被中断", e);
        }
    }

    /** 流式请求体:直接把内容写入连接输出流 */
    @FunctionalInterface
    public interface BodyWriter {
        void writeTo(OutputStream out) throws IOException;
    }

    /**
     * 响应体封顶的 GET(不跟随重定向):超限截断到 maxBodyBytes,重定向由调用方逐跳校验后跟进
     * (自动跟随会绕过调用方的 SSRF 逐跳检查)。用于抓取用户给的外部地址(如链接预览)。
     * 重定向时返回该 3xx 响应,Location 头由调用方读 conn…改经 Resp.location() 提供。
     */
    public static Resp getCapped(String service, String url, Map<String, String> headers,
                                 int timeoutMs, int maxBodyBytes) throws IOException {
        var log = Loggers.thirdParty(service);
        String maskedUrl = maskUrl(url);
        long start = System.currentTimeMillis();
        log.info(">>> GET {} headers={} capped={}B", maskedUrl, describeHeaders(headers), maxBodyBytes);
        HttpURLConnection conn = null;
        try {
            URL u = URI.create(url).toURL();
            conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(false);
            if (headers != null) {
                headers.forEach(conn::setRequestProperty);
            }
            int status = conn.getResponseCode();
            InputStream is = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
            String body = "";
            if (is != null) {
                if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
                    is = new GZIPInputStream(is);
                }
                // 只读 maxBodyBytes,超限即停,防止超大页把整包压进堆
                byte[] buf = is.readNBytes(maxBodyBytes);
                body = new String(buf, StandardCharsets.UTF_8);
                is.close();
            }
            String location = status >= 300 && status < 400 ? conn.getHeaderField("Location") : null;
            String contentType = conn.getContentType();
            log.info("<<< GET {} status={} costMs={} bodyLen={}", maskedUrl, status,
                    System.currentTimeMillis() - start, body.length());
            return new Resp(status, body, location, contentType);
        } catch (IOException e) {
            log.error("!!! GET {} failed costMs={}", maskedUrl, System.currentTimeMillis() - start, e);
            throw e;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 流式请求(仅标准方法,走 HttpURLConnection):请求体由 bodyWriter 直接写入连接输出流,
     * 不再整包进 byte[]。用于大文件(音频/视频)转发,避免并发上传把整包压进堆。
     * contentLength 为 -1 时分块传输。GET 等无体方法请用 {@link #request}。
     */
    public static Resp requestStreaming(String service, String method, String url, Map<String, String> headers,
                                        long contentLength, BodyWriter bodyWriter, int timeoutMs) throws IOException {
        var log = Loggers.thirdParty(service);
        String maskedUrl = maskUrl(url);
        long start = System.currentTimeMillis();
        log.info(">>> {} {} headers={} bodyLen={}", method, maskedUrl, describeHeaders(headers), contentLength);
        try {
            URL u = URI.create(url).toURL();
            HttpURLConnection conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            if ("ai".equals(service) || "baidu-asr".equals(service)) conn.setInstanceFollowRedirects(false);
            if (headers != null) {
                headers.forEach(conn::setRequestProperty);
            }
            conn.setDoOutput(true);
            if (contentLength >= 0) {
                conn.setFixedLengthStreamingMode(contentLength);
            } else {
                conn.setChunkedStreamingMode(8192);
            }
            try (OutputStream os = conn.getOutputStream()) {
                bodyWriter.writeTo(os);
            }
            int status = conn.getResponseCode();
            String respBody = readResponse(conn, status);
            log.info("<<< {} {} status={} costMs={} body={}", method, maskedUrl, status,
                    System.currentTimeMillis() - start, responseSummary(service, respBody));
            return new Resp(status, respBody);
        } catch (IOException e) {
            log.error("!!! {} {} failed costMs={}", method, maskedUrl, System.currentTimeMillis() - start, e);
            throw e;
        }
    }

    /** 读取 HttpURLConnection 响应体(自动 gunzip,非 2xx 读错误流),并断开连接 */
    private static String readResponse(HttpURLConnection conn, int status) throws IOException {
        InputStream is = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
        String respBody = "";
        if (is != null) {
            if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
                is = new GZIPInputStream(is);
            }
            respBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            is.close();
        }
        conn.disconnect();
        return respBody;
    }

    /** JDK HttpURLConnection 仅支持这些标准方法 */
    private static final Set<String> JDK_METHODS = Set.of("GET", "POST", "HEAD", "OPTIONS", "PUT", "DELETE", "TRACE");

    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();

    /** Fixed production origin. Device URL, credential and payload must not enter transport logs. */
    public static int applePush(String device, String bearer, String body) throws IOException, InterruptedException {
        if (!device.matches("(?:[a-f0-9]{2}){16,256}")) throw new IOException("Invalid APNs device");
        var request = HttpRequest.newBuilder(URI.create("https://api.push.apple.com/3/device/" + device))
                .version(HttpClient.Version.HTTP_2).timeout(Duration.ofSeconds(6))
                .header("authorization","bearer " + bearer).header("apns-topic","top.ihomy.app")
                .header("apns-push-type","alert").header("apns-priority","10")
                .header("apns-expiration","0").header("content-type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var result = PUSH.send(request,HttpResponse.BodyHandlers.discarding());
        if (result.version() != HttpClient.Version.HTTP_2) throw new IOException("APNs protocol mismatch");
        Loggers.thirdParty("apns").info("APNs status={}",result.statusCode());
        return result.statusCode();
    }


    private static byte[] gunzip(byte[] data) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
            return in.readAllBytes();
        }
    }

    private static String maskUrl(String url) {
        int q = url.indexOf('?');
        if (q < 0) {
            return url;
        }
        return url.substring(0, q + 1) + SENSITIVE_QUERY.matcher(url.substring(q + 1)).replaceAll("$1***");
    }

    private static String describeHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (!first) sb.append(", ");
            first = false;
            sb.append(e.getKey()).append(": ")
                    .append(SENSITIVE_HEADER.matcher(e.getKey()).matches() ? "***" : e.getValue());
        }
        return sb.append('}').toString();
    }

    private static String truncate(String body) {
        return body != null && body.length() > MAX_BODY_LOG
                ? body.substring(0, MAX_BODY_LOG) + "...(truncated)" : body;
    }
}
