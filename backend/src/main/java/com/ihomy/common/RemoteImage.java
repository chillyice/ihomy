package com.ihomy.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;

/**
 * 远程图片抓取与 data URL 解码(AI 生图落库共用:相册存图、博客 AI 封面)。
 * 下载走流式临时文件并限体积;地址逐跳校验,拦协议外地址、云元数据主机名与解析到内网段的目标。
 */
public final class RemoteImage {

    /** 远程图片体积上限:AI 生图直链足够;生产堆 384m,响应无上限读入会 OOM */
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    /** 手动跟随重定向上限——每一跳都要重新校验地址,不交给 HttpClient 自动跳(自动跳会绕过校验) */
    private static final int MAX_REDIRECTS = 3;

    private RemoteImage() {
    }

    /** data: 图片解码为字节:先按 base64 长度设上限,防超长串把堆吃满 */
    public static byte[] decodeDataUrl(String url) {
        int comma = url.indexOf(',');
        if (comma < 0) {
            throw new BizException(ResultCode.BAD_REQUEST, "图片数据不完整");
        }
        return decodeBase64(url.substring(comma + 1));
    }

    /** 裸 base64 解码(图片生成接口的 b64_json 字段),同样先按长度挡超限 */
    public static byte[] decodeBase64(String b64) {
        if (b64 == null || b64.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "图片数据不完整");
        }
        String value = b64.trim();
        if (value.length() > MAX_BYTES / 3 * 4 + 16) {
            throw new BizException(ResultCode.BAD_REQUEST, "图片超过大小限制");
        }
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new BizException(ResultCode.BAD_REQUEST, "图片数据无法解析");
        }
    }

    /**
     * 下载 http(s) 图片到临时文件:限体积 + 逐跳地址校验 + 流式写盘。
     * 调用方负责删临时文件。
     */
    public static Path fetchToTemp(String url) throws IOException {
        URI uri = checkFetchable(URI.create(url.trim()));
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        for (int hop = 0; ; hop++) {
            HttpRequest req = HttpRequest.newBuilder(uri).GET().timeout(Duration.ofSeconds(30)).build();
            HttpResponse<InputStream> resp;
            try {
                resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
            int code = resp.statusCode();
            if (code >= 300 && code < 400) {
                resp.body().close();
                if (hop >= MAX_REDIRECTS) throw new IOException("下载图片失败: 重定向次数过多");
                String loc = resp.headers().firstValue("Location").orElse(null);
                if (loc == null) throw new IOException("下载图片失败: 重定向缺少目标地址");
                uri = checkFetchable(uri.resolve(loc));
                continue;
            }
            if (code < 200 || code >= 300) {
                resp.body().close();
                throw new IOException("下载图片失败: HTTP " + code);
            }
            Path tmp = Files.createTempFile("ihomy-fetch-", ".img");
            try (InputStream in = resp.body(); OutputStream out = Files.newOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                long total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) {
                        throw new BizException(ResultCode.BAD_REQUEST, "图片超过大小限制");
                    }
                    out.write(buf, 0, n);
                }
            } catch (Throwable t) {
                Files.deleteIfExists(tmp);
                throw t;
            }
            return tmp;
        }
    }

    /** 地址校验:仅 http(s);拦云元数据等主机名;域名解析结果落在内网段同样拒绝 */
    private static URI checkFetchable(URI uri) throws IOException {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IOException("不支持的图片协议: " + scheme);
        }
        String host = uri.getHost();
        if (host == null || host.isEmpty()) {
            throw new IOException("图片地址缺少主机名");
        }
        String blocked = "这个地址不能作为图片来源";
        if (HttpUrlUtil.isBlockedHost(host)) {
            throw new BizException(ResultCode.BAD_REQUEST, blocked);
        }
        InetAddress[] addrs;
        try {
            addrs = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IOException("域名无法解析: " + host);
        }
        for (InetAddress a : addrs) {
            if (HttpUrlUtil.isPrivateAddress(a)) {
                throw new BizException(ResultCode.BAD_REQUEST, blocked);
            }
        }
        return uri;
    }

    /** 从 URL/data URL 推断图片扩展名(不含点) */
    public static String extOf(String url) {
        if (url.startsWith("data:")) {
            String head = url.substring(5); // 去掉 "data:"
            int end = head.indexOf(';');
            if (end < 0) end = head.indexOf(',');
            String mime = (end < 0 ? head : head.substring(0, end)).toLowerCase();
            if (mime.contains("webp")) return "webp";
            if (mime.contains("jpg") || mime.contains("jpeg")) return "jpg";
            if (mime.contains("gif")) return "gif";
            return "png";
        }
        String path = url.toLowerCase().split("\\?")[0];
        int dot = path.lastIndexOf('.');
        if (dot >= 0) {
            String e = path.substring(dot + 1);
            if (e.equals("jpeg")) return "jpg";
            if (e.equals("png") || e.equals("webp") || e.equals("gif")) return e;
        }
        return "png";
    }

    /** 扩展名对应的 MIME(落盘时写 Content-Type) */
    public static String contentTypeOf(String ext) {
        return "image/" + ("jpg".equals(ext) ? "jpeg" : ext);
    }
}
