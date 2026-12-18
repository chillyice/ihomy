package top.ihomy.app.updater;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** 与 iOS 共用一份签名清单。下载地址和公钥只能来自原生壳，不能由网页指定。 */
final class WebRelease {
    private static final String PUBLIC_KEY =
            "BAY3si6BEAHL1gWslKNNyqDBL6QBq/jNIlFPfYPkqSixsHHoVaZsCEJZAs8BYuFPQRYH9ik5q75lgASzQ6SD7b4=";
    static final long MAX_SIZE = 100L * 1024 * 1024;
    private static final Pattern VERSION = Pattern.compile("V(0|[1-9][0-9]{0,3})\\.(0|[1-9][0-9]{0,3})");

    final String version;
    final String sha256;
    private final long size;
    private final String minShell;
    private final String minIOS;
    private final String signature;

    WebRelease(String version, String sha256, long size, String minShell, String minIOS, String signature) {
        this.version = version;
        this.sha256 = sha256;
        this.size = size;
        this.minShell = minShell;
        this.minIOS = minIOS;
        this.signature = signature;
    }

    /** 按主、次两段比较，次位最多四位，与发布清单格式一致。 */
    static int number(String value) {
        Matcher m = VERSION.matcher(value == null ? "" : value);
        if (!m.matches()) return -1;
        return Integer.parseInt(m.group(1)) * 10000 + Integer.parseInt(m.group(2));
    }

    void verify(String shell) throws IOException {
        verify(shell, PUBLIC_KEY);
    }

    void verify(String shell, String publicKey) throws IOException {
        if (number(version) < 0 || number(minShell) < 0 || number(minIOS) < 0 ||
                size <= 0 || size > MAX_SIZE || sha256 == null || !sha256.matches("[0-9a-f]{64}")) {
            throw new IOException("invalid-manifest");
        }
        if (number(shell) < number(minShell) || number(shell) >= number(version)) {
            throw new IOException("incompatible-shell");
        }
        if (signature == null || signature.length() > 96) throw new IOException("bad-signature");
        String payload = String.join("\n", "ihomy-web-v1", version, sha256, Long.toString(size), minShell, minIOS);
        try {
            byte[] point = Base64.getDecoder().decode(publicKey);
            if (point.length != 65 || point[0] != 4) throw new IOException("bad-key");
            ECPoint xy = new ECPoint(new BigInteger(1, Arrays.copyOfRange(point, 1, 33)),
                    new BigInteger(1, Arrays.copyOfRange(point, 33, 65)));
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            ECPublicKeySpec spec = new ECPublicKeySpec(xy, parameters.getParameterSpec(ECParameterSpec.class));
            Signature check = Signature.getInstance("SHA256withECDSA");
            check.initVerify(KeyFactory.getInstance("EC").generatePublic(spec));
            check.update(payload.getBytes(StandardCharsets.UTF_8));
            if (!check.verify(Base64.getDecoder().decode(signature))) throw new IOException("bad-signature");
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("bad-signature", e);
        }
    }

    void download(File file) throws IOException {
        URL target = new URL("https://ihomy.top/files/app/web/ihomy-web-" + version + ".zip");
        HttpsURLConnection http = (HttpsURLConnection) target.openConnection();
        http.setInstanceFollowRedirects(false);
        http.setUseCaches(false);
        http.setConnectTimeout(15_000);
        http.setReadTimeout(30_000);
        http.setRequestProperty("Accept-Encoding", "identity");
        try {
            if (http.getResponseCode() != 200) throw new IOException("download-failed");
            long declared = http.getContentLengthLong();
            if (declared >= 0 && declared != size) throw new IOException("size-mismatch");
            try (InputStream in = http.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                copyExact(in, out, size);
            }
        } finally {
            http.disconnect();
        }
    }

    static void copyExact(InputStream in, OutputStream out, long expected) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long received = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            received += n;
            if (received > expected) throw new IOException("size-mismatch");
            out.write(buffer, 0, n);
        }
        if (received != expected) throw new IOException("size-mismatch");
    }
}
