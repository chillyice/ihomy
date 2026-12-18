package top.ihomy.app.updater;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;

public class WebReleaseTest {
    private static final String HASH = "abcdef01".repeat(8);
    private String publicKey;
    private String signature;

    @Before
    public void signFixture() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = generator.generateKeyPair();
        byte[] spki = pair.getPublic().getEncoded();
        publicKey = Base64.getEncoder().encodeToString(Arrays.copyOfRange(spki, spki.length - 65, spki.length));
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(pair.getPrivate());
        signer.update(("ihomy-web-v1\nV19.0\n" + HASH + "\n4096\nV18.2\nV18.4").getBytes(StandardCharsets.UTF_8));
        signature = Base64.getEncoder().encodeToString(signer.sign());
    }

    private WebRelease signed() {
        return new WebRelease("V19.0", HASH, 4096, "V18.2", "V18.4", signature);
    }

    @Test
    public void signatureAndPlatformMinimum() throws Exception {
        signed().verify("V18.2", publicKey);
        signed().verify("V18.3", publicKey);
        assertThrows(IOException.class, () -> signed().verify("V18.1", publicKey));
        assertThrows(IOException.class, () -> signed().verify("V19.0", publicKey));
        assertThrows(IOException.class, () -> signed().verify("V19.1", publicKey));
        assertThrows(IOException.class, () -> signed().verify("", publicKey));
        assertThrows(IOException.class, () -> signed().verify("V18.2"));
    }

    @Test
    public void modifiedManifestNeverVerifies() {
        WebRelease[] bad = {
                new WebRelease("V19.1", HASH, 4096, "V18.2", "V18.4", signature),
                new WebRelease("V19.0", "b".repeat(64), 4096, "V18.2", "V18.4", signature),
                new WebRelease("V19.0", HASH, 4097, "V18.2", "V18.4", signature),
                new WebRelease("V19.0", HASH, 4096, "V18.1", "V18.4", signature),
                new WebRelease("V19.0", HASH, 4096, "V18.2", "V18.3", signature),
                new WebRelease("V19.0", HASH, 4096, "V18.2", "V18.4", ""),
                new WebRelease("V19.0", HASH, 4096, "V18.2", "V18.4", "$")
        };
        for (WebRelease release : bad) {
            assertThrows(IOException.class, () -> release.verify("V18.2", publicKey));
        }
    }

    @Test
    public void canonicalVersionAndSizeRequired() {
        for (String invalid : new String[]{null, "V01.0", "v2.1", "V1.01", "V1.2\n", "V1.2/../a", "V10000.0"}) {
            assertEquals(-1, WebRelease.number(invalid));
        }
        assertTrue(WebRelease.number("V19.0") > WebRelease.number("V18.9999"));
        for (long size : new long[]{0L, -1L, WebRelease.MAX_SIZE + 1}) {
            WebRelease release = new WebRelease("V19.0", HASH, size, "V18.2", "V18.4", signature);
            assertEquals("invalid-manifest", assertThrows(IOException.class, () -> release.verify("V18.2")).getMessage());
        }
    }

    @Test
    public void boundedDownloadRequiresExactSize() throws Exception {
        byte[] bytes = {1, 2, 3};
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        WebRelease.copyExact(new ByteArrayInputStream(bytes), output, 3);
        assertArrayEquals(bytes, output.toByteArray());
        assertThrows(IOException.class, () -> WebRelease.copyExact(new ByteArrayInputStream(bytes), output, 2));
        assertThrows(IOException.class, () -> WebRelease.copyExact(new ByteArrayInputStream(bytes), output, 4));
    }
}
